from fastapi import FastAPI
from app.api.v1.routes import router as route_router
from app.api.v1.sessions import router as session_router

app = FastAPI(title="JoyRun — Route Planning & Sessions", version="0.1.0")
app.include_router(route_router)
app.include_router(session_router)

@app.get("/health")
def health():
    return {"status": "ok"}
