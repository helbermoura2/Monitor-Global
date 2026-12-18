export const TUAL_WIDTH = 1024;
export const TUAL_HEIGHT = 1536;
export const TUAL_TSUNAMI_ROWS = [1000, 1068];
const MAP_Y = 292;
const MAP_HEIGHT = 711;
const ANCHOR_Y = 348;
// Realistic map rectangle inside the old card (logical 800x1440 space).
export const TUAL_MAP_RECT = {x:27, y:414, width:746, height:572};
const EPI_X = 400;
const EPI_Y = TUAL_MAP_RECT.y + TUAL_MAP_RECT.height * ANCHOR_Y / MAP_HEIGHT;
const IVORY = '#f8d29e';
const COPPER = '#d8995c';

function telegramFrame(ev) {
    const frame = globalThis.QuakeCardLayout.frame(ev);
    const span = frame.maxLon - frame.minLon;
    return {...frame, height: MAP_HEIGHT, anchorY: ANCHOR_Y,
        minLat: Number(ev.lat) - span * (MAP_HEIGHT - ANCHOR_Y) / 800,
        maxLat: Number(ev.lat) + span * ANCHOR_Y / 800};
}

function fit(p, value, size, width) {
    const text = String(value).trim();
    let scaled = size;
    while (scaled > size * .65 && p.measure(text, scaled) > width) scaled--;
    if (p.measure(text, scaled) <= width) return [text, scaled];
    let clipped = text;
    while (clipped.length && p.measure(clipped + '…', scaled) > width) clipped = clipped.slice(0, -1);
    return [clipped + '…', scaled];
}

function label(p, value, x, y, size, width, color = IVORY, shadow = true) {
    const [text, scaled] = fit(p, value, size, width);
    if (shadow) p.text(text, x + 1.5, y + 2, scaled, '#130b07');
    p.text(text, x, y, scaled, color);
}

function centered(p, value, x, y, size, width) {
    const [text, scaled] = fit(p, value, size, width);
    label(p, text, x - p.measure(text, scaled) / 2, y, scaled, width);
}

function drawTsunami(p, status) {
    const group = status?.regionalGroups?.find(g => !g.stale && ['warning','watch','advisory'].includes(g.state));
    if (!group && (!status || status.stale || !['warning','watch','advisory'].includes(status.state))) return;
    p.roundRect(44, 940, 712, 59, COPPER);
    p.roundRect(46, 942, 708, 55, '#2d1a13');
    label(p, 'AVISO OFICIAL DE TSUNAMI · ' + (status.source || group?.source || 'Autoridade oficial'), 59, 946, 21, 680);
    const area = status.areas || group?.regions?.join(' · ') || 'Siga as orientações das autoridades locais.';
    label(p, area, 59, 974, 16, 680);
}

function severity(mag) {
    if (!Number.isFinite(mag)) return ['SEM MAGNITUDE', '#8a6a44'];
    if (mag < 4) return ['LEVE', '#26968e'];
    if (mag < 5.5) return ['MODERADO', '#c98a2d'];
    if (mag < 7) return ['FORTE', '#cd3e28'];
    return ['MUITO FORTE', '#a3121f'];
}

function drawPlaque(p, ev) {
    const mag = Number(ev.mag);
    const [word, color] = severity(mag);
    // Same plaque, same position as the approved card; severity joins it.
    p.roundRect(30, 324, 228, 113, '#2a1a0e');
    p.gradient(36, 330, 216, 101, '#3a2412', '#1c1007');
    for (const [x, y, w, h] of [[30,324,228,3],[30,434,228,3],[30,324,3,113],[255,324,3,113]]) p.rect(x, y, w, h, '#c48a48');
    for (const [x, y, w, h] of [[36,330,216,2],[36,429,216,2],[36,330,2,101],[250,330,2,101]]) p.rect(x, y, w, h, color);
    centered(p, Number.isFinite(mag) ? 'M' + mag.toFixed(1).replace('.', ',') : 'M—', 144, 330, 60, 200);
    const sealW = p.measure(word, 19) + 36;
    p.roundRect(144 - sealW / 2, 399, sealW, 30, color);
    // No drop shadow and a brighter, larger word: at 16px the shadow ate
    // the thin serif glyphs on the red seal and FORTE read clipped/dark.
    label(p, word, 144 - p.measure(word, 19) / 2, 404, 19, sealW, '#fff8e6', false);
    if (ev.test) label(p, 'SIMULAÇÃO', 288, 323, 28, 220);
}

// The painter scales x by TUAL_WIDTH/800 and y by TUAL_HEIGHT/1440, so a
// radius drawn with p.arc is an ellipse in logical coordinates: horizontal
// extent radius/RATIO, vertical extent radius.
const RATIO = (TUAL_WIDTH / 800) / (TUAL_HEIGHT / 1440);

