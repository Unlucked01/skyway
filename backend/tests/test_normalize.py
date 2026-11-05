from datetime import datetime, timezone
import pytest
from skyway.models import SearchQuery, ApiError
from skyway.normalize import normalize, flight_id

NOW = datetime(2026, 11, 5, tzinfo=timezone.utc)

def raw(price=12345):
    return {"other_flights": [{"price": price, "total_duration": 90, "flights": [{
        "departure_airport": {"id": "CDG", "time": "2026-11-19 10:00"},
        "arrival_airport": {"id": "FRA", "time": "2026-11-19 11:30"},
        "flight_number": "AF 123", "airline": "Air France", "duration": 90}]}]}

QUERY = SearchQuery(origin="CDG", destination="FRA", date="2026-11-19")

def test_normalize_rub_utc_and_duplicates():
    source = raw()
    source["best_flights"] = raw(15000)["other_flights"]
    result = normalize(source, QUERY, NOW)
    assert len(result.flights) == 1
    f = result.flights[0]
    assert f.priceMinor == 1234500
    assert f.departureUtc == "2026-11-19T09:00:00Z"
    assert f.baggage is None
    assert f.providerObservedAt is None
    assert len(f.flightId) == 64

def test_empty_differs_from_invalid():
    assert normalize({"other_flights": []}, QUERY, NOW).flights == []
    with pytest.raises(ApiError, match="INVALID_RESPONSE"):
        normalize(raw(-1), QUERY, NOW)
    with pytest.raises(ApiError):
        normalize({"unexpected": 1}, QUERY, NOW)

def test_reject_oversize_and_wrong_airports():
    r = raw()
    r["other_flights"][0]["flights"][0]["airline"] = "я" * 100
    with pytest.raises(ApiError): normalize(r, QUERY, NOW)
    r = raw()
    r["other_flights"][0]["flights"][0]["arrival_airport"]["id"] = "LHR"
    with pytest.raises(ApiError): normalize(r, QUERY, NOW)

def test_dst_ambiguous_pair_rejected():
    r = raw()
    f = r["other_flights"][0]["flights"][0]
    f["departure_airport"]["time"] = "2026-10-25 02:10"
    f["arrival_airport"]["time"] = "2026-10-25 02:40"
    f["duration"] = 30
    r["other_flights"][0]["total_duration"] = 30
    with pytest.raises(ApiError):
        normalize(r, SearchQuery(origin="CDG",destination="FRA",date="2026-10-25"),NOW)

def test_identity_ignores_number_spacing():
    assert flight_id("AF 123", "CDG", "FRA", "2026-11-19T09:00:00Z") == flight_id("AF123", "CDG", "FRA", "2026-11-19T09:00:00Z")
