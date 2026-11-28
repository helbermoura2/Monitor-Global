"""Diagnostic validation of actual GIBS PNG content, independent of PNG byte size."""
import io
import json
import math
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageChops

SIZE = 1200
def merc(lat):
    return math.log(math.tan(math.pi / 4 + lat * math.pi / 360))
def point(lon, lat):
    return ((lon + 75) / 47 * SIZE,
            (merc(6) - merc(lat)) / (merc(6) - merc(-35)) * SIZE)

def mask_from_border(border):
    if border.get("type") != "MultiPolygon":
        raise ValueError("Invalid Brazil border")
    mask = Image.new("1", (SIZE, SIZE))
    for polygon in border["coordinates"]:
        for ring in polygon:
            if len(ring) < 4:
                raise ValueError("Invalid boundary ring")
            part = Image.new("1", (SIZE, SIZE))
            ImageDraw.Draw(part).polygon([point(lon, lat) for lon, lat in ring], fill=1)
            mask = ImageChops.logical_xor(mask, part)
    return mask

def inspect_png(raw, mask):
    with Image.open(io.BytesIO(raw)) as image:
        if image.format != "PNG" or image.size != (SIZE, SIZE):
            raise ValueError("Invalid GIBS PNG")
        pixels = image.convert("RGBA")
    # Match the sampling stride used in the app; rasterization may differ
    # slightly at the polygon boundary between Pillow and canvas.
    mask_bytes = mask.convert("L").tobytes()
    rgba = pixels.tobytes()
    expected = visible = 0
    rgb_min = [255, 255, 255]
    rgb_max = [0, 0, 0]
    for i in range(0, SIZE * SIZE, 100):
        if not mask_bytes[i]:
            continue
        expected += 1
        j = i * 4
        if not rgba[j + 3]:
            continue
        visible += 1
        for c in range(3):
            rgb_min[c] = min(rgb_min[c], rgba[j+c])
            rgb_max[c] = max(rgb_max[c], rgba[j+c])
    coverage = visible / expected if expected else 0
    # Independent content check: never accept a blank or constant placeholder.
    if expected < 10 or coverage < .98 or rgb_min == rgb_max:
        raise ValueError(f"IR frame empty/constant or insufficient Brazil coverage: {visible}/{expected} ({coverage:.3f})")
    return {"coverage": coverage, "visibleSamples": visible, "expectedSamples": expected}

def self_test(mask):
    def png(image):
        b = io.BytesIO()
        image.save(b, format="PNG")
        return b.getvalue()
    for color in ((0,0,0,0),(30,30,30,255)):
        try:
            inspect_png(png(Image.new("RGBA",(SIZE,SIZE),color)),mask)
        except ValueError:
            pass
        else:
            raise AssertionError("Blank/constant image wrongly accepted")
    sample = Image.new("RGBA",(SIZE,SIZE),(20,20,20,255))
    ImageDraw.Draw(sample).rectangle((0,0,599,1199),fill=(210,210,210,255))
    assert inspect_png(png(sample),mask)["coverage"] == 1
    print("IR content validation self-test passed (synthetic fixtures only)")

if __name__ == "__main__":
    mask = mask_from_border(json.loads(Path("data/brazil-satellite-border.json").read_text()))
    if "--self-test" in sys.argv:
        self_test(mask)
    else:
        raw = sys.stdin.buffer.read(3000001)
        if len(raw)>3000000:
            raise ValueError("Image too large")
        print(json.dumps(inspect_png(raw,mask)))
