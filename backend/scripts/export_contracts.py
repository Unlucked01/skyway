"""Export the documented wire schemas and explicitly synthetic examples."""
import json
from pathlib import Path
from skyway.models import SearchResponse, Flight

root=Path(__file__).resolve().parents[2]
contract=root/'contracts'
contract.mkdir(exist_ok=True)
(contract/'search.schema.json').write_text(json.dumps(SearchResponse.model_json_schema(),indent=2))
schema=Flight.model_json_schema()
props={k:v for k,v in schema['properties'].items() if k not in ('source','durationMinutes')}
props.update(type={'const':'skyway-saved-flight'},version={'const':1},tripId={'type':'string','format':'uuid'},createdAt={'type':'string','format':'date-time'})
props['flightId']={'type':'string','pattern':'^[0-9a-f]{64}$'}
props['flightNumber']={'type':'string','pattern':'^[A-Z0-9]{2,16}$'}
props['airline']={'type':'string','minLength':1,'maxLength':96,'description':'Additional semantic maximum: 96 UTF-8 bytes; no controls.'}
result={'$schema':'https://json-schema.org/draft/2020-12/schema','type':'object','additionalProperties':False,
        'description':'Compact UTF-8 payload <=2048 bytes. Byte lengths, canonical ID and timezone/timestamp consistency also enforced by TripCodec.',
        'properties':props,'required':list(props),'$defs':schema['$defs']}
(contract/'trip.schema.json').write_text(json.dumps(result,indent=2))
search=json.loads((contract/'fixtures/search-valid.json').read_text())
trip={k:v for k,v in search['flights'][0].items() if k not in ('source','durationMinutes')}
trip.update(type='skyway-saved-flight',version=1,tripId='12345678-1234-1234-1234-123456789abc',createdAt='2026-11-05T00:00:00Z')
(contract/'fixtures/trip-valid.json').write_text(json.dumps(trip,ensure_ascii=False,separators=(',',':')))
