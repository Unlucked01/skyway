from datetime import date
from typing import Literal
from pydantic import BaseModel, Field, ConfigDict


class ApiError(Exception):
    def __init__(self, code: str, status: int = 502, retry: int | None = None):
        super().__init__(code)
        self.code, self.status, self.retry = code, status, retry


class SearchQuery(BaseModel):
    origin: str = Field(pattern=r"^[A-Z]{3}$")
    destination: str = Field(pattern=r"^[A-Z]{3}$")
    date: date

    @property
    def key(self) -> str:
        return f"{self.origin}|{self.destination}|{self.date}|1|ECONOMY|RUB|NONSTOP"


class Airport(BaseModel):
    iata: str
    city: str
    timezone: str


class Flight(BaseModel):
    model_config = ConfigDict(extra="forbid")
    flightId: str
    flightNumber: str
    airline: str
    origin: Airport
    destination: Airport
    departureUtc: str
    arrivalUtc: str
    durationMinutes: int
    priceMinor: int = Field(ge=0, le=999999999999)
    currency: Literal["RUB"] = "RUB"
    baggage: str | None = None
    fetchedAt: str
    providerObservedAt: str | None = None
    source: str = "SerpApi / Google Flights"


class SearchResponse(BaseModel):
    searchKey: str
    requestId: str
    fetchedAt: str
    providerObservedAt: str | None = None
    source: str = "SerpApi / Google Flights"
    flights: list[Flight]
    rejectedCount: int = 0
