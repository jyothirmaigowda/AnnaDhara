"""Integration tests for AnnaDhara Vercel FastAPI backend (api/index.py)."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from api.index import DemoStore, app, store  # noqa: E402


@pytest.fixture(autouse=True)
def reset_store() -> None:
    fresh = DemoStore()
    store.organizations = fresh.organizations
    store.users = fresh.users
    store.donations = fresh.donations
    store.sessions = {}
    store.revoked_tokens = set()
    store.next_org_id = fresh.next_org_id
    store.next_donation_id = fresh.next_donation_id


client = TestClient(app)


def test_health_and_initial_stats() -> None:
    health_res = client.get("/api/v1/health")
    assert health_res.status_code == 200
    assert health_res.json()["status"] == "UP"
    assert health_res.json()["aiServiceOnline"] is True

    stats_res = client.get("/api/v1/stats")
    assert stats_res.status_code == 200
    stats = stats_res.json()
    assert stats["availableBatches"] == 5
    assert stats["claimedBatches"] == 1
    assert stats["collectedBatches"] == 0
    assert stats["totalMealsRescued"] == 0


def test_login_role_validation_and_error_shape() -> None:
    bad = client.post(
        "/api/v1/auth/login",
        json={"username": "dispatch@annadhara.org", "password": "wrong", "expectedRole": "DISPATCH_MANAGER"},
    )
    assert bad.status_code == 400
    assert "error" in bad.json()

    mismatch = client.post(
        "/api/v1/auth/login",
        json={"username": "ewit@annadhara.org", "password": "donor123", "expectedRole": "DISPATCH_MANAGER"},
    )
    assert mismatch.status_code == 403
    assert "error" in mismatch.json()

    ok = client.post(
        "/api/v1/auth/login",
        json={"username": "dispatch@annadhara.org", "password": "dispatch123", "expectedRole": "DISPATCH_MANAGER"},
    )
    assert ok.status_code == 200
    token = ok.json()["token"]

    me = client.get("/api/v1/auth/me", headers={"X-Auth-Token": token})
    assert me.status_code == 200
    assert me.json()["role"] == "DISPATCH_MANAGER"

    logout = client.post("/api/v1/auth/logout", headers={"X-Auth-Token": token})
    assert logout.status_code == 204
    after_logout = client.get("/api/v1/auth/me", headers={"X-Auth-Token": token})
    assert after_logout.status_code == 400


def test_donor_verification_gate_and_fcfs_rescue_flow() -> None:
    reg = client.post(
        "/api/v1/auth/register-donor",
        json={
            "username": "newhostel@annadhara.org",
            "password": "secret",
            "fullName": "Kiran Kumar",
            "organizationName": "Rajajinagar Student Mess",
            "address": "Rajajinagar 2nd Block, Bengaluru",
            "licenseNumber": "FSSAI-999111",
            "contactPhone": "+91 98450 00001",
            "latitude": 12.9901,
            "longitude": 77.5522,
        },
    )
    assert reg.status_code == 201
    donor_token = reg.json()["token"]
    org_id = reg.json()["organizationId"]
    assert reg.json()["organizationVerified"] is False

    # Pending donor cannot create a donation
    blocked = client.post(
        "/api/v1/donations",
        headers={"X-Auth-Token": donor_token},
        json={
            "foodDescription": "Hot Bisi Bele Bath",
            "foodCategory": "COOKED_MEAL",
            "storageCondition": "HOT_HELD",
            "quantityServings": 80,
            "preparedMinutesAgo": 25,
        },
    )
    assert blocked.status_code == 403
    assert "verification" in blocked.json()["error"].lower()

    # Dispatch manager logs in and verifies donor
    mgr_login = client.post(
        "/api/v1/auth/login",
        json={"username": "dispatch@annadhara.org", "password": "dispatch123", "expectedRole": "DISPATCH_MANAGER"},
    )
    mgr_token = mgr_login.json()["token"]

    verify = client.post(
        f"/api/v1/organizations/{org_id}/verify",
        headers={"X-Auth-Token": mgr_token},
    )
    assert verify.status_code == 200
    assert verify.json()["verified"] is True

    # Verified donor posts food batch
    created = client.post(
        "/api/v1/donations",
        headers={"X-Auth-Token": donor_token},
        json={
            "foodDescription": "Hot Bisi Bele Bath",
            "foodCategory": "COOKED_MEAL",
            "storageCondition": "HOT_HELD",
            "quantityServings": 80,
            "preparedMinutesAgo": 25,
        },
    )
    assert created.status_code == 201
    batch = created.json()
    assert batch["donorName"] == "Rajajinagar Student Mess"
    assert batch["status"] == "AVAILABLE"
    assert batch["recommendedNgoName"] is not None
    recs = json.loads(batch["recommendedNgosJson"])
    assert len(recs) == 3

    # Dispatch manager claims the batch for a verified Ashrama
    claimed = client.post(
        f"/api/v1/donations/{batch['id']}/claim",
        headers={"X-Auth-Token": mgr_token},
        json={"ngoName": batch["recommendedNgoName"]},
    )
    assert claimed.status_code == 200
    otp = claimed.json()["pickupOtp"]
    assert len(otp) == 4 and otp.isdigit()

    # Wrong PIN rejected
    bad_collect = client.post(
        f"/api/v1/donations/{batch['id']}/collect",
        json={"otp": "0000" if otp != "0000" else "9999"},
    )
    assert bad_collect.status_code == 400
    assert "error" in bad_collect.json()

    # Correct PIN completes handover & updates stats
    collected = client.post(
        f"/api/v1/donations/{batch['id']}/collect",
        json={"otp": otp},
    )
    assert collected.status_code == 200
    assert collected.json()["status"] == "COLLECTED"

    stats = client.get("/api/v1/stats").json()
    assert stats["collectedBatches"] == 1
    assert stats["totalMealsRescued"] == 80
    assert stats["totalCo2PreventedKg"] == pytest.approx(90.0)


def test_organization_registry_management_and_analyze_endpoint() -> None:
    mgr_token = client.post(
        "/api/v1/auth/login",
        json={"username": "dispatch@annadhara.org", "password": "dispatch123", "expectedRole": "DISPATCH_MANAGER"},
    ).json()["token"]
    donor_token = client.post(
        "/api/v1/auth/login",
        json={"username": "ewit@annadhara.org", "password": "donor123", "expectedRole": "DONOR"},
    ).json()["token"]

    forbidden = client.post(
        "/api/v1/organizations",
        headers={"X-Auth-Token": donor_token},
        json={"name": "Unauthorized Trust", "role": "NGO", "address": "Bengaluru", "maxCapacity": 50},
    )
    assert forbidden.status_code == 403

    created_ngo = client.post(
        "/api/v1/organizations",
        headers={"X-Auth-Token": mgr_token},
        json={
            "name": "Sri Sai Seva Ashrama",
            "role": "NGO",
            "address": "Chandra Layout, Bengaluru",
            "latitude": 12.9585,
            "longitude": 77.5231,
            "maxCapacity": 140,
            "licenseNumber": "KA-BLR-NGO-1499",
            "contactPerson": "Mohan Kumar",
            "contactPhone": "+91 98440 12345",
            "email": "contact@saisaiseva.org",
            "verified": True,
        },
    )
    assert created_ngo.status_code == 201
    ngo_id = created_ngo.json()["id"]

    updated = client.put(
        f"/api/v1/organizations/{ngo_id}",
        headers={"X-Auth-Token": mgr_token},
        json={
            "name": "Sri Sai Seva Ashrama Trust",
            "role": "NGO",
            "address": "Chandra Layout Main Rd, Bengaluru",
            "latitude": 12.9585,
            "longitude": 77.5231,
            "maxCapacity": 160,
            "licenseNumber": "KA-BLR-NGO-1499",
            "contactPerson": "Mohan Kumar",
            "contactPhone": "+91 98440 12345",
            "email": "contact@saisaiseva.org",
            "verified": True,
        },
    )
    assert updated.status_code == 200
    assert updated.json()["maxCapacity"] == 160

    analyze = client.post(
        "/api/v1/analyze-donation",
        json={
            "food_category": "COOKED_MEAL",
            "storage_condition": "ROOM_TEMP",
            "quantity_servings": 50,
            "donor_lat": 12.9631,
            "donor_lon": 77.5142,
            "prepared_minutes_ago": 180,
            "verified_ngos": [
                {
                    "id": ngo_id,
                    "name": "Sri Sai Seva Ashrama Trust",
                    "latitude": 12.9585,
                    "longitude": 77.5231,
                    "max_capacity": 160,
                }
            ],
        },
    )
    assert analyze.status_code == 200
    body = analyze.json()
    assert body["urgency_level"] == "CRITICAL"
    assert len(body["recommended_ngos"]) == 1
