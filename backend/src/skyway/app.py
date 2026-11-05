import logging
import time
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from zoneinfo import ZoneInfo
import httpx
from fastapi import FastAPI, Query
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import ValidationError
from .models import ApiError, SearchQuery, SearchResponse
from .settings import Settings
from .quota import QuotaStore
from .provider import SerpApiProvider
from .normalize import normalize, airports

def create_app(settings: Settings | None = None, transport=None) -> FastAPI:
    settings=settings or Settings()
    # httpx INFO logs contain the upstream URL including the API key.
    logging.getLogger("httpx").setLevel(logging.WARNING)
    logging.getLogger("httpcore").setLevel(logging.WARNING)
    @asynccontextmanager
    async def lifespan(app):
        async with httpx.AsyncClient(timeout=30,transport=transport) as client:
            app.state.provider=SerpApiProvider(client,settings.api_key)
            app.state.quota=QuotaStore(settings.quota_path,settings.hourly,settings.monthly)
            yield
    app=FastAPI(title="SkyWay read-only search",lifespan=lifespan)
    @app.exception_handler(ApiError)
    async def api_error(request,error):
        return JSONResponse(status_code=error.status,content={"error":{"code":error.code,"retryAfterSeconds":error.retry}})
    @app.exception_handler(RequestValidationError)
    async def validation_error(request,error):
        return JSONResponse(status_code=400,content={"error":{"code":"VALIDATION","retryAfterSeconds":None}})
    @app.get('/api/flights',response_model=SearchResponse)
    async def flights(origin: str, destination: str, date: str, force: bool=False):
        try:
            query=SearchQuery(origin=origin,destination=destination,date=date)
            lookup=airports()
            if origin==destination or origin not in lookup or destination not in lookup: raise ValueError()
            if query.date<datetime.now(ZoneInfo(lookup[origin].timezone)).date(): raise ValueError()
        except (ValueError,ValidationError): raise ApiError("VALIDATION",400) from None
        if not settings.api_key: raise ApiError("UPSTREAM_AUTH",503)
        app.state.quota.reserve(query.key,force,time.time())
        raw=await app.state.provider.search(query,force)
        return normalize(raw,query,datetime.now(timezone.utc))
    return app

app=create_app()
