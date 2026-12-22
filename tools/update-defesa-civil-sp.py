"""Publish official Severe/Extreme CAP and INMET records for the national alert queue."""
import gzip
import json
import math
import sys
import tempfile
import time
import unicodedata
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from pathlib import Path
from functools import lru_cache

from shapely import make_valid
from shapely.geometry import Point, Polygon, shape
from shapely.errors import GEOSException
from pyproj import Geod, Transformer
from pyproj.exceptions import ProjError
from shapely.ops import transform

ROOT = Path(__file__).resolve().parents[1]
SOURCE = "https://idapfile.mdr.gov.br/idap/api/rss/cap"
CAP = "{urn:oasis:names:tc:emergency:cap:1.2}"
ATOM = "{http://www.w3.org/2005/Atom}"
BOUNDARIES = ROOT / "android-mobile/app/src/main/assets/data/br-municipalities-sp.geojson"
OUTPUT = ROOT / "data/defesa-civil-sp.json"
NATIONAL_OUTPUT = ROOT / "data/defesa-civil-br.json"
INMET_SOURCE = "https://apiprevmet3.inmet.gov.br/avisos/ativos"
INMET_OUTPUT = ROOT / "data/inmet-avisos-br.json"
WGS84 = Geod(ellps="WGS84")


def epoch(value):
    try:
        parsed = datetime.fromisoformat(value)
        return int(parsed.timestamp() * 1000) if parsed.tzinfo else 0
    except (TypeError, ValueError, OverflowError):
        return 0


def applies(area, city):
    for item in area.findall(CAP + "geocode"):
        if item.findtext(CAP + "value") == "3550308":
            return True
    for item in area.findall(CAP + "polygon"):
        try:
            points = [tuple(map(float, pair.split(","))) for pair in item.text.split()]
            polygon = make_valid(Polygon([(lon, lat) for lat, lon in points]))
            if polygon.intersection(city).area > 0:
                return True
        except (AttributeError, ValueError, GEOSException, ProjError):
            continue
    for item in area.findall(CAP + "circle"):
        try:
            center, radius = item.text.split()
            lat, lon = map(float, center.split(","))
            if float(radius) == 0 and city.covers(Point(lon, lat)):
                return True
            # Intersect using a local azimuthal-equidistant projection, in metres.
            project = Transformer.from_crs("EPSG:4326", f"+proj=aeqd +lat_0={lat} +lon_0={lon} +ellps=WGS84", always_xy=True)
            if float(radius) > 0 and transform(project.transform, city).distance(Point(0, 0)) < float(radius) * 1000:
                return True
        except (AttributeError, ValueError, GEOSException, ProjError):
            continue
    return False


def normalized(text):
    return "".join(c for c in unicodedata.normalize("NFD", text.casefold())
                   if not unicodedata.combining(c))


@lru_cache(maxsize=1)
def area_catalogue():
    states = json.loads((ROOT / "assets/geography/br-states.json").read_text())
    labels = {}
    for feature in states["features"]:
        uf, name = (feature["properties"][key] for key in ("uf", "name"))
        labels.update((normalized(label), uf) for label in (uf, name, f"{name}/{uf}"))
    seats = {}
    codes = {}
    for code, name, uf, lon, lat in json.loads((ROOT / "assets/weather/br-municipalities.json").read_text()):
        seats.setdefault(uf, []).append((name, lon, lat))
        codes[str(code)] = name
    return labels, seats, codes


def seat_matches(area, uf):
    _, seats, _ = area_catalogue()
    matches = set()
    for item in area.findall(CAP + "polygon"):
        try:
            points = [tuple(map(float, pair.split(","))) for pair in (item.text or "").split()]
            if len(points) < 3 or any(not (-90 <= lat <= 90 and -180 <= lon <= 180) for lat, lon in points):
                continue
            polygon = make_valid(Polygon([(lon, lat) for lat, lon in points]))
            if polygon.area <= 0:
                continue
            west, south, east, north = polygon.bounds
            matches.update(name for name, lon, lat in seats.get(uf, ())
                           if west <= lon <= east and south <= lat <= north and polygon.covers(Point(lon, lat)))
        except (ValueError, GEOSException):
            continue
    for item in area.findall(CAP + "circle"):
        try:
            center, radius = (item.text or "").split()
            lat, lon = map(float, center.split(","))
            radius_km = float(radius)
            if not (-90 <= lat <= 90 and -180 <= lon <= 180
                    and math.isfinite(radius_km) and radius_km >= 0):
                continue
            matches.update(name for name, x, y in seats.get(uf, ())
                           if WGS84.inv(lon, lat, x, y)[2] <= radius_km * 1000)
        except ValueError:
            continue
    return matches


