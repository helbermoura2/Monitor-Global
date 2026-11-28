"""Independent arithmetic check of actual forecast payloads, not forecast skill.
Python standard-library quantiles, fsum, scalar cosine law and numerical
inversion of the stated Magnus approximation. No additional network requests.
"""
import json
import math
import statistics
from pathlib import Path

ROOT = Path("/tmp/argos-mobile-models")
MODELS = ("gfs_seamless", "ecmwf_ifs025", "icon_global")
LEVELS = (1000, 925, 850, 700, 500, 300, 250)
SURFACE = {
    "temperature_2m": ("°C", -90, 65), "precipitation": ("mm", 0, 500),
    "wind_speed_10m": ("km/h", 0, 350), "wind_gusts_10m": ("km/h", 0, 400),
    "surface_pressure": ("hPa", 500, 1100), "cape": ("J/kg", 0, 15000),
}
counts = {"surfaceValues": 0, "ensembleHours": 0, "ensembleWindows": 0,
          "profiles": 0, "dewPoints": 0, "shearLayers": 0, "incompleteStatistics": 0}
errors = {"quantiles": 0., "dewPoint": 0., "shear": 0.}

def read(name):
    return json.loads((ROOT / (name + ".json")).read_text())

def bounded(x, lo, hi):
    return x if type(x) in (int, float) and math.isfinite(x) and lo <= x <= hi else None

def value(row, key, i, spec):
    unit, lo, hi = spec
    vals = row["hourly"].get(key)
    if row["hourly_units"].get(key) != unit or not isinstance(vals, list) or len(vals) != len(row["hourly"]["time"]):
        return None
    return bounded(vals[i], lo, hi)

def indices(row, now):
    return [i for i, t in enumerate(row["hourly"]["time"]) if t * 1000 - 3600000 >= now][:24]

def equal(a, b, label, bucket=None, tolerance=1e-8):
    if a is None or b is None:
        assert a is b, (label, a, b)
    elif type(a) in (int, float) and type(b) in (int, float):
        d = abs(a-b)
        if bucket:
            errors[bucket] = max(errors[bucket], d)
        assert math.isclose(a, b, rel_tol=0., abs_tol=tolerance), (label, a, b)
    else:
        assert a == b, (label, a, b)

def members(row, variable, i):
    return [value(row, key, i, SURFACE[variable]) for key in
            [variable] + [f"{variable}_member{j:02}" for j in range(1,31)]]

def check_summary(actual, vals, threshold):
    available = [v for v in vals if v is not None]
    equal(actual["available"], len(available), "member count")
    equal(actual["expected"], 31, "expected members")
    if len(available) != 31:
        counts["incompleteStatistics"] += 1
        for key in ("p10","p50","p90","min","max","exceedance"):
            equal(actual[key], None, key)
        return
    deciles = statistics.quantiles(available, n=10, method="inclusive")
    for key, expected in (("p10",deciles[0]),("p50",statistics.median(available)),
                          ("p90",deciles[-1]),("min",min(available)),("max",max(available))):
        equal(actual[key], expected, key, "quantiles")
    if threshold is None:
        equal(actual["exceedance"], None, "no threshold")
    else:
        n = sum(v >= threshold for v in available)
        equal(actual["exceedance"]["count"], n, "threshold count")
        equal(actual["exceedance"]["fraction"], n/31, "threshold fraction")

def dew(t, rh):
    if t is None or rh is None or t < -40 or t > 60 or rh <= 0:
        return None
    def vapour(c):
        return math.exp(17.625*c/(243.04+c))
    target = vapour(t) * rh / 100
    if target < vapour(-100):
        return None
    lo, hi = -100., float(t)
    for _ in range(65):
        mid = (lo+hi)/2
        if vapour(mid) < target:
            lo = mid
        else:
            hi = mid
    return (lo+hi)/2

