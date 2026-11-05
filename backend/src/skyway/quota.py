import sqlite3
import threading
from datetime import datetime, timezone
from pathlib import Path
from .models import ApiError

class QuotaStore:
    def __init__(self, path: str | Path, hourly: int=50, monthly: int=250):
        self.path, self.hourly, self.monthly = str(path),hourly,monthly
        with sqlite3.connect(self.path,timeout=10) as c:
            c.execute("CREATE TABLE IF NOT EXISTS attempts (ts REAL NOT NULL, key TEXT NOT NULL, forced INTEGER NOT NULL)")

    def reserve(self, key: str, force: bool, now: float):
        month=datetime.fromtimestamp(now,timezone.utc).replace(day=1,hour=0,minute=0,second=0,microsecond=0).timestamp()
        with sqlite3.connect(self.path,timeout=10) as c:
            c.execute("BEGIN IMMEDIATE")
            if c.execute("SELECT count(*) FROM attempts WHERE ts>?",(now-3600,)).fetchone()[0]>=self.hourly:
                raise ApiError("RATE_LIMITED",429,3600)
            if c.execute("SELECT count(*) FROM attempts WHERE ts>=?",(month,)).fetchone()[0]>=self.monthly:
                raise ApiError("RATE_LIMITED",429,86400)
            last=c.execute("SELECT max(ts) FROM attempts WHERE key=? AND forced=1",(key,)).fetchone()[0]
            if force and last is not None and now-last<15: raise ApiError("RATE_LIMITED",429,15)
            c.execute("INSERT INTO attempts VALUES (?,?,?)",(now,key,int(force)))
            c.execute("DELETE FROM attempts WHERE ts<?",(min(month,now-3600),))
