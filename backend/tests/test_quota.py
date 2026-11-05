from concurrent.futures import ThreadPoolExecutor
import pytest
from skyway.quota import QuotaStore
from skyway.models import ApiError

def test_persistent_limits_and_atomic_last_slot(tmp_path):
    path = tmp_path / "quota.sqlite"
    store = QuotaStore(path, hourly=2, monthly=3)
    store.reserve("a", False, 1793836800)
    def reserve(i):
        try:
            QuotaStore(path,2,3).reserve(str(i),False,1793836801)
            return True
        except ApiError: return False
    with ThreadPoolExecutor(max_workers=4) as pool:
        assert sum(pool.map(reserve,range(4))) == 1
    QuotaStore(path,2,3).reserve("next",False,1793840401)
    with pytest.raises(ApiError): store.reserve("over",False,1793844002)

def test_force_cooldown(tmp_path):
    s=QuotaStore(tmp_path/'q.sqlite')
    s.reserve('a',True,1000)
    with pytest.raises(ApiError): s.reserve('a',True,1014)
    s.reserve('a',True,1015)