def national_area(area, description):
    labels, _, _ = area_catalogue()
    uf = labels.get(normalized(description))
    if not uf:
        return description
    matches = seat_matches(area, uf)
    if not matches:
        return description
    names = ", ".join(f"{name}/{uf}" for name in sorted(matches)[:4])
    extra = f" +{len(matches)-4}" if len(matches) > 4 else ""
    return f"Sedes na área CAP: {names}{extra}"


def area_municipalities(area, description):
    """Complete municipality names for the L side column (the area
    label truncates to 4 seats +N). Official CAP geocodes (IBGE
    codes) first, in CAP order; polygon/circle seats fill in when
    the CAP carries no geocode. Capped at 40, deduplicated."""
    labels, _, codes = area_catalogue()
    names = []
    for item in area.findall(CAP + "geocode"):
        name = codes.get((item.findtext(CAP + "value") or "").strip())
        if name and name not in names:
            names.append(name)
    if not names:
        uf = labels.get(normalized(description))
        if uf:
            names = sorted(seat_matches(area, uf))
    return names[:40]


def parse(stream, city, now, include_national=False):
    alerts, national, superseded, national_superseded = {}, {}, set(), set()
    updated = 0
    events = ET.iterparse(stream, events=("start", "end"))
    _, root = next(events)
    if root.tag != ATOM + "feed":
        raise ValueError("Unexpected IDAP CAP feed format")
    for event, element in events:
        if event != "end":
            continue
        if element.tag == ATOM + "updated" and not updated:
            updated = epoch(element.text)
        if element.tag != ATOM + "entry":
            continue
        alert = element.find(f".//{CAP}alert")
        if alert is not None:
            read = lambda key: alert.findtext(CAP + key, "").strip()
            sent = epoch(read("sent"))
            identifier = read("identifier")
            kind = read("msgType")
            if read("status") == "Actual" and read("scope") == "Public" and identifier and 0 < sent <= now:
                if kind in ("Update", "Cancel"):
                    for reference in read("references").split():
                        parts = reference.split(",")
                        if len(parts) == 3 and parts[0] == read("sender"):
                            superseded.add(parts[1])
                            national_superseded.add((parts[0], parts[1]))
                if kind in ("Alert", "Update"):
                    for info in alert.findall(CAP + "info"):
                        get = lambda key: info.findtext(CAP + key, "").strip()
                        issuer = get("senderName")
                        severity = get("severity")
                        expires = epoch(get("expires"))
                        effective = epoch(get("effective")) or sent
                        if (severity not in {"Severe", "Extreme"} or not effective <= now < expires
                                or not get("language").lower().startswith("pt")):
                            continue
                        message = get("headline") or get("description")
                        if not issuer or not message or len(message) > 500:
                            continue
                        areas = info.findall(CAP + "area")
                        descriptions = [national_area(a, desc) for a in areas
                                        if include_national and (desc := a.findtext(CAP + "areaDesc", "").strip()[:180])]
                        # Complete municipality list + safety instruction
                        # for the L side column; absence stays absence.
                        municipalities = []
                        for a in areas:
                            desc = a.findtext(CAP + "areaDesc", "").strip()[:180]
                            for name in area_municipalities(a, desc):
                                if name not in municipalities and len(municipalities) < 40:
                                    municipalities.append(name)
                        instruction = " ".join(get("instruction").split())[:600]
                        # CAP notices need an explicit named area for national display.
                        if include_national and descriptions:
                            national[(read("sender"), identifier)] = dict(
                                id=identifier, sent=sent, expires=expires, issuer=issuer[:120],
                                severity=severity, message=message,
                                area="; ".join(descriptions[:3])[:350],
                                municipalities=municipalities,
                                safetyInstructions=instruction)
                        # Only SP official issuers and geographic overlap can trigger TV.
                        if (issuer.casefold() in {"defesa civil estadual de são paulo", "defesa civil de são paulo (sp)"}
                                and any(applies(a, city) for a in areas)):
                            alerts[identifier] = dict(id=identifier, sent=sent, expires=expires,
                                issuer=issuer, severity=severity, message=message,
                                municipalities=municipalities,
                                safetyInstructions=instruction)
                        break
        root.remove(element)
    if not updated or updated > now + 60_000:
        raise ValueError("IDAP feed timestamp is missing or invalid")
    local = sorted((a for key, a in alerts.items() if key not in superseded),
                   key=lambda a: a["sent"], reverse=True)[:20]
    if not include_national:
        return updated, local
    nationwide = sorted((a for key, a in national.items() if key not in national_superseded),
                        key=lambda a: (a["sent"], a["id"]), reverse=True)
    return updated, local, nationwide


