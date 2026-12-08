import os
from datetime import datetime, timezone
from uuid import uuid4
from fastapi import APIRouter, HTTPException
from app.schemas import CreateSessionRequest, Friend, SessionResponse
from app.storage import find_route, insert_session, find_session, start_session

router = APIRouter(tags=["Sessions"])

@router.get("/friends", response_model=list[Friend])
def list_friends():
    # This endpoint is a local integration stub. Wire it to the team's friends.py
    # with authenticated user identity; DO NOT use these demo IDs in production.
    if os.getenv("DEMO_ROUTES") == "1":
        return [Friend(id="demo-friend-1", name="Maya (demo)"),
                Friend(id="demo-friend-2", name="James (demo)"),
                Friend(id="demo-friend-3", name="Sophie (demo)")]
    return []

@router.post("/sessions", response_model=SessionResponse, status_code=201)
def create_session(body: CreateSessionRequest):
    route = find_route(str(body.routeId))
    if route is None:
        raise HTTPException(404, "Selected route not found. Generate a route first.")
    if body.startAt is not None:
        if body.startAt.tzinfo is None:
            raise HTTPException(422, "startAt must include a timezone")
        if body.startAt <= datetime.now(timezone.utc):
            raise HTTPException(422, "Scheduled start must be in the future")
    invited = list(dict.fromkeys(body.invitedFriendIds))
    session = SessionResponse(
        id=str(uuid4()), title=body.title, routeId=str(body.routeId),
        visibility=body.visibility, startAt=body.startAt,
        invitedFriendIds=invited,
        status="scheduled" if body.startAt else "ready", route=route,
    )
    insert_session(session)
    # In production, persist invitation records and dispatch FCM notifications here.
    return session

@router.get("/sessions/{session_id}", response_model=SessionResponse)
def get_session(session_id: str):
    result = find_session(session_id)
    if result is None:
        raise HTTPException(404, "Session not found")
    return result

@router.post("/sessions/{session_id}/start", response_model=SessionResponse)
def begin_session(session_id: str):
    session = find_session(session_id)
    if session is None:
        raise HTTPException(404, "Session not found")
    if session.status == "scheduled":
        raise HTTPException(409, "Scheduled session cannot be started with this action")
    start_session(session_id)
    return find_session(session_id)
