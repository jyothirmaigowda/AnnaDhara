"""AnnaDhara Vercel FastAPI Serverless Backend + Spoilage & NGO Triage Engine."""

from __future__ import annotations

import base64
import hashlib
import hmac
import json
import math
import os
import random
import threading
from datetime import datetime, timedelta, timezone
from enum import Enum
from typing import Any, Optional, Union

from fastapi import FastAPI, Header, HTTPException, Query, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

# ---------------------------------------------------------------------------
# Spoilage Triage & Haversine NGO Matching Core (mirrors ai-service/main.py)
# ---------------------------------------------------------------------------

class FoodCategory(str, Enum):
    COOKED_MEAL = "COOKED_MEAL"
    BAKERY = "BAKERY"
    PRODUCE = "PRODUCE"
    PACKAGED = "PACKAGED"


class StorageCondition(str, Enum):
    HOT_HELD = "HOT_HELD"
    ROOM_TEMP = "ROOM_TEMP"
    REFRIGERATED = "REFRIGERATED"


class UrgencyLevel(str, Enum):
    CRITICAL = "CRITICAL"
    HIGH = "HIGH"
    STANDARD = "STANDARD"


BASE_SHELF_LIFE_MINUTES: dict[tuple[FoodCategory, StorageCondition], int] = {
    (FoodCategory.COOKED_MEAL, StorageCondition.ROOM_TEMP): 240,
    (FoodCategory.COOKED_MEAL, StorageCondition.HOT_HELD): 360,
    (FoodCategory.COOKED_MEAL, StorageCondition.REFRIGERATED): 1440,
    (FoodCategory.BAKERY, StorageCondition.ROOM_TEMP): 720,
    (FoodCategory.BAKERY, StorageCondition.HOT_HELD): 360,
    (FoodCategory.BAKERY, StorageCondition.REFRIGERATED): 2160,
    (FoodCategory.PRODUCE, StorageCondition.ROOM_TEMP): 960,
    (FoodCategory.PRODUCE, StorageCondition.HOT_HELD): 240,
    (FoodCategory.PRODUCE, StorageCondition.REFRIGERATED): 2880,
    (FoodCategory.PACKAGED, StorageCondition.ROOM_TEMP): 2880,
    (FoodCategory.PACKAGED, StorageCondition.HOT_HELD): 480,
    (FoodCategory.PACKAGED, StorageCondition.REFRIGERATED): 4320,
}

KG_FOOD_PER_SERVING = 0.45
KG_CO2E_PER_KG_FOOD = 2.5
EARTH_RADIUS_KM = 6371.0
TOKEN_SECRET = os.environ.get("ANNADHARA_TOKEN_SECRET", "annadhara-vercel-demo-secret-2026").encode("utf-8")


class VerifiedNgoInput(BaseModel):
    id: Union[int, str]
    name: str
    latitude: float = Field(..., ge=-90.0, le=90.0)
    longitude: float = Field(..., ge=-180.0, le=180.0)
    max_capacity: int = Field(..., ge=1)


class AnalyzeDonationRequest(BaseModel):
    food_category: FoodCategory
    storage_condition: StorageCondition
    quantity_servings: int = Field(..., ge=1, le=50000)
    donor_lat: float = Field(..., ge=-90.0, le=90.0)
    donor_lon: float = Field(..., ge=-180.0, le=180.0)
    prepared_minutes_ago: int = Field(..., ge=0, le=10080)
    verified_ngos: list[VerifiedNgoInput] = Field(default_factory=list)


class RecommendedNgo(BaseModel):
    id: Union[int, str]
    name: str
    latitude: float
    longitude: float
    max_capacity: int
    distance_km: float
    capacity_fit_ratio: float
    match_score: float
    fit_label: str


