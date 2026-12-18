/* Admin-only manual Telegram video publication.
 *
 * The public Worker authenticates X-Admin-Token before forwarding here. This
 * handler runs in a dedicated Durable Object instance, so uploads are
 * serialized and the SHA-256 reservation is durable before sendVideo starts.
 * A confirmed or uncertain send is never repeated automatically; only an
 * explicit Telegram rejection may be retried with the same file.
 */

// Telegram accepts larger bot uploads, but this route deliberately buffers the
// multipart request in the Worker and forwards it to a Durable Object. Keep an
// honest, memory-safe ceiling comfortably above the approved 14 MB v9 video.
export const TELEGRAM_ADMIN_VIDEO_MAX_BYTES = 20 * 1024 * 1024;
export const TELEGRAM_ADMIN_VIDEO_MAX_CAPTION = 1024;
const KEY_PREFIX = 'telegram-admin-video:v1:';
const headers = {'Cache-Control': 'no-store'};
const reply = (body, status = 200) => Response.json(body, {status, headers});
const hex = bytes => [...new Uint8Array(bytes)].map(x => x.toString(16).padStart(2, '0')).join('');

function cleanFilename(value) {
  const name = String(value || 'argos-orbis-video.mp4')
    .split(/[\\/]/).at(-1)
    .replace(/[^A-Za-z0-9._-]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 120);
  return /\.mp4$/i.test(name) ? name : 'argos-orbis-video.mp4';
}

function optionalPositiveInteger(form, name, max) {
  const raw = form.get(name);
  if (raw === null || raw === '') return {ok: true, value: null};
  const value = Number(raw);
  if (!Number.isSafeInteger(value) || value <= 0 || value > max) return {ok: false};
  return {ok: true, value};
}

function isMp4(bytes) {
  if (!(bytes instanceof ArrayBuffer) || bytes.byteLength < 12) return false;
  const view = new DataView(bytes);
  // ISO BMFF files carry the box type "ftyp" at bytes 4..8.
  return view.getUint8(4) === 0x66 && view.getUint8(5) === 0x74 &&
    view.getUint8(6) === 0x79 && view.getUint8(7) === 0x70;
}

export async function sendTelegramAdminVideo(env, video) {
  if (!env.TELEGRAM_BOT_TOKEN || !env.TELEGRAM_CHAT_ID) {
    throw Error('Telegram não configurado');
  }
  const form = new FormData();
  form.set('chat_id', String(env.TELEGRAM_CHAT_ID));
  form.set('caption', video.caption);
  form.set('supports_streaming', 'true');
  if (video.duration) form.set('duration', String(video.duration));
  if (video.width) form.set('width', String(video.width));
  if (video.height) form.set('height', String(video.height));
  form.set('video', new Blob([video.bytes], {type: 'video/mp4'}), video.filename);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 120000);
  try {
    const response = await fetch(
      'https://api.telegram.org/bot' + env.TELEGRAM_BOT_TOKEN + '/sendVideo',
      {method: 'POST', body: form, signal: controller.signal}
    );
    const result = await response.json().catch(() => ({}));
    if (!response.ok || result.ok !== true) {
      const error = new Error(result.description || 'Telegram não confirmou o envio');
      // Only an explicit client-side rejection proves that no post was made.
      // Timeouts, network failures and 5xx responses remain uncertain.
      error.definitelyRejected = Boolean(
        result.ok === false && response.status >= 400 && response.status < 500
      );
      throw error;
    }
    return result;
  } finally {
    clearTimeout(timer);
  }
}

