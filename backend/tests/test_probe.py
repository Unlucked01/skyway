import pytest
from skyway.probe import probe, sanitized


def test_no_key_fails_before_network():
    with pytest.raises(ValueError, match="SERPAPI_API_KEY"):
        probe("CDG", "FRA", "2030-01-01", "")


def test_saved_sample_contains_only_flight_data():
    result = sanitized({"search_metadata": {"url": "secret"}, "search_parameters": {"api_key": "secret"}, "other_flights": []})
    assert result == {"best_flights": [], "other_flights": []}
    assert "secret" not in str(result)
