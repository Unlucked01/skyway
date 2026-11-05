import httpx

URL = "https://serpapi.com/search.json"

def parameters(origin: str, destination: str, date: str, key: str, force: bool = False) -> dict:
    return dict(engine="google_flights", type=2, departure_id=origin,
                arrival_id=destination, outbound_date=date, adults=1, travel_class=1,
                stops=1, currency="RUB", api_key=key, no_cache=str(force).lower())

def sanitized(raw: dict) -> dict:
    # Only allowlisted result data, never metadata URLs or search credentials.
    return {name: raw.get(name, []) for name in ("best_flights", "other_flights")}

def probe(origin: str, destination: str, date: str, api_key: str) -> dict:
    if not api_key: raise ValueError("Set SERPAPI_API_KEY locally")
    try:
        r = httpx.get(URL, params=parameters(origin,destination,date,api_key), timeout=30)
        r.raise_for_status()
        body = r.json()
        if body.get("error"): raise ValueError("Provider rejected the search")
        return sanitized(body)
    except httpx.HTTPError:
        # httpx exception text includes the URL and API key; do not propagate it.
        raise ValueError("Provider request failed; verify credentials and quota") from None
