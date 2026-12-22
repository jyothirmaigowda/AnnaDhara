"""AnnaDhara Spoilage Triage & NGO Matchmaking Microservice (FastAPI)."""

from __future__ import annotations

import math
from datetime import datetime, timedelta, timezone
from enum import Enum
from typing import Union

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field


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


# Base safe consumption windows in minutes by (FoodCategory, StorageCondition)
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

app = FastAPI(
    title="AnnaDhara Spoilage & NGO Matchmaking Service",
    description="Real-time food spoilage triage, CO2e impact estimation, and Haversine NGO ranking.",
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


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


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP", "service": "annadhara-ai-triage"}


@app.post("/api/v1/analyze-donation", response_model=AnalyzeDonationResponse)
def analyze_donation(payload: AnalyzeDonationRequest) -> AnalyzeDonationResponse:
    base_minutes = BASE_SHELF_LIFE_MINUTES[(payload.food_category, payload.storage_condition)]
    remaining_safe_minutes = max(0, base_minutes - payload.prepared_minutes_ago)

    urgency_score, urgency_level = compute_urgency(
        food_category=payload.food_category,
        storage_condition=payload.storage_condition,
        quantity_servings=payload.quantity_servings,
        remaining_safe_minutes=remaining_safe_minutes,
    )

    expires_at = datetime.now(timezone.utc) + timedelta(minutes=remaining_safe_minutes)
    expires_at_iso = expires_at.isoformat().replace("+00:00", "Z")
    co2_saved_kg = round(payload.quantity_servings * KG_FOOD_PER_SERVING * KG_CO2E_PER_KG_FOOD, 2)

    recommended_ngos = rank_ngos(
        donor_lat=payload.donor_lat,
        donor_lon=payload.donor_lon,
        quantity_servings=payload.quantity_servings,
        verified_ngos=payload.verified_ngos,
    )

    top_match_note = (
        f"Top NGO: {recommended_ngos[0].name} ({recommended_ngos[0].distance_km} km)"
        if recommended_ngos
        else "No verified NGOs supplied"
    )
    triage_summary = (
        f"{urgency_level.value} ({urgency_score}/100) · {remaining_safe_minutes} min safe window · "
        f"{co2_saved_kg} kg CO2e prevented · {top_match_note}"
    )

    return AnalyzeDonationResponse(
        remaining_safe_minutes=remaining_safe_minutes,
        urgency_score=urgency_score,
        urgency_level=urgency_level,
        expires_at_iso=expires_at_iso,
        co2_saved_kg=co2_saved_kg,
        recommended_ngos=recommended_ngos,
        triage_summary=triage_summary,
    )