// Helber 2026-12-18: "os raios estão ultrapassando o mapa" — the estimated
// MMI circles were drawn as full 360° arcs over the bronze above and below
// the map. Draw only the segments whose midpoint lies inside the map
// rectangle, so the isolines are clipped to the map like the ShakeMap ones.
function clippedCircle(p, radius, color) {
    const {x, y, width, height} = TUAL_MAP_RECT;
    const step = 2;
    for (let start = 0; start < 360; start += step) {
        const mid = (start + step / 2) * Math.PI / 180;
        const mx = EPI_X + radius / RATIO * Math.cos(mid);
        const my = EPI_Y + radius * Math.sin(mid);
        if (mx < x + 3 || mx > x + width - 3 || my < y + 3 || my > y + height - 3) continue;
        p.arc(EPI_X, EPI_Y, radius, 2.2, start, step, color);
    }
}

// Place a contour label on its circle, inside the map, clear of the
// legend/scale stack (bottom-left), the north medallion (top-right) and
// the labels already placed. Radius contours try the open-ocean diagonals
// first; ShakeMap anchors keep their real point when it is usable.
function contourLabel(a, w2, placed) {
    const {x, y, width, height} = TUAL_MAP_RECT;
    const candidates = [];
    if (a.radius) {
        for (const deg of [38, -38, 142, -142, 62, -62, 118, -118, 90, -90, 0, 180]) {
            const rad = deg * Math.PI / 180;
            candidates.push([EPI_X + a.radius / RATIO * Math.cos(rad), EPI_Y + a.radius * Math.sin(rad)]);
        }
    }
    candidates.push([a.x, a.y]);
    for (const [cx, cy] of candidates) {
        const lx = cx - w2 / 2, ly = cy - 15;
        if (lx < x + 8 || lx + w2 > x + width - 8 || ly < y + 8 || ly + 30 > y + height - 8) continue;
        if (lx < x + 410 && ly > y + height - 160) continue;
        if (lx + w2 > x + width - 96 && ly < y + 96) continue;
        if (placed.some(([px, py, pw]) => lx < px + pw + 6 && px < lx + w2 + 6 && ly < py + 36 && py < ly + 36)) continue;
        return [lx, ly];
    }
    return [Math.max(x + 8, Math.min(x + width - w2 - 8, a.x - w2 / 2)),
        Math.max(y + 8, Math.min(y + height - 42, a.y - 15))];
}

function drawMapChrome(p, ev) {
    const {x, y, width, height} = TUAL_MAP_RECT;
    // The art's compass rose sits under the map; only the tip of its "S"
    // peeked out below the map's bottom edge as a stray glyph. Cover that
    // strip with the surrounding bronze tone.
    p.gradient(352, y + height - 2, 96, 26, '#38220f', '#201206');
    const contours = (ev.imageContours || []).filter(a => Number.isFinite(a.x) && Number.isFinite(a.y));
    // Isolines first, clipped to the map; every piece of chrome below is
    // opaque and drawn over them, so no line crosses a label or the legend.
    for (const a of contours.slice(0, 6)) {
        if (a.radius) clippedCircle(p, a.radius, a.color || '#e8b86e');
    }
    // North medallion, bronze finish, inside the map.
    p.dot(x + width - 40, y + 42, 24, '#100a04');
    p.arc(x + width - 40, y + 42, 23, 2, 0, 360, '#e8b86e');
    p.dot(x + width - 40, y + 28, 4, '#e8b86e');
    centered(p, 'N', x + width - 40, y + 40, 16, 30);
    // Scale bar from the real frame bounds.
    const frame = ev.imageFrame;
    if (frame && frame.maxLon > frame.minLon) {
        const kmPerDegree = 111.32 * Math.max(.05, Math.cos(Number(ev.lat) * Math.PI / 180));
        const widthKm = (frame.maxLon - frame.minLon) * kmPerDegree;
        const target = widthKm * .22, unit = 10 ** Math.floor(Math.log10(target));
        const km = [1, 2, 5, 10].map(n => n * unit).filter(n => n <= target).at(-1) || unit;
        const px = km / widthKm * width, sx = x + 24, sy = y + height - 34;
        p.roundRect(sx - 12, sy - 30, px + 24, 44, '#100a04');
        p.rect(sx, sy + 4, px, 3, '#faeed6');
        p.rect(sx, sy - 2, 3, 12, '#faeed6');
        p.rect(sx + px - 3, sy - 2, 3, 12, '#faeed6');
        centered(p, km + ' km', sx + px / 2, sy - 24, 16, px + 20);
    }
    if (contours.length) {
        const legend = ev.shaking?.status === 'available'
            ? 'Isolinhas: intensidade MMI (ShakeMap USGS)' : 'Isolinhas: intensidade MMI estimada';
        const w = p.measure(legend, 16) + 28;
        // Legend stacked above the scale box with a clear gap; the two
        // boxes used to overlap into one merged block.
        p.roundRect(x + 18, y + height - 122, w, 34, '#100a04');
        label(p, legend, x + 32, y + height - 114, 16, w - 20);
        const placed = [];
        for (const a of contours.slice(0, 6)) {
            const w2 = p.measure(a.roman, 16) + 22;
            const [lx, ly] = contourLabel(a, w2, placed);
            placed.push([lx, ly, w2]);
            p.roundRect(lx, ly, w2, 30, '#0e0903');
            p.rect(lx, ly, w2, 3, a.color || '#e8b86e');
            centered(p, a.roman, lx + w2 / 2, ly + 6, 16, w2);
        }
    }
    if (ev.imageMapAvailable) {
        const credit = 'Esri World Imagery';
        const cw = p.measure(credit, 13);
        p.roundRect(x + width - cw - 28, y + height - 32, cw + 24, 26, '#100a04');
        label(p, credit, x + width - cw - 16, y + height - 24, 13, 220);
    }
}

