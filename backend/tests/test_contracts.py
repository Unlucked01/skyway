import json
from pathlib import Path
import jsonschema
from skyway.models import SearchResponse

ROOT=Path(__file__).resolve().parents[2]
def test_shared_fixture_matches_wire_schema():
    fixture=json.loads((ROOT/'contracts/fixtures/search-valid.json').read_text())
    schema=json.loads((ROOT/'contracts/search.schema.json').read_text())
    jsonschema.validate(fixture,schema)
    assert SearchResponse.model_validate(fixture).flights[0].currency=='RUB'

def test_trip_fixture_matches_wire_schema():
    fixture=json.loads((ROOT/'contracts/fixtures/trip-valid.json').read_text())
    schema=json.loads((ROOT/'contracts/trip.schema.json').read_text())
    jsonschema.validate(fixture,schema)
    assert len(json.dumps(fixture,ensure_ascii=False,separators=(',',':')).encode())<=2048
