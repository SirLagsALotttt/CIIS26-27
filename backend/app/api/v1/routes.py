from fastapi import APIRouter
from app.schemas import GenerateRoutesRequest, GenerateRoutesResponse
from app.services.ors_service import generate
from app.storage import insert_routes

router = APIRouter(prefix="/routes", tags=["Routes"])

@router.post("/generate", response_model=GenerateRoutesResponse)
async def generate_routes(body: GenerateRoutesRequest):
    routes = await generate(body.start, body.distanceKm, body.options)
    insert_routes(routes)
    return GenerateRoutesResponse(routes=routes)