function draw(p, ev) {
    const country = /^[A-Z]{2}$/.test(ev.imageCountryCode || '')
        ? new Intl.DisplayNames(['pt-BR'], {type:'region'}).of(ev.imageCountryCode) : '';
    let place = String(globalThis.EventPortuguese?.place?.(ev.place) || ev.place || 'Local não informado').trim();
    if (country && !place.toLocaleLowerCase('pt-BR').includes(country.toLocaleLowerCase('pt-BR'))) {
        place = place.replace(/,\s*(Indonesia|Japan|Chile|Peru|Brazil|Philippines|Russia|Fiji)$/i, '');
        place += ', ' + country;
    }
    const [title, size] = fit(p, place, 37, country ? 630 : 681);
    label(p, title, 61, 222 + (37 - size) / 2, size, 681);
    // Flag of the quake's country, always beside the place when known;
    // oceanic/unknown events get no invented flag.
    if (country) p.flag('country', ev.imageCountryCode, 72 + p.measure(title, size), 224, 51, 50);

    drawMapChrome(p, ev);
    if (ev.imageMapAvailable) {
        const [, color] = severity(Number(ev.mag));
        p.dot(EPI_X, EPI_Y, 26, color);
        p.dot(EPI_X, EPI_Y, 17, color);
        p.arc(EPI_X, EPI_Y, 17, 3, 0, 360, '#fff4d6');
        p.dot(EPI_X, EPI_Y, 5, '#fffcf0');
    } else {
        centered(p, 'Mapa indisponível na fonte', 400, EPI_Y - 14, 23, 440);
        centered(p, 'Grade de referência, sem imagem do terreno', 400, EPI_Y + 18, 17, 440);
    }
    drawPlaque(p, ev);

    const date = new Date(ev.timeIso || NaN);
    const validDate = Number.isFinite(date.getTime());
    const zone = {timeZone:'America/Sao_Paulo'};
    label(p, validDate ? date.toLocaleDateString('pt-BR', zone) : 'Não informada', 95, 1080, 29, 184);
    if (validDate) label(p, date.toLocaleTimeString('pt-BR', {...zone, hour:'2-digit', minute:'2-digit', hour12:false}) + ' BRT', 95, 1112, 27, 180);
    const depthValue = Number(ev.depth);
    const depth = ev.depth != null && ev.depth !== '' && Number.isFinite(depthValue) && depthValue > 0
        ? Math.abs(depthValue).toLocaleString('pt-BR', {maximumFractionDigits:1}) + ' km' : 'Não informada';
    centered(p, depth, 398, 1084, 38, 206);
    centered(p, ev.source || 'Não informada', 629, 1085, 37, 185);
    centered(p, ev.reviewed ? 'Revisado' : ev.reviewStatus === 'unknown' ? 'Revisão não informada' : 'Registro automático', 202, 1174, 34, 235);
    const intensity = ev.mmi && ev.mmi !== '—' ? String(ev.mmi) : 'indisponível';
    const status = ev.shaking?.status === 'available' ? 'oficial' : 'estimada';
    centered(p, 'Intensidade ' + status + ' ' + intensity, 531, 1167, 31, 370);
    drawTsunami(p, ev.imageTsunami);
}

export const tualLayout = {MAP_Y, MAP_HEIGHT, ANCHOR_Y, CONTEXT:{x:0,y:0,width:0,height:0},
    showScale:false, bronze:true, MAP_RECT:TUAL_MAP_RECT, telegramFrame, draw, drawTsunami};