def inmet_epoch(value):
    """INMET inicio/fim are naive Brasilia wall-clock strings
    ("2026-12-09 10:00:00"); the site parses them at -03:00 and so
    does the collector. Aware ISO values keep their own offset."""
    if not isinstance(value, str) or not value.strip():
        return 0
    text = value.strip().replace(" ", "T", 1)
    try:
        parsed = datetime.fromisoformat(text)
    except ValueError:
        return 0
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone(timedelta(hours=-3)))
    return int(parsed.timestamp() * 1000)


def truncate_words(text, limit):
    text = " ".join(str(text or "").split())
    if len(text) <= limit:
        return text
    cut = text[:limit].rsplit(" ", 1)[0].rstrip(" ,;:")
    return cut or text[:limit]


def inmet_severity(label):
    """Grande Perigo -> Extreme, Perigo -> Severe. Perigo Potencial
    (amarelo) stays out: only severe/extreme enters the queue, for
    any phenomenon (heat wave included) and any UF."""
    text = normalized(str(label or ""))
    if "grande perigo" in text:
        return "Extreme"
    if "potencial" in text:
        return None
    if "perigo" in text:
        return "Severe"
    return None


def _inmet_texts(value):
    if isinstance(value, list):
        return [" ".join(str(item).split()) for item in value if str(item).strip()]
    if isinstance(value, str) and value.strip():
        return [" ".join(value.split())]
    return []


def parse_inmet(payload, now):
    """INMET avisos/ativos (hoje + futuro) in the same snapshot
    schema as defesa-civil-br.json, within the TV parser limits
    (id<=80, area<=350, message<=500). Future notices are kept:
    the TV parser skips sent>now rows and picks them up when the
    validity starts, without waiting for the next collection."""
    rows = {}
    for bucket in ("hoje", "futuro"):
        entries = payload.get(bucket) if isinstance(payload, dict) else None
        if not isinstance(entries, list):
            continue
        for entry in entries:
            if not isinstance(entry, dict) or entry.get("encerrado"):
                continue
            severity = inmet_severity(entry.get("severidade"))
            identifier = str(entry.get("id_aviso") or entry.get("id") or "").strip()
            description = " ".join(str(entry.get("descricao") or "").split())
            sent = inmet_epoch(entry.get("inicio"))
            expires = inmet_epoch(entry.get("fim"))
            # Teto do Helber (2026-12-22 20:54): validade total maior
            # que 6h não entra (muito alerta de 12h/24h). Calor só
            # entra quando a janela do aviso couber no teto.
            if (not severity or not identifier or not description
                    or not 0 < sent or expires <= now or expires <= sent
                    or expires - sent > 6 * 60 * 60 * 1000):
                continue
            risks = _inmet_texts(entry.get("riscos"))
            instructions = (_inmet_texts(entry.get("instrucoes"))
                            or _inmet_texts(entry.get("instruções"))
                            or _inmet_texts(entry.get("instrucao")))
            message = truncate_words(
                ". ".join(part.rstrip(".") for part in
                          [description, *risks, *instructions] if part) + ".", 500)
            municipalities = []
            for raw in str(entry.get("municipios") or "").replace(";", ",").split(","):
                name = raw.strip()
                for suffix in (" - ", " ("):
                    if suffix in name:
                        name = name.split(suffix)[0].strip()
                if 2 <= len(name) <= 80 and name not in municipalities:
                    municipalities.append(name)
                if len(municipalities) >= 40:
                    break
            area = truncate_words(entry.get("estados"), 350)
            if not area:
                area = truncate_words(", ".join(municipalities[:4]), 350) or "Brasil"
            alert_id = f"inmet-{identifier}"[:80]
            if alert_id in rows:
                continue  # hoje antes de futuro: primeira ocorrência manda
            rows[alert_id] = dict(
                id=alert_id, sent=sent, expires=expires, issuer="INMET",
                severity=severity, message=message, area=area,
                municipalities=municipalities,
                safetyInstructions=truncate_words(" ".join(instructions), 600))
    return sorted(rows.values(), key=lambda a: (a["sent"], a["id"]), reverse=True)


