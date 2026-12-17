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

function label(p, value, x, y, size, width, color = IVORY) {
    const [text, scaled] = fit(p, value, size, width);
    p.text(text, x + 1.5, y + 2, scaled, '#130b07');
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
    const sealW = p.measure(word, 17) + 34;
    p.roundRect(144 - sealW / 2, 400, sealW, 28, color);
    centered(p, word, 144, 397, 16, sealW);
    if (ev.test) label(p, 'SIMULAÇÃO', 288, 323, 28, 220);
}

function drawMapChrome(p, ev) {
    const {x, y, width, height} = TUAL_MAP_RECT;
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
    const contours = (ev.imageContours || []).filter(a => Number.isFinite(a.x) && Number.isFinite(a.y));
    if (contours.length) {
        const legend = ev.shaking?.status === 'available'
            ? 'Isolinhas: intensidade MMI (ShakeMap USGS)' : 'Isolinhas: intensidade MMI estimada';
        const w = p.measure(legend, 16) + 28;
        p.roundRect(x + 18, y + height - 96, w, 34, '#100a04');
        label(p, legend, x + 32, y + height - 88, 16, w - 20);
        for (const a of contours.slice(0, 6)) {
            if (a.radius) p.arc(EPI_X, EPI_Y, a.radius, 2.2, 0, 360, a.color || '#e8b86e');
            const w2 = p.measure(a.roman, 16) + 22;
            const lx = Math.max(x + 8, Math.min(x + width - w2 - 8, a.x - w2 / 2));
            const ly = Math.max(y + 8, Math.min(y + height - 42, a.y - 15));
            p.roundRect(lx, ly, w2, 30, '#0e0903');
            p.rect(lx, ly, w2, 3, a.color || '#e8b86e');
            centered(p, a.roman, lx + w2 / 2, ly + 6, 16, w2);
        }
    }
    if (ev.imageMapAvailable) {
        const credit = 'Esri World Imagery';
        label(p, credit, x + width - p.measure(credit, 13) - 16, y + height - 24, 13, 220);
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
