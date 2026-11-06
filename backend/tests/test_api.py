import httpx
from fastapi.testclient import TestClient
from skyway.app import create_app
from skyway.settings import Settings

def test_missing_key_and_invalid_query_do_not_call_provider(tmp_path):
    with TestClient(create_app(Settings(api_key="",quota_path=str(tmp_path/'q')))) as c:
        assert c.get('/api/flights',params=dict(origin='CDG',destination='CDG',date='2030-01-01')).status_code==400
        r=c.get('/api/flights',params=dict(origin='CDG',destination='FRA',date='2030-01-01'))
        assert r.status_code==503
        assert r.json()['error']['code']=='UPSTREAM_AUTH'

def test_force_and_provider_errors(tmp_path):
    seen=[]
    def handle(request):
        seen.append(request.url.params['no_cache'])
        return httpx.Response(200,json={'other_flights':[]})
    with TestClient(create_app(Settings(api_key='secret',quota_path=str(tmp_path/'q')),httpx.MockTransport(handle))) as c:
        r=c.get('/api/flights',params=dict(origin='CDG',destination='FRA',date='2030-01-01',force='true'))
        assert r.status_code==200
        assert r.json()['flights']==[]
        assert 'secret' not in r.text
    assert seen==['true']

def test_rate_limit_preserved(tmp_path):
    def handle(request): return httpx.Response(429,headers={'retry-after':'31'})
    with TestClient(create_app(Settings(api_key='secret',quota_path=str(tmp_path/'q')),httpx.MockTransport(handle))) as c:
        r=c.get('/api/flights',params=dict(origin='CDG',destination='FRA',date='2030-01-01'))
        assert r.status_code==429
        assert r.json()['error']['retryAfterSeconds']==31

def test_timeout_and_auth_do_not_expose_secret(tmp_path):
    for kind in ('timeout','auth','invalid'):
        def handle(request):
            if kind=='timeout': raise httpx.ReadTimeout('secret in url',request=request)
            return httpx.Response(401 if kind=='auth' else 200,text='broken json')
        with TestClient(create_app(Settings(api_key='secret',quota_path=str(tmp_path/kind)),httpx.MockTransport(handle))) as c:
            r=c.get('/api/flights',params=dict(origin='CDG',destination='FRA',date='2030-01-01'))
            assert r.status_code in (502,503)
            assert 'secret' not in r.text