def collect_inmet(now):
    """Best-effort INMET snapshot. Any failure returns None so the
    CAP snapshot still publishes and the previous INMET file is
    kept untouched (stale INMET is rejected by the TV on its own;
    it never takes the CAP catalogue down with it)."""
    try:
        request = urllib.request.Request(
            INMET_SOURCE,
            headers={"User-Agent": "ArgosOrbis/1.0 (+https://argosorbis.com.br)",
                     "Accept": "application/json"})
        with urllib.request.urlopen(request, timeout=12) as response:
            if response.geturl() != INMET_SOURCE:
                raise ValueError("Unexpected INMET redirect")
            body = response.read(30_000_001)
        if len(body) > 30_000_000:
            raise ValueError("INMET response exceeds budget")
        alerts = parse_inmet(json.loads(body.decode("utf-8")), now)
    except Exception as error:  # noqa: BLE001 - INMET must not break CAP
        print(f"INMET: coleta falhou ({error}); mantendo snapshot anterior", flush=True)
        return None
    limit = 1500
    print(f"INMET: {len(alerts)} avisos Severe/Extreme (qualquer fenômeno/UF)", flush=True)
    return dict(version=1, checkedAt=now, updatedAt=now, source=INMET_SOURCE,
                scope="BRASIL", total=len(alerts),
                truncated=len(alerts) > limit, alerts=alerts[:limit])


def main():
    features = json.loads(BOUNDARIES.read_text())["features"]
    city = make_valid(shape(next(f["geometry"] for f in features if f["properties"]["cd_geocmu"] == "3550308")))
    now = int(time.time() * 1000)
    started = time.monotonic()
    if len(sys.argv) == 2:
        with open(sys.argv[1], "rb") as stream:
            updated, alerts, nationwide = parse(stream, city, now, include_national=True)
    else:
        request = urllib.request.Request(SOURCE, headers={"User-Agent": "ArgosOrbis/1.0 (+https://argosorbis.com.br)", "Accept-Encoding": "gzip"})
        print('IDAP: starting official feed download', flush=True)
        with urllib.request.urlopen(request, timeout=25) as response, tempfile.TemporaryFile() as stream:
            if response.geturl() != SOURCE:
                raise ValueError("Unexpected IDAP redirect")
            # Observe cache capabilities without changing freshness or alert semantics.
            for header in ("ETag", "Last-Modified", "Cache-Control", "Content-Encoding", "Content-Length"):
                value = response.headers.get(header)
                print(f"IDAP HTTP {header}: {value!r}", flush=True)
            body = gzip.GzipFile(fileobj=response) if response.headers.get("Content-Encoding") == "gzip" else response
            while chunk := body.read(65536):
                stream.write(chunk)
                if stream.tell() > 85_000_000 or time.monotonic() - started > 145:
                    raise ValueError("IDAP response exceeds budget")
            print(f'IDAP: downloaded {stream.tell()} bytes in {time.monotonic() - started:.1f}s; parsing', flush=True)
            stream.seek(0)
            now = int(time.time() * 1000)
            updated, alerts, nationwide = parse(stream, city, now, include_national=True)
    print(f'IDAP: collection and parsing completed in {time.monotonic() - started:.1f}s', flush=True)
    payload = dict(version=1, checkedAt=now, updatedAt=updated, source=SOURCE, municipality="3550308", alerts=alerts)
    # Keep a finite transport size. Report total and truncation rather than claiming completeness.
    limit = 1500
    national_payload = dict(version=1, checkedAt=now, updatedAt=updated, source=SOURCE,
                            scope="BRASIL", total=len(nationwide),
                            truncated=len(nationwide)>limit, alerts=nationwide[:limit])
    outputs = [(OUTPUT, payload), (NATIONAL_OUTPUT, national_payload)]
    inmet_payload = collect_inmet(now) if len(sys.argv) != 2 else None
    if inmet_payload is not None:
        outputs.append((INMET_OUTPUT, inmet_payload))
    for path, data in outputs:
        temporary = path.with_suffix(".tmp")
        temporary.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n")
        temporary.replace(path)
    print(f"IDAP: {len(alerts)} avisos na capital; {len(nationwide)} avisos CAP nacionais Severe/Extreme")


if __name__ == "__main__":
    main()
