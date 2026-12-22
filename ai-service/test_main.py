"""Unit tests for the AnnaDhara FastAPI spoilage triage and NGO matching service."""

from fastapi.testclient import TestClient

from main import app

client = TestClient(app)


def test_health():
    res = client.get("/health")
    assert res.status_code == 200
    assert res.json()["status"] == "UP"


def test_analyze_critical_cooked_meal():
    payload = {
        "food_category": "COOKED_MEAL",
        "storage_condition": "ROOM_TEMP",
        "quantity_servings": 120,
        "donor_lat": 12.9614,
        "donor_lon": 77.5142,
        "prepared_minutes_ago": 180,
        "verified_ngos": [
            {
                "id": 1,
                "name": "Karnataka Mahila & Children Welfare Trust",
                "latitude": 12.9592,
                "longitude": 77.5110,
                "max_capacity": 250,
            },
            {
                "id": 2,
                "name": "Ramakrishna Sharadha Shakthi Kendra",
                "latitude": 12.9765,
                "longitude": 77.5038,
                "max_capacity": 180,
            },
            {
                "id": 3,
                "name": "Punarjanma Ashraya Dhama",
                "latitude": 12.9818,
                "longitude": 77.4865,
                "max_capacity": 80,
            },
            {
                "id": 4,
                "name": "Vijayanagar Annapoorna Community Kitchen",
                "latitude": 12.9708,
                "longitude": 77.5332,
                "max_capacity": 320,
            },
        ],
    }

    res = client.post("/api/v1/analyze-donation", json=payload)
    assert res.status_code == 200
    data = res.json()

    assert data["remaining_safe_minutes"] == 60
    assert data["urgency_level"] == "CRITICAL"
    assert 85 <= data["urgency_score"] <= 100
    assert data["co2_saved_kg"] == 135.0
    assert data["expires_at_iso"].endswith("Z")
    assert len(data["recommended_ngos"]) == 3
    assert data["recommended_ngos"][0]["name"] == "Karnataka Mahila & Children Welfare Trust"
    assert data["recommended_ngos"][0]["distance_km"] < 1.0


def test_analyze_packaged_refrigerated_standard():
    payload = {
        "food_category": "PACKAGED",
        "storage_condition": "REFRIGERATED",
        "quantity_servings": 40,
        "donor_lat": 12.9695,
        "donor_lon": 77.5356,
        "prepared_minutes_ago": 60,
        "verified_ngos": [],
    }

    res = client.post("/api/v1/analyze-donation", json=payload)
    assert res.status_code == 200
    data = res.json()
    assert data["urgency_level"] == "STANDARD"
    assert data["remaining_safe_minutes"] == 4260
    assert data["co2_saved_kg"] == 45.0
    assert data["recommended_ngos"] == []
