from fastapi import FastAPI
from app.api.v1.routes import router as route_router
from app.api.v1.sessions import router as session_router
import os
from pathlib import Path

properties_file = Path(__file__).resolve().parents[2] / "local.properties"

if properties_file.exists():
    for line in properties_file.read_text(encoding="utf-8").splitlines():
        if line.startswith("ORS_API_KEY="):
            os.environ.setdefault(
                "ORS_API_KEY",
                line.split("=", 1)[1].strip()
            )

os.environ.setdefault("DEMO_ROUTES", "0")
app = FastAPI(title="JoyRun — Route Planning & Sessions", version="0.1.0")
app.include_router(route_router)
app.include_router(session_router)

@app.get("/health")
def health():
    return {"status": "ok"}
