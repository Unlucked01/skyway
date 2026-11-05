import asyncio
import httpx
from .models import ApiError, SearchQuery
from .probe import URL, parameters

class SerpApiProvider:
    def __init__(self, client: httpx.AsyncClient, key: str):
        self.client,self.key=client,key

    async def search(self, query: SearchQuery, force: bool) -> dict:
        if not self.key: raise ApiError("UPSTREAM_AUTH",503)
        try:
            async with asyncio.timeout(30):
                response=await self.client.get(URL,params=parameters(query.origin,query.destination,str(query.date),self.key,force))
            if response.status_code in (401,403): raise ApiError("UPSTREAM_AUTH",503)
            if response.status_code==429:
                retry=response.headers.get('retry-after','60')
                raise ApiError("RATE_LIMITED",429,int(retry) if retry.isdigit() else 60)
            if response.status_code>=400: raise ApiError("UPSTREAM_UNAVAILABLE",503)
            body=response.json()
            if not isinstance(body,dict) or body.get('error'): raise ApiError("INVALID_RESPONSE")
            return body
        except (httpx.HTTPError,TimeoutError): raise ApiError("UPSTREAM_UNAVAILABLE",503) from None
        except ValueError: raise ApiError("INVALID_RESPONSE") from None