raw = {name:read(name) for name in (*MODELS,"profiles","ensemble")}
now = raw[MODELS[0]]["now"]
output = read("normalized")
assert len(output) == 5
for k, actual in enumerate(output):
    # Exact temporal alignment and six deterministic fields, all hours.
    for model in MODELS:
        row = raw[model]["rows"][k]
        ids = indices(row, now)
        by_time = {r["time"]:r for r in actual["surface"]}
        for i in ids:
            t = row["hourly"]["time"][i]*1000
            r = by_time[t]
            equal(r["from"], t-3600000, "hour start")
            for field,spec in SURFACE.items():
                equal(r["models"][model][field],value(row,field,i,spec),field)
                counts["surfaceValues"] += 1
    row = raw["ensemble"]["rows"][k]
    ids = indices(row, now)
    result = actual["ensemble"]
    assert result["calibrated"] is False and result["runAt"] is None
    equal(len(result["rows"]),len(ids),"ensemble time count")
    per_hour = []
    for i,r in zip(ids,result["rows"]):
        equal(r["time"],row["hourly"]["time"][i]*1000,"ensemble time")
        check_summary(r["temperature"], members(row,"temperature_2m",i),None)
        rain = members(row,"precipitation",i)
        check_summary(r["rain"],rain,1)
        per_hour.append(rain)
        counts["ensembleHours"] += 1
    totals = [math.fsum(v) if all(x is not None for x in v) else None for v in zip(*per_hour)]
    a = result["accumulation"]
    equal(a["hours"],len(ids),"accumulation duration")
    equal(a["from"],row["hourly"]["time"][ids[0]]*1000-3600000,"accumulation start")
    equal(a["to"],row["hourly"]["time"][ids[-1]]*1000,"accumulation end")
    check_summary(a["summary"],totals,10)
    counts["ensembleWindows"] += 1
    row = raw["profiles"]["rows"][k]
    ids = indices(row,now)
    p = actual["profile"]
    assert p["forecastNotSounding"] is True and p["runAt"] is None
    equal(len(p["rows"]),len(ids),"profile count")
    for i,r in zip(ids,p["rows"]):
        equal(r["time"],row["hourly"]["time"][i]*1000,"profile time")
        sp = value(row,"surface_pressure",i,SURFACE["surface_pressure"])
        equal(r["surfacePressure"],sp,"surface pressure")
        for key,source,spec in (("cape","cape",SURFACE["cape"]),("cin","convective_inhibition",("J/kg",-2000,2000)),("liftedIndex","lifted_index",("",-50,50))):
            equal(r[key],value(row,source,i,spec),key)
        expected = []
        for level in LEVELS:
            if sp is None or level > sp:
                continue
            t = value(row,f"temperature_{level}hPa",i,("°C",-100,65))
            h = value(row,f"geopotential_height_{level}hPa",i,("m",-500,22000))
            if t is None or h is None or (expected and h <= expected[-1][1]):
                continue
            rh = value(row,f"relative_humidity_{level}hPa",i,("%",0,100))
            s = value(row,f"wind_speed_{level}hPa",i,("km/h",0,400))
            d = value(row,f"wind_direction_{level}hPa",i,("°",0,360))
            expected.append((level,h,t,rh,s,d))
        equal([l["pressureHpa"] for l in r["levels"]],[l[0] for l in expected],"levels")
        for actual_level,(level,h,t,rh,s,d) in zip(r["levels"],expected):
            for key,v in (("heightM",h),("temperatureC",t),("relativeHumidity",rh),("windKmh",s),("directionDeg",d)):
                equal(actual_level[key],v,key)
            equal(actual_level["dewPointApproxC"],dew(t,rh),"Magnus inversion","dewPoint",1e-7)
            counts["dewPoints"] += 1
        levels = {l[0]:l for l in expected}
        low,high = levels.get(850),levels.get(500)
        sh = r["shear850500"]
        if not low or not high or None in (low[4],low[5],high[4],high[5]):
            equal(sh,None,"missing shear")
        else:
            # Scalar cosine law is independent of JS component subtraction.
            a,b = low[4]/3.6,high[4]/3.6
            speed = math.sqrt(max(0,a*a+b*b-2*a*b*math.cos(math.radians(high[5]-low[5]))))
            equal(sh["speedMs"],speed,"shear","shear",1e-6)
            equal(sh["depthM"],high[1]-low[1],"layer depth")
            counts["shearLayers"] += 1
        counts["profiles"] += 1
assert counts["surfaceValues"] >= 1000 and counts["ensembleHours"] >= 50 and counts["profiles"] >= 50 and counts["shearLayers"] >= 20, counts
print(json.dumps({"reference":"Python statistics + math (independent arithmetic)",**counts,"maxAbsoluteDifferences":errors,"forecastSkillVerified":False}))
