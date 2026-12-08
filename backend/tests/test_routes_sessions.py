from datetime import datetime, timedelta, timezone
import pytest
from fastapi.testclient import TestClient
from app.main import app

@pytest.fixture()
def client(monkeypatch, tmp_path):
    monkeypatch.setenv("DEMO_ROUTES", "1")
    monkeypatch.setenv("JOYRUN_DB_PATH", str(tmp_path / "test.db"))
    return TestClient(app)

def make_route(client):
    res = client.post("/routes/generate", json={
        "start": {"lat": 49.945, "lng": 11.576}, "distanceKm": 5, "options": 3,
    })
    assert res.status_code == 200, res.text
    return res.json()["routes"]

def test_route_generation(client):
    routes = make_route(client)
    assert len(routes) == 3
    assert all(route["source"] == "demo" for route in routes)
    assert all(route["points"][0] == route["points"][-1] for route in routes)
    assert len(set(r["id"] for r in routes)) == 3

def test_invalid_distance(client):
    result = client.post("/routes/generate", json={"start": {"lat": 49.94, "lng": 11.57}, "distanceKm": -1})
    assert result.status_code == 422

def test_create_and_start_session(client):
    route = make_route(client)[0]
    result = client.post("/sessions", json={
        "title": "Saturday JoyRun", "routeId": route["id"],
        "visibility": "friends", "invitedFriendIds": ["demo-friend-1"],
    })
    assert result.status_code == 201, result.text
    data = result.json()
    assert data["route"]["id"] == route["id"]
    assert data["status"] == "ready"
    result2 = client.post(f"/sessions/{data['id']}/start")
    assert result2.status_code == 200
    assert result2.json()["status"] == "running"
    assert client.get(f"/sessions/{data['id']}").json()["status"] == "running"

def test_scheduled_session(client):
    route = make_route(client)[0]
    iso_time = (datetime.now(timezone.utc) + timedelta(days=2)).isoformat()
    result = client.post("/sessions", json={
        "title": "Sunday Park Run", "routeId": route["id"],
        "visibility": "public", "startAt": iso_time,
    })
    assert result.status_code == 201, result.text
    assert result.json()["status"] == "scheduled"
    assert client.post(f"/sessions/{result.json()['id']}/start").status_code == 409

def test_missing_route(client):
    result = client.post("/sessions", json={
        "title": "Missing Route", "routeId": "deadbeef-dead-beef-dead-beefdeadbeef",
        "visibility": "private",
    })
    assert result.status_code == 404

def test_friends_demo(client):
    result = client.get("/friends")
    assert result.status_code == 200
    assert len(result.json()) == 3

def test_ors_requires_key(client, monkeypatch):
    monkeypatch.setenv("DEMO_ROUTES", "0")
    monkeypatch.delenv("ORS_API_KEY", raising=False)
    response = client.post("/routes/generate", json={
        "start": {"lat": 49.945, "lng": 11.576}, "distanceKm": 5,
    })
    assert response.status_code == 503
    assert "ORS_API_KEY" in response.text

def test_ors_request_uses_lon_lat_and_round_trip(monkeypatch):
    import asyncio
    from app.schemas import GeoPoint
    from app.services import ors_service

    seen = []
    class FakeResponse:
        def raise_for_status(self):
            pass
        def json(self):
            return {"features": [{
                "geometry": {"coordinates": [[11.576, 49.945], [11.577, 49.946], [11.576, 49.945]]},
                "properties": {"summary": {"distance": 4800, "duration": 1800},
                               "segments": [{"steps": [{"instruction": "Head north", "way_points": [0, 1]}, {"instruction": "Turn left", "way_points": [1, 2]}]}]},
            }]}
    class FakeClient:
        def __init__(self, timeout):
            pass
        async def __aenter__(self):
            return self
        async def __aexit__(self, *args):
            return False
        async def post(self, url, json, headers):
            seen.append((url, json, headers))
            return FakeResponse()
    monkeypatch.setenv("DEMO_ROUTES", "0")
    monkeypatch.setenv("ORS_API_KEY", "test-private-ors-key")
    monkeypatch.setattr(ors_service.httpx, "AsyncClient", FakeClient)
    routes = asyncio.run(ors_service.generate(GeoPoint(lat=49.945, lng=11.576), 5.0, 2))
    assert len(routes) == 2
    assert seen[0][1]["coordinates"] == [[11.576, 49.945]]
    assert seen[0][1]["options"]["round_trip"]["length"] == 5000
    assert seen[0][2]["Authorization"] == "test-private-ors-key"
    assert routes[0].points[0] == GeoPoint(lat=49.945, lng=11.576)
    assert routes[0].distanceKm == 4.8
    assert routes[0].source == "ors"
    assert seen[0][1]["instructions"] is True
    assert seen[0][0] == "https://api.heigit.org/openrouteservice/v2/directions/foot-walking/geojson"
    assert routes[0].steps[1].instruction == "Turn left"
    assert routes[0].steps[1].pointIndex == 1

def test_random_group_run(client):
    result = client.post('/sessions', json={'title': 'Free run', 'visibility': 'friends'})
    assert result.status_code == 201, result.text
    data = result.json()
    assert data['route'] is None and data['routeId'] is None
    started = client.post(f"/sessions/{data['id']}/start")
    assert started.status_code == 200 and started.json()['status'] == 'running'
    assert client.get(f"/sessions/{data['id']}").json()['route'] is None

def test_random_scheduled_run(client):
    result = client.post('/sessions', json={'title': 'Free run later', 'visibility': 'private', 'startAt': (datetime.now(timezone.utc) + timedelta(days=1)).isoformat()})
    assert result.status_code == 201 and result.json()['status'] == 'scheduled'
