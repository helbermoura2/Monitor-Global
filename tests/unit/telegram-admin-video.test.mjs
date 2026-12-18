import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {
  handleTelegramAdminVideo,
  sendTelegramAdminVideo,
  TELEGRAM_ADMIN_VIDEO_MAX_BYTES
} from '../../worker/telegram-admin-video.mjs';

const env = {TELEGRAM_BOT_TOKEN: 'fake-bot', TELEGRAM_CHAT_ID: '-100456'};
const caption = '🎬 ARGOS ORBIS\n\nTerremoto M7,2 a leste de Shikotan, Rússia.\nVisualização esquemática com dados reais do USGS.\n\n📢 @argosorbis';

function fakeStore() {
  const rows = new Map();
  return {
    rows,
    get: async key => rows.get(key),
    put: async (key, value) => rows.set(key, structuredClone(value))
  };
}

function mp4Bytes(extra = 32) {
  const bytes = new Uint8Array(16 + extra);
  bytes.set([0, 0, 0, 24], 0);
  bytes.set([0x66, 0x74, 0x79, 0x70], 4); // ftyp
  bytes.set([0x69, 0x73, 0x6f, 0x6d], 8); // isom
  return bytes;
}

function upload({bytes = mp4Bytes(), type = 'video/mp4', text = caption, filename = 'video-m7-2.mp4'} = {}) {
  const form = new FormData();
  form.set('video', new Blob([bytes], {type}), filename);
  form.set('caption', text);
  form.set('duration', '60');
  form.set('width', '1080');
  form.set('height', '1920');
  return new Request('https://internal/__telegram-admin-video', {method: 'POST', body: form});
}

test('approved-size limit covers the 14 MB v9 video without pretending to be unlimited', () => {
  assert.equal(TELEGRAM_ADMIN_VIDEO_MAX_BYTES, 20 * 1024 * 1024);
  assert.ok(14191857 < TELEGRAM_ADMIN_VIDEO_MAX_BYTES);
});

test('missing secrets, wrong media, invalid MP4, empty caption and oversize never send', async () => {
  let calls = 0;
  const send = async () => { calls++; return {ok: true, result: {message_id: 1}}; };
  assert.equal((await handleTelegramAdminVideo(fakeStore(), {}, upload(), {send})).status, 503);
  assert.equal((await handleTelegramAdminVideo(fakeStore(), env, upload({type: 'image/png'}), {send})).status, 415);
  assert.equal((await handleTelegramAdminVideo(fakeStore(), env, upload({bytes: new Uint8Array(64)}), {send})).status, 422);
  assert.equal((await handleTelegramAdminVideo(fakeStore(), env, upload({text: ' '}), {send})).status, 400);
  assert.equal((await handleTelegramAdminVideo(fakeStore(), env, upload({text: 'x'.repeat(1025)}), {send})).status, 400);
  assert.equal((await handleTelegramAdminVideo(fakeStore(), env, upload(), {send, maxBytes: 16})).status, 413);
  assert.equal(calls, 0);
});

test('sends once and deduplicates the exact same SHA-256', async () => {
  const store = fakeStore();
  let calls = 0;
  let received;
  const send = async (_env, video) => {
    calls++;
    received = video;
    return {ok: true, result: {message_id: 987}};
  };

  const first = await handleTelegramAdminVideo(store, env, upload(), {send, now: 1000});
  assert.equal(first.status, 200);
  const firstBody = await first.json();
  assert.equal(firstBody.posted, true);
  assert.equal(firstBody.messageId, 987);
  assert.match(firstBody.sha256, /^[a-f0-9]{64}$/);
  assert.equal(received.caption, caption);
  assert.equal(received.filename, 'video-m7-2.mp4');
  assert.equal(received.duration, 60);
  assert.equal(received.width, 1080);
  assert.equal(received.height, 1920);

  const second = await handleTelegramAdminVideo(store, env, upload(), {send, now: 2000});
  assert.equal(second.status, 200);
  assert.deepEqual(await second.json(), {
    ok: true,
    alreadySent: true,
    posted: false,
    messageId: 987,
    sha256: firstBody.sha256
  });
  assert.equal(calls, 1);
});