class AnalyzeDonationResponse(BaseModel):
    remaining_safe_minutes: int
    urgency_score: int
    urgency_level: UrgencyLevel
    expires_at_iso: str
    co2_saved_kg: float
    recommended_ngos: list[RecommendedNgo]
    triage_summary: str


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Compute great-circle distance in kilometers between two WGS84 coordinates."""
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    d_phi = math.radians(lat2 - lat1)
    d_lambda = math.radians(lon2 - lon1)

    a = (
        math.sin(d_phi / 2.0) ** 2
        + math.cos(phi1) * math.cos(phi2) * math.sin(d_lambda / 2.0) ** 2
    )
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))
    return EARTH_RADIUS_KM * c


def compute_urgency(
    food_category: FoodCategory,
    storage_condition: StorageCondition,
    quantity_servings: int,
    remaining_safe_minutes: int,
) -> tuple[int, UrgencyLevel]:
    """Compute bounded urgency score (0-100) and categorical urgency level."""
    if remaining_safe_minutes <= 0:
        base_score = 100.0
    elif remaining_safe_minutes <= 60:
        base_score = 88.0 + ((60.0 - remaining_safe_minutes) / 60.0) * 12.0
    elif remaining_safe_minutes <= 180:
        base_score = 65.0 + ((180.0 - remaining_safe_minutes) / 120.0) * 23.0
    elif remaining_safe_minutes <= 480:
        base_score = 40.0 + ((480.0 - remaining_safe_minutes) / 300.0) * 25.0
    else:
        decay = min(25.0, (remaining_safe_minutes - 480.0) / 120.0)
        base_score = max(15.0, 40.0 - decay)

    perishability_bonus = 0.0
    if food_category == FoodCategory.COOKED_MEAL and storage_condition == StorageCondition.ROOM_TEMP:
        perishability_bonus += 5.0
    elif food_category == FoodCategory.COOKED_MEAL:
        perishability_bonus += 3.0

    volume_bonus = min(5.0, quantity_servings / 40.0)
    score = int(round(min(100.0, max(0.0, base_score + perishability_bonus + volume_bonus))))

    if score >= 75:
        level = UrgencyLevel.CRITICAL
    elif score >= 45:
        level = UrgencyLevel.HIGH
    else:
        level = UrgencyLevel.STANDARD

    return score, level


def rank_ngos(
    donor_lat: float,
    donor_lon: float,
    quantity_servings: int,
    verified_ngos: list[VerifiedNgoInput],
) -> list[RecommendedNgo]:
    """Rank verified NGOs by capacity fit and Haversine proximity, returning top 3."""
    scored: list[RecommendedNgo] = []
    for ngo in verified_ngos:
        distance_km = haversine_km(donor_lat, donor_lon, ngo.latitude, ngo.longitude)
        fit_ratio = 1.0 if ngo.max_capacity >= quantity_servings else (ngo.max_capacity / quantity_servings)
        proximity_component = math.exp(-distance_km / 5.0)
        match_score = round((60.0 * fit_ratio) + (40.0 * proximity_component), 1)

        if ngo.max_capacity >= quantity_servings:
            fit_label = f"Full Capacity Fit ({ngo.max_capacity} max)"
        else:
            fit_label = f"Partial Fit ({ngo.max_capacity}/{quantity_servings} servings)"

        scored.append(
            RecommendedNgo(
                id=ngo.id,
                name=ngo.name,
                latitude=ngo.latitude,
                longitude=ngo.longitude,
                max_capacity=ngo.max_capacity,
                distance_km=round(distance_km, 2),
                capacity_fit_ratio=round(fit_ratio, 2),
                match_score=match_score,
                fit_label=fit_label,
            )
        )

    scored.sort(key=lambda item: (0 if item.capacity_fit_ratio >= 1.0 else 1, item.distance_km))
    return scored[:3]


def run_spoilage_analysis(payload: AnalyzeDonationRequest, now: Optional[datetime] = None) -> AnalyzeDonationResponse:
    """Execute spoilage triage calculation and NGO matchmaking."""
    current = now or datetime.now(timezone.utc)
    base_life = BASE_SHELF_LIFE_MINUTES[(payload.food_category, payload.storage_condition)]
    remaining_safe_minutes = max(0, base_life - payload.prepared_minutes_ago)
    urgency_score, urgency_level = compute_urgency(
        payload.food_category,
        payload.storage_condition,
        payload.quantity_servings,
        remaining_safe_minutes,
    )
    expires_at = current + timedelta(minutes=remaining_safe_minutes)
    co2_saved_kg = round(payload.quantity_servings * KG_FOOD_PER_SERVING * KG_CO2E_PER_KG_FOOD, 2)
    recommendations = rank_ngos(
        payload.donor_lat,
        payload.donor_lon,
        payload.quantity_servings,
        payload.verified_ngos,
    )
    summary = (
        f"{urgency_level.value} ({urgency_score}/100) · {remaining_safe_minutes}m safe window · "
        f"{co2_saved_kg} kg CO2e prevented"
    )
    return AnalyzeDonationResponse(
        remaining_safe_minutes=remaining_safe_minutes,
        urgency_score=urgency_score,
        urgency_level=urgency_level,
        expires_at_iso=expires_at.isoformat(),
        co2_saved_kg=co2_saved_kg,
        recommended_ngos=recommendations,
        triage_summary=summary,
    )


# ---------------------------------------------------------------------------
# API Request Schemas
# ---------------------------------------------------------------------------

class LoginRequest(BaseModel):
    username: str
    password: str
    expectedRole: Optional[str] = None


class RegisterDonorRequest(BaseModel):
    username: str
    password: str
    fullName: Optional[str] = None
    organizationName: str
    address: str
    licenseNumber: str
    contactPhone: str
    latitude: Optional[float] = 12.9716
    longitude: Optional[float] = 77.5946


class OrganizationPayload(BaseModel):
    name: str
    role: str
    address: str
    latitude: float = 12.9716
    longitude: float = 77.5946
    maxCapacity: int = 0
    licenseNumber: Optional[str] = ""
    contactPerson: Optional[str] = ""
    contactPhone: Optional[str] = ""
    email: Optional[str] = ""
    verified: bool = True


class CreateDonationRequest(BaseModel):
    donorName: Optional[str] = None
    foodDescription: str
    foodCategory: FoodCategory = FoodCategory.COOKED_MEAL
    storageCondition: StorageCondition = StorageCondition.ROOM_TEMP
    quantityServings: int = Field(..., ge=1, le=50000)
    preparedMinutesAgo: int = Field(0, ge=0, le=10080)
    donorLatitude: float = Field(12.9631, ge=-90.0, le=90.0)
    donorLongitude: float = Field(77.5142, ge=-180.0, le=180.0)
    donorAddress: Optional[str] = None


class ClaimRequest(BaseModel):
    ngoName: str


class CollectRequest(BaseModel):
    otp: str


# ---------------------------------------------------------------------------
# In-Memory Demo Store (Seeded with West Bengaluru Hubs & Batches)
# ---------------------------------------------------------------------------

class DemoStore:
    """Thread-safe in-memory store mirroring DataSeeder & Spring Boot contracts."""

    def __init__(self) -> None:
        self.lock = threading.RLock()
        self.organizations: dict[int, dict[str, Any]] = {}
        self.users: dict[str, dict[str, Any]] = {}
        self.donations: dict[int, dict[str, Any]] = {}
        self.sessions: dict[str, str] = {}
        self.revoked_tokens: set[str] = set()
        self.next_org_id = 1
        self.next_donation_id = 1
        self.seed()

    def seed(self) -> None:
        now = datetime.now(timezone.utc)

        seed_orgs = [
            {
                "name": "Anatha Ashrama Seva Trust",
                "role": "NGO",
                "address": "Nagarbhavi 2nd Stage, West Bengaluru",
                "latitude": 12.9598,
                "longitude": 77.5105,
                "maxCapacity": 220,
                "licenseNumber": "KA-BLR-NGO-1042",
                "contactPerson": "Raghavendra Rao",
                "contactPhone": "+91 98450 22104",
                "email": "seva@anathaashrama.org",
                "verified": True,
            },
            {
                "name": "Annapurna Community Kitchen & Ashram",
                "role": "NGO",
                "address": "Annapurneshwari Nagar, West Bengaluru",
                "latitude": 12.9765,
                "longitude": 77.5038,
                "maxCapacity": 180,
                "licenseNumber": "KA-BLR-NGO-1189",
                "contactPerson": "Lakshmi Narasimha",
                "contactPhone": "+91 98452 33419",
                "email": "kitchen@annapurnatrust.org",
                "verified": True,
            },
            {
                "name": "Karunya Vriddhashrama & Child Care",
                "role": "NGO",
                "address": "Anjana Nagar, Magadi Main Rd, West Bengaluru",
                "latitude": 12.9874,
                "longitude": 77.4932,
                "maxCapacity": 150,
                "licenseNumber": "KA-BLR-NGO-1264",
                "contactPerson": "Meenakshi Sundaram",
                "contactPhone": "+91 99001 44582",
                "email": "care@karunyaashrama.org",
                "verified": True,
            },
            {
                "name": "Vijayanagar Vidyarthi Nilaya",
                "role": "NGO",
                "address": "Vijayanagar 2nd Stage, West Bengaluru",
                "latitude": 12.9708,
                "longitude": 77.5332,
                "maxCapacity": 250,
                "licenseNumber": "KA-BLR-NGO-1310",
                "contactPerson": "Prakash Gowda",
                "contactPhone": "+91 97410 66231",
                "email": "warden@vidyarthinilaya.org",
                "verified": True,
            },
            {
                "name": "EWIT Campus Hostel & Mess",
                "role": "DONOR",
                "address": "BEL Layout, Anjana Nagar, West Bengaluru",
                "latitude": 12.9889,
                "longitude": 77.4910,
                "maxCapacity": 0,
                "licenseNumber": "FSSAI-11224331001",
                "contactPerson": "Suresh Babu",
                "contactPhone": "+91 98801 11205",
                "email": "ewit@annadhara.org",
                "verified": True,
            },
            {
                "name": "Kalyana Mantapa Banquet Hall",
                "role": "DONOR",
                "address": "Nagarbhavi 2nd Stage, Outer Ring Rd, Bengaluru",
                "latitude": 12.9612,
                "longitude": 77.5128,
                "maxCapacity": 0,
                "licenseNumber": "FSSAI-11224331048",
                "contactPerson": "Mahesh Kulkarni",
                "contactPhone": "+91 98455 77812",
                "email": "kalyana@annadhara.org",
                "verified": True,
            },
            {
                "name": "Vijayanagar Heritage Bakery",
                "role": "DONOR",
                "address": "Chord Rd, Vijayanagar, West Bengaluru",
                "latitude": 12.9718,
                "longitude": 77.5356,
                "maxCapacity": 0,
                "licenseNumber": "FSSAI-11224331083",
                "contactPerson": "Anitha Shetty",
                "contactPhone": "+91 99451 89021",
                "email": "bakery@annadhara.org",
                "verified": True,
            },
            {
                "name": "Nagarbhavi Darshini Tiffins",
                "role": "DONOR",
                "address": "Nagarbhavi Circle, Bengaluru",
                "latitude": 12.9631,
                "longitude": 77.5142,
                "maxCapacity": 0,
                "licenseNumber": "FSSAI-11224331115",
                "contactPerson": "Venkatesh Murthy",
                "contactPhone": "+91 97390 55410",
                "email": "darshini@annadhara.org",
                "verified": True,
            },
            {
                "name": "Anjana Nagar Spice Kitchen",
                "role": "DONOR",
                "address": "80 Feet Rd, Annapurneshwari Nagar, Bengaluru",
                "latitude": 12.9792,
                "longitude": 77.5015,
                "maxCapacity": 0,
                "licenseNumber": "FSSAI-11224331149",
                "contactPerson": "Deepak Hegde",
                "contactPhone": "+91 96112 34098",
                "email": "spice@annadhara.org",
                "verified": True,
            },
        ]

        donor_org_ids: dict[str, int] = {}
        for org_data in seed_orgs:
            org_id = self.next_org_id
            self.next_org_id += 1
            verified = bool(org_data["verified"])
            record = {
                "id": org_id,
                **org_data,
                "verificationStatus": "VERIFIED" if verified else "PENDING",
            }
            self.organizations[org_id] = record
            if org_data["role"] == "DONOR":
                donor_org_ids[org_data["email"]] = org_id

        self.users["dispatch@annadhara.org"] = {
            "username": "dispatch@annadhara.org",
            "password": "dispatch123",
            "fullName": "Dispatch Command Lead",
            "role": "DISPATCH_MANAGER",
            "organizationId": None,
            "organizationName": "AnnaDhara Dispatch Hub",
        }
        for email, org_id in donor_org_ids.items():
            org = self.organizations[org_id]
            self.users[email] = {
                "username": email,
                "password": "donor123",
                "fullName": org["contactPerson"],
                "role": "DONOR",
                "organizationId": org_id,
                "organizationName": org["name"],
            }

        seed_batches = [
            {
                "donorName": "Kalyana Mantapa Banquet Hall",
                "donorAddress": "Nagarbhavi 2nd Stage, Outer Ring Rd, Bengaluru",
                "donorLatitude": 12.9612,
                "donorLongitude": 77.5128,
                "foodDescription": "Curd Rice & Kosambari",
                "foodCategory": FoodCategory.COOKED_MEAL,
                "storageCondition": StorageCondition.ROOM_TEMP,
                "quantityServings": 140,
                "preparedMinutesAgo": 95,
                "status": "AVAILABLE",
                "claimedByNgo": None,
                "pickupOtp": None,
                "offsetMinutes": -24,
            },
            {
                "donorName": "Nagarbhavi Darshini Tiffins",
                "donorAddress": "Nagarbhavi Circle, Bengaluru",
                "donorLatitude": 12.9631,
                "donorLongitude": 77.5142,
                "foodDescription": "Idli, Medu Vada & Sambar Trays",
                "foodCategory": FoodCategory.COOKED_MEAL,
                "storageCondition": StorageCondition.ROOM_TEMP,
                "quantityServings": 65,
                "preparedMinutesAgo": 195,
                "status": "CLAIMED",
                "claimedByNgo": "Anatha Ashrama Seva Trust",
                "pickupOtp": "4829",
                "offsetMinutes": -20,
            },
            {
                "donorName": "EWIT Campus Hostel & Mess",
                "donorAddress": "BEL Layout, Anjana Nagar, West Bengaluru",
                "donorLatitude": 12.9889,
                "donorLongitude": 77.4910,
                "foodDescription": "Steamed Rice, Dal Tadka & Chapati Packs",
                "foodCategory": FoodCategory.COOKED_MEAL,
                "storageCondition": StorageCondition.HOT_HELD,
                "quantityServings": 185,
                "preparedMinutesAgo": 70,
                "status": "AVAILABLE",
                "claimedByNgo": None,
                "pickupOtp": None,
                "offsetMinutes": -16,
            },
            {
                "donorName": "Vijayanagar Heritage Bakery",
                "donorAddress": "Chord Rd, Vijayanagar, West Bengaluru",
                "donorLatitude": 12.9718,
                "donorLongitude": 77.5356,
                "foodDescription": "Whole Wheat Pav, Buns & Fruit Loaves",
                "foodCategory": FoodCategory.BAKERY,
                "storageCondition": StorageCondition.ROOM_TEMP,
                "quantityServings": 90,
                "preparedMinutesAgo": 150,
                "status": "AVAILABLE",
                "claimedByNgo": None,
                "pickupOtp": None,
                "offsetMinutes": -12,
            },
            {
                "donorName": "Anjana Nagar Spice Kitchen",
                "donorAddress": "80 Feet Rd, Annapurneshwari Nagar, Bengaluru",
                "donorLatitude": 12.9792,
                "donorLongitude": 77.5015,
                "foodDescription": "Vegetable Pulao & Boondi Raita Containers",
                "foodCategory": FoodCategory.COOKED_MEAL,
                "storageCondition": StorageCondition.REFRIGERATED,
                "quantityServings": 110,
                "preparedMinutesAgo": 120,
                "status": "AVAILABLE",
                "claimedByNgo": None,
                "pickupOtp": None,
                "offsetMinutes": -8,
            },
            {
                "donorName": "Vijayanagar Heritage Bakery",
                "donorAddress": "Chord Rd, Vijayanagar, West Bengaluru",
                "donorLatitude": 12.9718,
                "donorLongitude": 77.5356,
                "foodDescription": "Sealed Millet Biscuits & Dry Snack Cartons",
                "foodCategory": FoodCategory.PACKAGED,
                "storageCondition": StorageCondition.ROOM_TEMP,
                "quantityServings": 120,
                "preparedMinutesAgo": 240,
                "status": "AVAILABLE",
                "claimedByNgo": None,
                "pickupOtp": None,
                "offsetMinutes": -4,
            },
        ]

        for batch in seed_batches:
            created_at = now + timedelta(minutes=batch["offsetMinutes"])
            claimed_at = (created_at + timedelta(minutes=6)).isoformat() if batch["status"] == "CLAIMED" else None
            self._create_donation_record(
                donor_name=batch["donorName"],
                donor_address=batch["donorAddress"],
                donor_lat=batch["donorLatitude"],
                donor_lon=batch["donorLongitude"],
                food_description=batch["foodDescription"],
                food_category=batch["foodCategory"],
                storage_condition=batch["storageCondition"],
                quantity_servings=batch["quantityServings"],
                prepared_minutes_ago=batch["preparedMinutesAgo"],
                status=batch["status"],
                claimed_by_ngo=batch["claimedByNgo"],
                pickup_otp=batch["pickupOtp"],
                created_at=created_at,
                claimed_at=claimed_at,
            )

    def verified_ngo_inputs(self) -> list[VerifiedNgoInput]:
        return [
            VerifiedNgoInput(
                id=org["id"],
                name=org["name"],
                latitude=org["latitude"],
                longitude=org["longitude"],
                max_capacity=max(1, int(org["maxCapacity"])),
            )
            for org in self.organizations.values()
            if org["role"] == "NGO" and org["verified"]
        ]

    def _create_donation_record(
        self,
        *,
        donor_name: str,
        donor_address: str,
        donor_lat: float,
        donor_lon: float,
        food_description: str,
        food_category: FoodCategory,
        storage_condition: StorageCondition,
        quantity_servings: int,
        prepared_minutes_ago: int,
        status: str = "AVAILABLE",
        claimed_by_ngo: Optional[str] = None,
        pickup_otp: Optional[str] = None,
        created_at: Optional[datetime] = None,
        claimed_at: Optional[str] = None,
    ) -> dict[str, Any]:
        ts = created_at or datetime.now(timezone.utc)
        analysis = run_spoilage_analysis(
            AnalyzeDonationRequest(
                food_category=food_category,
                storage_condition=storage_condition,
                quantity_servings=quantity_servings,
                donor_lat=donor_lat,
                donor_lon=donor_lon,
                prepared_minutes_ago=prepared_minutes_ago,
                verified_ngos=self.verified_ngo_inputs(),
            ),
            now=ts,
        )

        rec_json_items = [
            {
                "id": ngo.id,
                "name": ngo.name,
                "latitude": ngo.latitude,
                "longitude": ngo.longitude,
                "maxCapacity": ngo.max_capacity,
                "max_capacity": ngo.max_capacity,
                "distanceKm": ngo.distance_km,
                "distance_km": ngo.distance_km,
                "capacityFitRatio": ngo.capacity_fit_ratio,
                "capacity_fit_ratio": ngo.capacity_fit_ratio,
                "matchScore": ngo.match_score,
                "match_score": ngo.match_score,
                "fitLabel": ngo.fit_label,
                "fit_label": ngo.fit_label,
            }
            for ngo in analysis.recommended_ngos
        ]

        top_ngo = analysis.recommended_ngos[0] if analysis.recommended_ngos else None
        donation_id = self.next_donation_id
        self.next_donation_id += 1

        record = {
            "id": donation_id,
            "donorName": donor_name,
            "foodDescription": food_description,
            "foodCategory": food_category.value,
            "storageCondition": storage_condition.value,
            "quantityServings": quantity_servings,
            "preparedMinutesAgo": prepared_minutes_ago,
            "donorLatitude": donor_lat,
            "donorLongitude": donor_lon,
            "donorAddress": donor_address,
            "urgencyScore": analysis.urgency_score,
            "urgencyLevel": analysis.urgency_level.value,
            "remainingSafeMinutes": analysis.remaining_safe_minutes,
            "expiresAt": analysis.expires_at_iso,
            "co2SavedKg": analysis.co2_saved_kg,
            "recommendedNgoName": top_ngo.name if top_ngo else None,
            "recommendedNgoDistanceKm": top_ngo.distance_km if top_ngo else None,
            "recommendedNgosJson": json.dumps(rec_json_items),
            "analysisSource": "FASTAPI_VERCEL",
            "status": status,
            "claimedByNgo": claimed_by_ngo,
            "pickupOtp": pickup_otp,
            "createdAt": ts.isoformat(),
            "claimedAt": claimed_at,
            "collectedAt": None,
        }
        self.donations[donation_id] = record
        return record


store = DemoStore()


# ---------------------------------------------------------------------------
# Token & Auth Helpers
# ---------------------------------------------------------------------------

def _sign_username(username: str) -> str:
    payload = base64.urlsafe_b64encode(username.encode("utf-8")).decode("ascii").rstrip("=")
    sig = hmac.new(TOKEN_SECRET, payload.encode("utf-8"), hashlib.sha256).hexdigest()[:24]
    return f"{payload}.{sig}"


def _verify_signed_token(token: str) -> Optional[str]:
    if not token or token in store.revoked_tokens or "." not in token:
        return None
    payload, sig = token.split(".", 1)
    expected = hmac.new(TOKEN_SECRET, payload.encode("utf-8"), hashlib.sha256).hexdigest()[:24]
    if not hmac.compare_digest(sig, expected):
        return None
    padding = "=" * (-len(payload) % 4)
    try:
        return base64.urlsafe_b64decode(payload + padding).decode("utf-8")
    except Exception:
        return None


def _build_session_info(token: str, user: dict[str, Any]) -> dict[str, Any]:
    org_id = user.get("organizationId")
    org = store.organizations.get(org_id) if org_id is not None else None
    return {
        "token": token,
        "username": user["username"],
        "fullName": user["fullName"],
        "role": user["role"],
        "organizationId": org_id,
        "organizationName": org["name"] if org else user.get("organizationName"),
        "organizationVerified": bool(org["verified"]) if org else True,
    }


def _resolve_user_from_token(token: Optional[str]) -> Optional[dict[str, Any]]:
    if not token or token in store.revoked_tokens:
        return None
    username = store.sessions.get(token) or _verify_signed_token(token)
    if not username:
        return None
    return store.users.get(username)


def _require_dispatch_if_authenticated(x_auth_token: Optional[str]) -> Optional[dict[str, Any]]:
    if not x_auth_token:
        return None
    user = _resolve_user_from_token(x_auth_token)
    if not user:
        raise HTTPException(status_code=403, detail="Invalid or expired session token.")
    if user["role"] != "DISPATCH_MANAGER":
        raise HTTPException(status_code=403, detail="Only Dispatch Managers can perform this action.")
    return user


# ---------------------------------------------------------------------------
# FastAPI App & Custom Error Shape ({"error": ...})
# ---------------------------------------------------------------------------

app = FastAPI(
    title="AnnaDhara Platform API (Vercel)",
    description="Surplus food rescue API, auth, organization registry, and spoilage triage.",
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.exception_handler(HTTPException)
async def http_exception_handler(_request: Request, exc: HTTPException) -> JSONResponse:
    return JSONResponse(status_code=exc.status_code, content={"error": str(exc.detail)})


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(_request: Request, exc: RequestValidationError) -> JSONResponse:
    first = exc.errors()[0] if exc.errors() else {"msg": "Invalid request payload"}
    field = ".".join(str(loc) for loc in first.get("loc", []) if loc != "body")
    msg = f"{field}: {first.get('msg')}" if field else str(first.get("msg"))
    return JSONResponse(status_code=400, content={"error": msg})


# ---------------------------------------------------------------------------
# Health & Stats Endpoints
# ---------------------------------------------------------------------------

@app.get("/api/health")
@app.get("/api/v1/health")
def health() -> dict[str, Any]:
    return {
        "status": "UP",
        "service": "annadhara-vercel-fastapi",
        "aiServiceOnline": True,
    }


@app.get("/api/v1/stats")
def get_stats() -> dict[str, Any]:
    with store.lock:
        donations = list(store.donations.values())
        collected = [d for d in donations if d["status"] == "COLLECTED"]
        available = sum(1 for d in donations if d["status"] == "AVAILABLE")
        claimed = sum(1 for d in donations if d["status"] == "CLAIMED")
        meals_rescued = sum(int(d["quantityServings"]) for d in collected)
        co2_prevented = round(sum(float(d["co2SavedKg"]) for d in collected), 2)
        return {
            "totalMealsRescued": meals_rescued,
            "totalCo2PreventedKg": co2_prevented,
            "availableBatches": available,
            "claimedBatches": claimed,
            "collectedBatches": len(collected),
            "aiServiceOnline": True,
        }


# ---------------------------------------------------------------------------
# Authentication Endpoints
# ---------------------------------------------------------------------------

@app.post("/api/v1/auth/login")
def login(payload: LoginRequest) -> dict[str, Any]:
    username = payload.username.strip().lower()
    with store.lock:
        user = store.users.get(username)
        if not user or user["password"] != payload.password:
            raise HTTPException(status_code=400, detail="Invalid email or password.")
        if payload.expectedRole and user["role"] != payload.expectedRole:
            raise HTTPException(
                status_code=403,
                detail=f"This account belongs to {user['role']} portal, not {payload.expectedRole}.",
            )
        token = _sign_username(username)
        store.revoked_tokens.discard(token)
        store.sessions[token] = username
        return _build_session_info(token, user)


@app.post("/api/v1/auth/register-donor", status_code=201)
def register_donor(payload: RegisterDonorRequest) -> dict[str, Any]:
    username = payload.username.strip().lower()
    org_name = payload.organizationName.strip()
    address = payload.address.strip()
    license_num = payload.licenseNumber.strip()
    phone = payload.contactPhone.strip()
    full_name = (payload.fullName or org_name).strip()

    if not username or not payload.password.strip() or not org_name or not address or not license_num or not phone:
        raise HTTPException(status_code=400, detail="All donor registration fields are required.")

    with store.lock:
        if username in store.users:
            raise HTTPException(status_code=400, detail="An account with this email already exists.")

        org_id = store.next_org_id
        store.next_org_id += 1
        store.organizations[org_id] = {
            "id": org_id,
            "name": org_name,
            "role": "DONOR",
            "address": address,
            "latitude": float(payload.latitude if payload.latitude is not None else 12.9716),
            "longitude": float(payload.longitude if payload.longitude is not None else 77.5946),
            "maxCapacity": 0,
            "licenseNumber": license_num,
            "contactPerson": full_name,
            "contactPhone": phone,
            "email": username,
            "verified": False,
            "verificationStatus": "PENDING",
        }
        user = {
            "username": username,
            "password": payload.password,
            "fullName": full_name,
            "role": "DONOR",
            "organizationId": org_id,
            "organizationName": org_name,
        }
        store.users[username] = user
        token = _sign_username(username)
        store.sessions[token] = username
        return _build_session_info(token, user)


@app.get("/api/v1/auth/me")
def current_session(x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token")) -> dict[str, Any]:
    with store.lock:
        user = _resolve_user_from_token(x_auth_token)
        if not user or not x_auth_token:
            raise HTTPException(status_code=400, detail="Invalid or expired session token.")
        return _build_session_info(x_auth_token, user)


@app.post("/api/v1/auth/logout", status_code=204)
def logout(x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token")) -> Response:
    if x_auth_token:
        with store.lock:
            store.sessions.pop(x_auth_token, None)
            store.revoked_tokens.add(x_auth_token)
    return Response(status_code=204)


# ---------------------------------------------------------------------------
# Organizations & Ashramas Registry Endpoints
# ---------------------------------------------------------------------------

@app.get("/api/v1/organizations")
def list_organizations(
    role: Optional[str] = Query(default=None),
    verifiedOnly: bool = Query(default=False),
) -> list[dict[str, Any]]:
    role_filter = role.strip().upper() if role else None
    with store.lock:
        items = list(store.organizations.values())
        if role_filter:
            items = [org for org in items if org["role"].upper() == role_filter]
        if verifiedOnly:
            items = [org for org in items if org["verified"]]
        return sorted(items, key=lambda org: org["id"])


@app.post("/api/v1/organizations", status_code=201)
def create_organization(
    payload: OrganizationPayload,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    role_norm = payload.role.strip().upper()
    if role_norm not in {"DONOR", "NGO"}:
        raise HTTPException(status_code=400, detail="Organization role must be DONOR or NGO.")
    if not payload.name.strip() or not payload.address.strip():
        raise HTTPException(status_code=400, detail="Organization name and address are required.")

    with store.lock:
        _require_dispatch_if_authenticated(x_auth_token)
        org_id = store.next_org_id
        store.next_org_id += 1
        verified = bool(payload.verified)
        record = {
            "id": org_id,
            "name": payload.name.strip(),
            "role": role_norm,
            "address": payload.address.strip(),
            "latitude": payload.latitude,
            "longitude": payload.longitude,
            "maxCapacity": payload.maxCapacity if role_norm == "NGO" else 0,
            "licenseNumber": (payload.licenseNumber or "").strip(),
            "contactPerson": (payload.contactPerson or "").strip(),
            "contactPhone": (payload.contactPhone or "").strip(),
            "email": (payload.email or "").strip().lower(),
            "verified": verified,
            "verificationStatus": "VERIFIED" if verified else "PENDING",
        }
        store.organizations[org_id] = record
        return record


@app.put("/api/v1/organizations/{org_id}")
def update_organization(
    org_id: int,
    payload: OrganizationPayload,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    role_norm = payload.role.strip().upper()
    if role_norm not in {"DONOR", "NGO"}:
        raise HTTPException(status_code=400, detail="Organization role must be DONOR or NGO.")

    with store.lock:
        _require_dispatch_if_authenticated(x_auth_token)
        existing = store.organizations.get(org_id)
        if not existing:
            raise HTTPException(status_code=404, detail="Organization not found.")

        verified = bool(payload.verified)
        existing.update(
            {
                "name": payload.name.strip(),
                "role": role_norm,
                "address": payload.address.strip(),
                "latitude": payload.latitude,
                "longitude": payload.longitude,
                "maxCapacity": payload.maxCapacity if role_norm == "NGO" else 0,
                "licenseNumber": (payload.licenseNumber or "").strip(),
                "contactPerson": (payload.contactPerson or "").strip(),
                "contactPhone": (payload.contactPhone or "").strip(),
                "email": (payload.email or "").strip().lower(),
                "verified": verified,
                "verificationStatus": "VERIFIED" if verified else "PENDING",
            }
        )
        return existing


@app.post("/api/v1/organizations/{org_id}/verify")
def verify_organization(
    org_id: int,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    with store.lock:
        _require_dispatch_if_authenticated(x_auth_token)
        existing = store.organizations.get(org_id)
        if not existing:
            raise HTTPException(status_code=404, detail="Organization not found.")
        existing["verified"] = True
        existing["verificationStatus"] = "VERIFIED"
        return existing


@app.post("/api/v1/organizations/{org_id}/revoke")
def revoke_organization(
    org_id: int,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    with store.lock:
        _require_dispatch_if_authenticated(x_auth_token)
        existing = store.organizations.get(org_id)
        if not existing:
            raise HTTPException(status_code=404, detail="Organization not found.")
        existing["verified"] = False
        existing["verificationStatus"] = "PENDING"
        return existing


# ---------------------------------------------------------------------------
# Donations & FCFS Dispatch Handover Endpoints
# ---------------------------------------------------------------------------

STATUS_ORDER = {"AVAILABLE": 0, "CLAIMED": 1, "COLLECTED": 2}


@app.get("/api/v1/donations")
def list_donations() -> list[dict[str, Any]]:
    with store.lock:
        items = list(store.donations.values())
        items.sort(key=lambda d: (STATUS_ORDER.get(d["status"], 99), d["id"]))
        return items


@app.post("/api/v1/donations", status_code=201)
def create_donation(
    payload: CreateDonationRequest,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    with store.lock:
        donor_name = (payload.donorName or "").strip()
        donor_address = (payload.donorAddress or "").strip()
        donor_lat = payload.donorLatitude
        donor_lon = payload.donorLongitude

        if x_auth_token:
            user = _resolve_user_from_token(x_auth_token)
            if not user:
                raise HTTPException(status_code=403, detail="Invalid or expired session token.")
            if user["role"] == "DONOR":
                org = store.organizations.get(user.get("organizationId"))
                if not org or not org["verified"]:
                    raise HTTPException(
                        status_code=403,
                        detail="Your donor account is pending verification by Dispatch Management.",
                    )
                donor_name = org["name"]
                if not donor_address:
                    donor_address = org["address"]
                if payload.donorLatitude == 12.9631 and payload.donorLongitude == 77.5142:
                    donor_lat = org["latitude"]
                    donor_lon = org["longitude"]

        if not donor_name:
            raise HTTPException(status_code=400, detail="Donor organization name is required.")
        if not payload.foodDescription.strip():
            raise HTTPException(status_code=400, detail="Food description is required.")
        if not donor_address:
            donor_address = "Bengaluru"

        return store._create_donation_record(
            donor_name=donor_name,
            donor_address=donor_address,
            donor_lat=donor_lat,
            donor_lon=donor_lon,
            food_description=payload.foodDescription.strip(),
            food_category=payload.foodCategory,
            storage_condition=payload.storageCondition,
            quantity_servings=payload.quantityServings,
            prepared_minutes_ago=payload.preparedMinutesAgo,
        )


@app.post("/api/v1/donations/{donation_id}/claim")
def claim_donation(
    donation_id: int,
    payload: ClaimRequest,
    x_auth_token: Optional[str] = Header(default=None, alias="X-Auth-Token"),
) -> dict[str, Any]:
    ngo_name = payload.ngoName.strip()
    if not ngo_name:
        raise HTTPException(status_code=400, detail="NGO/Ashrama name is required.")

    with store.lock:
        _require_dispatch_if_authenticated(x_auth_token)
        donation = store.donations.get(donation_id)
        if not donation:
            raise HTTPException(status_code=404, detail="Donation batch not found.")
        if donation["status"] != "AVAILABLE":
            raise HTTPException(status_code=400, detail=f"Batch is already {donation['status']}.")

        verified_ngos = [
            org
            for org in store.organizations.values()
            if org["role"] == "NGO" and org["verified"] and org["name"].lower() == ngo_name.lower()
        ]
        if not verified_ngos:
            raise HTTPException(status_code=400, detail="Selected NGO/Ashrama must be a verified partner.")

        donation["status"] = "CLAIMED"
        donation["claimedByNgo"] = verified_ngos[0]["name"]
        donation["pickupOtp"] = f"{random.randint(1000, 9999)}"
        donation["claimedAt"] = datetime.now(timezone.utc).isoformat()
        return donation


@app.post("/api/v1/donations/{donation_id}/collect")
def collect_donation(donation_id: int, payload: CollectRequest) -> dict[str, Any]:
    otp = payload.otp.strip()
    with store.lock:
        donation = store.donations.get(donation_id)
        if not donation:
            raise HTTPException(status_code=404, detail="Donation batch not found.")
        if donation["status"] != "CLAIMED":
            raise HTTPException(status_code=400, detail="Only CLAIMED batches can complete handover.")
        if not otp or otp != donation.get("pickupOtp"):
            raise HTTPException(status_code=400, detail="Invalid 4-digit handover PIN.")

        donation["status"] = "COLLECTED"
        donation["collectedAt"] = datetime.now(timezone.utc).isoformat()
        return donation


@app.post("/api/v1/analyze-donation", response_model=AnalyzeDonationResponse)
def analyze_donation_endpoint(payload: AnalyzeDonationRequest) -> AnalyzeDonationResponse:
    return run_spoilage_analysis(payload)
