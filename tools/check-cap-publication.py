"""Validate a paired CAP publication before updating main."""
import json
import sys
import time
from pathlib import Path

FILES = ("defesa-civil-br.json", "defesa-civil-sp.json")
SOURCE = "https://idapfile.mdr.gov.br/idap/api/rss/cap"


def stamps(directory):
    national, local = (json.loads((Path(directory) / name).read_text()) for name in FILES)
    for data in (national, local):
        if (data.get("version") != 1 or data.get("source") != SOURCE
                or not isinstance(data.get("alerts"), list)
                or type(data.get("checkedAt")) is not int
                or type(data.get("updatedAt")) is not int
                or not 0 < data["updatedAt"] <= data["checkedAt"] + 60000):
            raise ValueError("Malformed CAP snapshot")
    if (national.get("scope") != "BRASIL" or local.get("municipality") != "3550308"
            or any(national[key] != local[key] for key in ("checkedAt", "updatedAt"))):
        raise ValueError("CAP snapshots must originate from the same collection")
    return national["checkedAt"], national["updatedAt"]


def can_publish(candidate, current, now):
    checked, updated = candidate
    current_checked, current_updated = current
    if not -60000 <= now - checked < 900000:
        raise ValueError("Candidate CAP snapshot is outside the freshness window")
    return checked > current_checked and updated >= current_updated


if __name__ == "__main__":
    candidate, current = sys.argv[1:]
    try:
        newer = can_publish(stamps(candidate), stamps(current), int(time.time() * 1000))
    except (OSError, ValueError) as error:
        print(error, file=sys.stderr)
        raise SystemExit(1)
    raise SystemExit(0 if newer else 3)
