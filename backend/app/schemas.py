from datetime import datetime
from typing import Literal
from uuid import UUID
from pydantic import BaseModel, Field, field_validator

class GeoPoint(BaseModel):
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)

class GenerateRoutesRequest(BaseModel):
    start: GeoPoint
    distanceKm: float = Field(ge=2, le=20)
    options: int = Field(default=3, ge=1, le=3)

class RouteStep(BaseModel):
    instruction: str
    pointIndex: int = Field(ge=0)

class RouteOption(BaseModel):
    id: str
    distanceKm: float
    durationMin: int
    points: list[GeoPoint]
    source: Literal["ors", "demo"]
    steps: list[RouteStep] = Field(default_factory=list)

class GenerateRoutesResponse(BaseModel):
    routes: list[RouteOption]

class Friend(BaseModel):
    id: str
    name: str

class CreateSessionRequest(BaseModel):
    title: str = Field(min_length=3, max_length=70)
    routeId: UUID | None = None
    visibility: Literal["public", "friends", "private"]
    startAt: datetime | None = None  # None -> start now
    invitedFriendIds: list[str] = Field(default_factory=list, max_length=50)

    @field_validator("title")
    @classmethod
    def check_title(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("Title cannot be blank")
        return value.strip()

class SessionResponse(BaseModel):
    id: str
    title: str
    routeId: str | None
    visibility: str
    startAt: datetime | None
    invitedFriendIds: list[str]
    status: Literal["scheduled", "ready", "running"]
    route: RouteOption | None
