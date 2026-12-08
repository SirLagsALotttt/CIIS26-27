"""Standalone SQLite storage for the demo; replace with your team's PostgreSQL models.

Generated routes and sessions survive a backend restart. No authentication is provided
in this student integration prototype; connect real users/permissions before deployment.
"""
import json
import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path

@contextmanager
def db():
    database_path = Path(os.getenv("JOYRUN_DB_PATH", "joyrun.sqlite3"))
    database_path.parent.mkdir(parents=True, exist_ok=True)
    connection = sqlite3.connect(database_path)
    connection.row_factory = sqlite3.Row
    try:
        connection.executescript("""
            CREATE TABLE IF NOT EXISTS routes (
                id TEXT PRIMARY KEY,
                payload TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sessions (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                route_id TEXT NOT NULL,
                visibility TEXT NOT NULL,
                start_at TEXT,
                invitees TEXT NOT NULL,
                status TEXT NOT NULL
            );
        """)
        yield connection
        connection.commit()
    finally:
        connection.close()

def insert_routes(routes):
    with db() as connection:
        connection.executemany(
            "INSERT INTO routes (id, payload) VALUES (?, ?)",
            [(r.id, r.model_dump_json()) for r in routes],
        )

def find_route(route_id: str):
    from app.schemas import RouteOption
    with db() as connection:
        result = connection.execute("SELECT payload FROM routes WHERE id = ?", (route_id,)).fetchone()
    return RouteOption.model_validate_json(result["payload"]) if result else None

def insert_session(session):
    with db() as connection:
        connection.execute(
            "INSERT INTO sessions (id,title,route_id,visibility,start_at,invitees,status) "
            "VALUES (?,?,?,?,?,?,?)",
            (session.id, session.title, session.routeId or "", session.visibility,
             session.startAt.isoformat() if session.startAt else None,
             json.dumps(session.invitedFriendIds), session.status),
        )

def find_session(session_id: str):
    from app.schemas import SessionResponse
    with db() as connection:
        record = connection.execute("SELECT * FROM sessions WHERE id = ?", (session_id,)).fetchone()
    if record is None:
        return None
    route = find_route(record["route_id"])
    return SessionResponse(
        id=record["id"], title=record["title"], routeId=record["route_id"] or None,
        visibility=record["visibility"], startAt=record["start_at"],
        invitedFriendIds=json.loads(record["invitees"]),
        status=record["status"], route=route,
    )

def start_session(session_id: str):
    with db() as connection:
        connection.execute("UPDATE sessions SET status = 'running' WHERE id = ?", (session_id,))
