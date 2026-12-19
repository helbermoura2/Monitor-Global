#!/usr/bin/env python3
"""Build the South America lightning layer from NOAA GOES-19 GLM Level 2 flashes."""
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
from xml.etree import ElementTree
import collections
import json
import re

from netCDF4 import Dataset
import numpy as np

ORIGIN = "https://noaa-goes19.s3.amazonaws.com"
WINDOW = timedelta(hours=1)
RECENT = timedelta(minutes=15)
CADENCE = 20
BOUNDS = (-90, -60, -30, 18)
NS = {"s3": "http://s3.amazonaws.com/doc/2006-03-01/"}
NAME = re.compile(r"GLM-L2-LCFA/\d{4}/\d{3}/\d{2}/OR_GLM-L2-LCFA_G19_s(\d{13})\d_e\d{14}_c\d{14}\.nc")


def fetch(url, limit):
    with urlopen(url, timeout=10) as response:
        data = response.read(limit + 1)
    if len(data) > limit:
        raise ValueError("NOAA response exceeds size limit")
    return data


def objects(start, end):
    cursor = start.replace(minute=0, second=0, microsecond=0)
    while cursor < end:
        prefix = cursor.strftime("GLM-L2-LCFA/%Y/%j/%H/")
        result = ElementTree.fromstring(fetch(ORIGIN + "/?" + urlencode(
            {"list-type": 2, "prefix": prefix}), 250_000))
        for node in result.findall("s3:Contents/s3:Key", NS):
            key = node.text or ""
            match = NAME.fullmatch(key)
            if not match:
                continue
            observed = datetime.strptime(match.group(1), "%Y%j%H%M%S").replace(tzinfo=timezone.utc)
            if start <= observed < end:
                yield observed, key
        cursor += timedelta(hours=1)


def parse(data):
    # Read in the caller thread: the underlying netCDF C library is not thread-safe.
    with Dataset("glm.nc", memory=data) as product:
        lat = product["flash_lat"][:].filled(np.nan)
        lon = product["flash_lon"][:].filled(np.nan)
        quality = product["flash_quality_flag"][:].filled(1)
    west, south, east, north = BOUNDS
    valid = (quality == 0) & (lon >= west) & (lon < east) & (lat >= south) & (lat < north)
    # Quarter-degree cell centers. Each accepted flash is counted once.
    return collections.Counter(zip(np.floor(lon[valid] * 4).astype(int), np.floor(lat[valid] * 4).astype(int)))


def generate(now):
    seconds = (int(now.timestamp()) - 180) // CADENCE * CADENCE
    end = datetime.fromtimestamp(seconds, timezone.utc)
    start = end - WINDOW
    candidates = dict(objects(start, end))
    minimum = int(WINDOW.total_seconds() / CADENCE * .85)
    if len(candidates) < minimum:
        raise ValueError(f"NOAA catalogue incomplete: {len(candidates)} files")

    def download(entry):
        time, key = entry
        try:
            return time, fetch(ORIGIN + "/" + key, 3_000_000)
        except (OSError, ValueError):
            return time, None

    cells, recent = collections.Counter(), collections.Counter()
    # Evolucao real 3x5 min: os mesmos arquivos ja baixados/parseados
    # da janela de 15 min, agrupados por tempo. Nenhum download ou
    # parse extra; so o JSON ganha as tres janelas (aditivo).
    slices = [collections.Counter() for _ in range(3)]
    slice_complete = [[] for _ in range(3)]
    complete, recent_complete = [], []
    with ThreadPoolExecutor(max_workers=8) as pool:
        for time, data in pool.map(download, sorted(candidates.items())):
            if data is not None:
                try:
                    counts = parse(data)
                    cells.update(counts)
                    if time >= end - RECENT:
                        recent.update(counts)
                        recent_complete.append(time)
                        index = int((time - (end - RECENT)).total_seconds()) // 300
                        if 0 <= index < 3:
                            slices[index].update(counts)
                            slice_complete[index].append(time)
                except (KeyError, OSError, ValueError):
                    continue
                complete.append(time)
    expected = int(WINDOW.total_seconds() / CADENCE)
    if len(complete) < minimum or end - complete[-1] > timedelta(minutes=2):
        raise ValueError(f"NOAA observations incomplete: {len(complete)}/{expected}")
    if len(recent_complete) < 38:
        raise ValueError("Recent NOAA observations incomplete")
    def window(sample, timestamps, expected):
        return {
            "start": int(timestamps[0].timestamp() * 1000),
            "end": int((timestamps[-1] + timedelta(seconds=CADENCE)).timestamp() * 1000),
            "files": len(timestamps), "expected": expected,
            "cells": [[x / 4 + .125, y / 4 + .125, count] for (x, y), count in sorted(sample.items())],
        }
    payload = {
        "version": 1, "source": "NOAA GOES-19 GLM", "resolution": .25,
        **window(recent, recent_complete, 45),
        "hour": window(cells, complete, expected),
    }
    windows = slice_windows(slices, slice_complete, window)
    if windows is not None:
        payload["windows5"] = windows
    return payload


def slice_windows(slices, slice_complete, window):
    """3 janelas de 5 min ou None (cobertura honesta).

    Cada fatia precisa de >=13 dos 15 arquivos de 20 s (>=85%,
    mesmo criterio da janela de 15 min); fatia fraca omite
    windows5 inteiro e o cliente cai para a janela unica rotulada,
    sem fingir evolucao.
    """
    if len(slices) != 3 or any(len(times) < 13 for times in slice_complete):
        return None
    return [window(sample, times, 15)
            for sample, times in zip(slices, slice_complete)]



if __name__ == "__main__":
    payload = generate(datetime.now(timezone.utc))
    target = Path("data/goes-19-lightning.json")
    target.write_text(json.dumps(payload, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"Published {len(payload['cells'])} cells from {payload['files']}/{payload['expected']} files")
