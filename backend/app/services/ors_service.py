"""Generate road-network round-trip walks using OpenRouteService.

ORS uses [longitude, latitude] while the Android client consumes {lat, lng}.
Set DEMO_ROUTES=1 for synthetic local-only shapes without ORS credentials.
"""
import asyncio
import math
import os
from uuid import uuid4
import httpx
from fastapi import HTTPException
from app.schemas import GeoPoint, RouteOption, RouteStep

ORS_URL = "https://api.heigit.org/openrouteservice/v2/directions/foot-walking/geojson"

async def generate(start: GeoPoint, distance_km: float, count: int):
    if os.getenv("DEMO_ROUTES") == "1":
        return [_demo_route(start, distance_km, i) for i in range(count)]

    api_key = os.getenv("ORS_API_KEY", "").strip()
    if not api_key:
        raise HTTPException(503, "ORS_API_KEY missing. Set a valid key or enable DEMO_ROUTES=1.")

    async with httpx.AsyncClient(timeout=35.0) as client:
        async def one(index: int):
            body = {
                "coordinates": [[start.lng, start.lat]],
                "options": {"round_trip": {
                    "length": int(distance_km * 1000),
                    "points": 3 + index,
                    "seed": 101 + index * 137,
                }},
                "instructions": True,
                "language": "en",
            }
            try:
                response = await client.post(
                    ORS_URL, json=body,
                    headers={"Authorization": api_key, "Content-Type": "application/json"},
                )
                response.raise_for_status()
                data = response.json()
                feature = data["features"][0]
                coords = feature["geometry"]["coordinates"]
                summary = feature["properties"]["summary"]
                points = [GeoPoint(lat=c[1], lng=c[0]) for c in coords]
                if len(points) < 2:
                    raise ValueError("ORS returned an empty route")
                steps = [RouteStep(instruction=step["instruction"], pointIndex=step["way_points"][0])
                         for segment in feature["properties"].get("segments", [])
                         for step in segment.get("steps", [])
                         if 0 <= step["way_points"][0] < len(points)]
                return RouteOption(
                    id=str(uuid4()),
                    distanceKm=round(summary["distance"] / 1000, 2),
                    durationMin=max(1, round(summary["duration"] / 60)),
                    points=points,
                    source="ors",
                    steps=steps,
                )
            except (httpx.HTTPError, KeyError, IndexError, ValueError) as exc:
                # Never include the request headers or an API key in a response.
                raise HTTPException(502, f"Unable to generate route option {index + 1} from ORS") from exc
        return list(await asyncio.gather(*(one(i) for i in range(count))))

def _demo_route(start: GeoPoint, distance_km: float, option: int) -> RouteOption:
    """A geometric sample, NOT a walkable/road-routed route."""
    radius_m = distance_km * 1000 / (2 * math.pi)
    angle_offset = option * 0.9
    lat_scale = 111_320
    lon_scale = max(1000.0, lat_scale * math.cos(math.radians(start.lat)))
    points = []
    for n in range(33):
        angle = 2 * math.pi * n / 32
        dx = radius_m * (math.cos(angle + angle_offset) - math.cos(angle_offset))
        dy = radius_m * (math.sin(angle + angle_offset) - math.sin(angle_offset))
        points.append(GeoPoint(lat=start.lat + dy / lat_scale, lng=start.lng + dx / lon_scale))
    return RouteOption(id=str(uuid4()), distanceKm=round(distance_km, 2),
                       durationMin=round(distance_km * 12), points=points, source="demo")
