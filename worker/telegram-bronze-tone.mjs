/* Realistic premium map inside the approved bronze Tual card.
   The card artwork (frame, header, plaque area, footer) stays untouched;
   only the map rectangle is replaced with Esri World Imagery relief
   (hillshade light/shadow), reference labels and MMI isolines. */

function coverSample(img, x, y, width, height) {
 const scale = Math.max(width / img.width, height / img.height);
 const sw = width / scale, sh = height / scale;
 const sx = (img.width - sw) / 2 + x / scale;
 const sy = (img.height - sh) / 2 + y / scale;
 const ix = Math.max(0, Math.min(img.width - 1, Math.round(sx)));
 const iy = Math.max(0, Math.min(img.height - 1, Math.round(sy)));
 return (iy * img.width + ix) * 4;
}

function insideRounded(x, y, width, height, radius) {
 const cx = Math.max(radius, Math.min(width - radius, x + .5));
 const cy = Math.max(radius, Math.min(height - radius, y + .5));
 return Math.hypot(x + .5 - cx, y + .5 - cy) <= radius;
}

/**
 * Composite imagery (+ optional hillshade and labels) into rect of card.
 * Returns a same-size RGBA buffer of the map alone (for isoline painting
 * before compositing), or null when there is no imagery.
 */
export function bronzeMapPixels(map, hillshade, labels, width, height) {
 if (!map) return null;
 const out = new Uint8Array(width * height * 4);
 for (let y = 0; y < height; y++) {
  for (let x = 0; x < width; x++) {
   const dest = (y * width + x) * 4;
   const src = coverSample(map, x, y, width, height);
   let r = map.rgba[src], g = map.rgba[src + 1], b = map.rgba[src + 2];
   if (hillshade) {
    const hs = coverSample(hillshade, x, y, width, height);
    const lum = (hillshade.rgba[hs] * 3 + hillshade.rgba[hs + 1] * 5 + hillshade.rgba[hs + 2] * 2) / 10;
    const factor = .72 + .56 * (lum / 255);
    r *= factor; g *= factor; b *= factor;
   }
   // Gentle premium vignette so the map sits inside the bronze frame.
   const dx = (x / width - .5) * 2, dy = (y / height - .5) * 2;
   const vignette = 1 - .18 * Math.max(0, Math.hypot(dx, dy) - .55);
   out[dest] = Math.max(0, Math.min(255, r * vignette));
   out[dest + 1] = Math.max(0, Math.min(255, g * vignette));
   out[dest + 2] = Math.max(0, Math.min(255, b * vignette));
   out[dest + 3] = 255;
   if (labels) {
    const ls = coverSample(labels, x, y, width, height);
    const a = labels.rgba[ls + 3] / 255;
    if (a > 0) for (let c = 0; c < 3; c++) {
     out[dest + c] = Math.round(out[dest + c] * (1 - a) + labels.rgba[ls + c] * a);
    }
   }
  }
 }
 return out;
}

/** Paste map pixels into the card with rounded corners and a gold rim. */
export function pasteBronzeMap(card, cardWidth, pixels, rect) {
 const {x: rx, y: ry, width, height} = rect, radius = 16;
 for (let y = 0; y < height; y++) {
  for (let x = 0; x < width; x++) {
   if (!insideRounded(x, y, width, height, radius)) continue;
   const src = (y * width + x) * 4;
   const dest = ((ry + y) * cardWidth + rx + x) * 4;
   const edge = !insideRounded(x, y, width, height, radius - 3) ||
    x < 3 || y < 3 || x >= width - 3 || y >= height - 3;
   if (edge) {
    card[dest] = 196; card[dest + 1] = 138; card[dest + 2] = 72;
   } else {
    card[dest] = pixels[src]; card[dest + 1] = pixels[src + 1]; card[dest + 2] = pixels[src + 2];
   }
   card[dest + 3] = 255;
  }
 }
}

/** Honest fallback when no tile arrives: labelled grid, never fake rings. */
export function pasteBronzeGrid(card, cardWidth, rect) {
 const {x: rx, y: ry, width, height} = rect, radius = 16;
 for (let y = 0; y < height; y++) {
  for (let x = 0; x < width; x++) {
   if (!insideRounded(x, y, width, height, radius)) continue;
   const dest = ((ry + y) * cardWidth + rx + x) * 4;
   const grid = x % 64 === 0 || y % 64 === 0;
   const edge = x < 3 || y < 3 || x >= width - 3 || y >= height - 3;
   const [r, g, b] = edge ? [196, 138, 72] : grid ? [122, 88, 52] : [38, 26, 16];
   card[dest] = r; card[dest + 1] = g; card[dest + 2] = b; card[dest + 3] = 255;
  }
 }
}
