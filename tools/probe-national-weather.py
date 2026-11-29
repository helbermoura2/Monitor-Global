"""Validate deployed national monitor contract without requiring weather phenomena."""
import json
import urllib.request

url = "https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor"
with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "ArgosOrbis-Deployment-Probe"}), timeout=90) as response:
    data = json.loads(response.read(200001))
assert data["policy"] == "national-meteo-v1"
assert data["tracking"] == "catalogue-only"
assert data["officialAlert"] is False
assert data["forecast"]["total"] >= 27
assert 0 <= data["forecast"]["valid"] <= data["forecast"]["total"]
assert data["forecast"]["status"] in ("sampled", "partial", "unavailable")
assert data["radar"]["status"] in ("queried", "partial", "unavailable")
print("National weather monitor:", data["forecast"]["status"], data["radar"]["status"])