test('uncertain delivery blocks duplicates; explicit Telegram rejection may retry', async () => {
  let store = fakeStore();
  let calls = 0;
  const uncertain = async () => { calls++; throw Error('connection dropped after remote send'); };
  assert.equal((await handleTelegramAdminVideo(store, env, upload(), {send: uncertain})).status, 502);
  const blocked = await handleTelegramAdminVideo(store, env, upload(), {send: uncertain});
  assert.equal(blocked.status, 409);
  assert.equal((await blocked.json()).reason, 'uncertain');
  assert.equal(calls, 1);

  store = fakeStore();
  calls = 0;
  const rejectOnce = async () => {
    calls++;
    if (calls === 1) {
      const error = Error('Forbidden');
      error.definitelyRejected = true;
      throw error;
    }
    return {ok: true, result: {message_id: 654}};
  };
  assert.equal((await handleTelegramAdminVideo(store, env, upload(), {send: rejectOnce})).status, 502);
  const retry = await handleTelegramAdminVideo(store, env, upload(), {send: rejectOnce});
  assert.equal(retry.status, 200);
  assert.equal((await retry.json()).messageId, 654);
  assert.equal(calls, 2);
});

test('storage failure happens before Telegram and never sends', async () => {
  const store = fakeStore();
  store.get = async () => { throw Error('storage unavailable'); };
  let calls = 0;
  const response = await handleTelegramAdminVideo(store, env, upload(), {
    send: async () => { calls++; return {ok: true, result: {message_id: 1}}; }
  });
  assert.equal(response.status, 503);
  assert.equal(calls, 0);
});

test('default sender uses sendVideo with existing bot/channel secrets and Portuguese caption', async () => {
  const previous = globalThis.fetch;
  let sent;
  globalThis.fetch = async (url, options) => {
    sent = {url: String(url), form: options.body};
    return Response.json({ok: true, result: {message_id: 321}});
  };
  try {
    const result = await sendTelegramAdminVideo(env, {
      bytes: mp4Bytes().buffer,
      caption,
      filename: 'video-m7-2.mp4',
      duration: 60,
      width: 1080,
      height: 1920
    });
    assert.equal(result.result.message_id, 321);
    assert.match(sent.url, /\/sendVideo$/);
    assert.equal(sent.form.get('chat_id'), '-100456');
    assert.equal(sent.form.get('caption'), caption);
    assert.equal(sent.form.get('supports_streaming'), 'true');
    assert.equal(sent.form.get('duration'), '60');
    assert.equal(sent.form.get('width'), '1080');
    assert.equal(sent.form.get('height'), '1920');
    assert.equal(sent.form.get('video').type, 'video/mp4');
    assert.equal(sent.form.get('video').name, 'video-m7-2.mp4');
  } finally {
    globalThis.fetch = previous;
  }
});

test('public endpoint requires admin token, forwards only POST to dedicated DO and preserves response', async () => {
  let source = await readFile(new URL('../../monitor-global-worker-7_7_0.js', import.meta.url), 'utf8');
  source = source.replace(/from "(\.\/[^"\n]+)"/g, (_, p) => 'from ' + JSON.stringify(new URL('../../' + p.slice(2), import.meta.url).href));
  const {default: worker} = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));
  const endpoint = 'https://worker.test/telegram-admin-video';
  let calls = 0;
  let received;
  const workerEnv = {
    ADMIN_TOKEN: 'private',
    EARTHQUAKE_ALERTS: {
      idFromName: name => { assert.equal(name, 'telegram-admin-video-v1'); return name; },
      get: () => ({fetch: async request => {
        calls++;
        received = request;
        return Response.json({ok: true, posted: true, messageId: 987});
      }})
    }
  };

  for (const headers of [{}, {'X-Admin-Token': 'wrong'}]) {
    const response = await worker.fetch(new Request(endpoint, {method: 'POST', headers, body: new FormData()}), workerEnv);
    assert.equal(response.status, 401);
  }
  assert.equal(calls, 0);

  const get = await worker.fetch(new Request(endpoint, {headers: {'X-Admin-Token': 'private'}}), workerEnv);
  assert.equal(get.status, 405);
  assert.equal(calls, 0);

  const form = new FormData();
  form.set('video', new Blob([mp4Bytes()], {type: 'video/mp4'}), 'video.mp4');
  form.set('caption', caption);
  const response = await worker.fetch(new Request(endpoint, {
    method: 'POST',
    headers: {'X-Admin-Token': 'private'},
    body: form
  }), workerEnv);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('Cache-Control'), 'no-store');
  assert.equal(response.headers.get('Access-Control-Allow-Origin'), '*');
  assert.equal((await response.json()).messageId, 987);
  assert.equal(calls, 1);
  assert.equal(received.method, 'POST');
  assert.equal(new URL(received.url).pathname, '/__telegram-admin-video');
  assert.match(received.headers.get('Content-Type'), /^multipart\/form-data;/);
  assert.equal(received.headers.get('X-Admin-Token'), null);
});
