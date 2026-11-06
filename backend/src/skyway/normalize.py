import hashlib
import json
import re
from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4
from zoneinfo import ZoneInfo
from .models import Airport, Flight, SearchQuery, SearchResponse, ApiError

AIRPORT_FILE = Path(__file__).resolve().parents[3] / "data/airports.json"

def airports() -> dict[str, Airport]:
    return {a["iata"]: Airport(**a) for a in json.loads(AIRPORT_FILE.read_text())}

def stamp(value: datetime) -> str:
    return value.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

def flight_id(number: str, origin: str, destination: str, departure_utc: str) -> str:
    values=[re.sub(r"\s+", "", number).upper(), origin, destination, departure_utc]
    return hashlib.sha256(json.dumps(values,separators=(",",":"),ensure_ascii=False).encode()).hexdigest()

def candidates(local: str, zone: str) -> set[datetime]:
    naive=datetime.strptime(local,"%Y-%m-%d %H:%M")
    tz=ZoneInfo(zone)
    result=set()
    for fold in (0,1):
        utc=naive.replace(tzinfo=tz,fold=fold).astimezone(timezone.utc)
        if utc.astimezone(tz).replace(tzinfo=None)==naive: result.add(utc)
    return result

def bounded(value: str, limit: int) -> str:
    if not isinstance(value,str) or not value or len(value.encode())>limit or any(ord(c)<32 for c in value):
        raise ValueError("invalid string")
    return value

def normalize(raw: dict, query: SearchQuery, fetched_at: datetime) -> SearchResponse:
    if not isinstance(raw,dict) or raw.get("error") or not any(k in raw for k in ("best_flights","other_flights")):
        raise ApiError("INVALID_RESPONSE")
    if raw.get("search_parameters",{}).get("currency","RUB") != "RUB": raise ApiError("INVALID_RESPONSE")
    lookup=airports()
    rows=[]
    for k in ("best_flights","other_flights"):
        v=raw.get(k,[])
        if not isinstance(v,list): raise ApiError("INVALID_RESPONSE")
        rows.extend(v)
    valid={}; rejected=0
    for row in rows:
        try:
            if len(row["flights"])!=1: raise ValueError("not nonstop")
            f=row["flights"][0]
            origin=lookup[f["departure_airport"]["id"]]; dest=lookup[f["arrival_airport"]["id"]]
            if (origin.iata,dest.iata)!=(query.origin,query.destination): raise ValueError("route mismatch")
            local=f["departure_airport"]["time"]
            if local[:10] != str(query.date): raise ValueError("date mismatch")
            duration=f["duration"]
            if type(duration) is not int or not 1<=duration<=10080: raise ValueError("duration")
            pairs=[(d,a) for d in candidates(local,origin.timezone)
                   for a in candidates(f["arrival_airport"]["time"],dest.timezone)
                   if (a-d).total_seconds()==duration*60]
            if len(pairs)!=1: raise ValueError("ambiguous time")
            d,a=pairs[0]
            number=re.sub(r"\s+","",f["flight_number"]).upper()
            if not re.fullmatch(r"[A-Z0-9]{2,16}",number): raise ValueError("number")
            price=row["price"]
            if type(price) is not int or price<0: raise ValueError("price")
            item=Flight(flightId=flight_id(number,origin.iata,dest.iata,stamp(d)),flightNumber=number,
                        airline=bounded(f["airline"],96),origin=origin,destination=dest,
                        departureUtc=stamp(d),arrivalUtc=stamp(a),durationMinutes=duration,
                        priceMinor=price*100,fetchedAt=stamp(fetched_at))
            if item.flightId not in valid or item.priceMinor<valid[item.flightId].priceMinor:
                valid[item.flightId]=item
        except (KeyError,ValueError,TypeError,IndexError): rejected+=1
    if rows and not valid: raise ApiError("INVALID_RESPONSE")
    return SearchResponse(searchKey=query.key,requestId=str(uuid4()),fetchedAt=stamp(fetched_at),
                          flights=sorted(valid.values(),key=lambda f:f.priceMinor),rejectedCount=rejected)
