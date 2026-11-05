import os
from dataclasses import dataclass, field

@dataclass
class Settings:
    api_key: str = field(default_factory=lambda: os.getenv("SERPAPI_API_KEY", ""))
    quota_path: str = field(default_factory=lambda: os.getenv("SKYWAY_QUOTA_PATH", "skyway-quota.sqlite"))
    hourly: int = field(default_factory=lambda: min(50,max(1,int(os.getenv("SKYWAY_HOURLY_LIMIT","50")))))
    monthly: int = field(default_factory=lambda: min(250,max(1,int(os.getenv("SKYWAY_MONTHLY_LIMIT","250")))))