export async function handleTelegramAdminVideo(storage, env, request, {
  now = Date.now(),
  send = sendTelegramAdminVideo,
  maxBytes = TELEGRAM_ADMIN_VIDEO_MAX_BYTES
} = {}) {
  if (request.method !== 'POST') {
    return reply({ok: false, error: 'Método não permitido'}, 405);
  }
  if (!env.TELEGRAM_BOT_TOKEN || !env.TELEGRAM_CHAT_ID) {
    return reply({ok: false, reason: 'missing-secrets', error: 'Token do bot ou identificador do canal ausente no Worker.'}, 503);
  }

  const declared = Number(request.headers.get('Content-Length'));
  if (Number.isFinite(declared) && declared > maxBytes + 65536) {
    return reply({ok: false, reason: 'too-large', maxBytes, error: 'Vídeo acima do limite administrativo de 20 MiB.'}, 413);
  }

  let form;
  try {
    const type = request.headers.get('Content-Type') || '';
    if (!type.startsWith('multipart/form-data')) {
      return reply({ok: false, error: 'Envie o vídeo em multipart/form-data, no campo video.'}, 415);
    }
    form = await request.formData();
  } catch {
    return reply({ok: false, error: 'Upload não pôde ser lido.'}, 400);
  }

  const file = form.get('video');
  const caption = String(form.get('caption') || '').replace(/\r\n?/g, '\n').trim();
  if (!file || typeof file.arrayBuffer !== 'function') {
    return reply({ok: false, error: 'Envie o arquivo MP4 no campo video.'}, 400);
  }
  if (file.type !== 'video/mp4') {
    return reply({ok: false, error: 'Somente vídeo MP4 é aceito nesta rota.'}, 415);
  }
  if (!Number.isSafeInteger(file.size) || file.size <= 0 || file.size > maxBytes) {
    return reply({ok: false, reason: 'too-large', maxBytes, error: 'Vídeo acima do limite administrativo de 20 MiB.'}, 413);
  }
  if (!caption || caption.length > TELEGRAM_ADMIN_VIDEO_MAX_CAPTION) {
    return reply({ok: false, error: 'Informe uma legenda em português com até 1024 caracteres.'}, 400);
  }

  const duration = optionalPositiveInteger(form, 'duration', 86400);
  const width = optionalPositiveInteger(form, 'width', 16384);
  const height = optionalPositiveInteger(form, 'height', 16384);
  if (!duration.ok || !width.ok || !height.ok) {
    return reply({ok: false, error: 'duration, width e height devem ser inteiros positivos válidos.'}, 400);
  }

  let bytes;
  try {
    bytes = await file.arrayBuffer();
  } catch {
    return reply({ok: false, error: 'Arquivo não pôde ser lido.'}, 400);
  }
  if (bytes.byteLength !== file.size || bytes.byteLength > maxBytes || !isMp4(bytes)) {
    return reply({ok: false, error: 'Envie um arquivo MP4 válido, sem alterações.'}, 422);
  }

  const sha256 = hex(await crypto.subtle.digest('SHA-256', bytes));
  const key = KEY_PREFIX + sha256;
  try {
    const existing = await storage.get(key);
    if (existing?.status === 'sent') {
      return reply({ok: true, alreadySent: true, posted: false, messageId: existing.messageId, sha256});
    }
    if (existing?.status === 'sending' || existing?.status === 'uncertain') {
      return reply({
        ok: false,
        reason: 'uncertain',
        sha256,
        error: 'Este vídeo já tem um envio em andamento ou sem confirmação. Confira o canal antes de tentar outra vez.'
      }, 409);
    }
    // Reserve before calling Telegram. If the response is lost after Telegram
    // accepts the video, this record prevents a duplicate post.
    await storage.put(key, {status: 'sending', at: now, sha256, bytes: bytes.byteLength});
  } catch {
    return reply({ok: false, reason: 'storage-unavailable', error: 'Proteção contra duplicatas indisponível; nenhum vídeo foi enviado.'}, 503);
  }

  try {
    const result = await send(env, {
      bytes,
      caption,
      filename: cleanFilename(form.get('filename') || file.name),
      duration: duration.value,
      width: width.value,
      height: height.value
    });
    const messageId = result?.result?.message_id;
    if (result?.ok !== true || !Number.isSafeInteger(messageId)) {
      throw Error('Telegram não confirmou a mensagem');
    }
    try {
      await storage.put(key, {status: 'sent', at: now, messageId, sha256, bytes: bytes.byteLength});
    } catch {
      console.warn('Vídeo Telegram enviado; falha ao registrar confirmação');
    }
    return reply({ok: true, posted: true, alreadySent: false, messageId, sha256, channel: '@argosorbis'});
  } catch (error) {
    const explicit = error?.definitelyRejected === true;
    try {
      await storage.put(key, {
        status: explicit ? 'rejected' : 'uncertain',
        at: now,
        sha256,
        bytes: bytes.byteLength
      });
    } catch {}
    return reply({
      ok: false,
      reason: explicit ? 'rejected' : 'uncertain',
      sha256,
      error: explicit
        ? 'Telegram recusou o vídeo. Verifique as permissões do bot e tente novamente.'
        : 'Envio sem confirmação. Confira @argosorbis antes de tentar novamente para evitar duplicação.'
    }, 502);
  }
}
