const repository = 'helbermoura2/Monitor-Global';
const feed = `https://raw.githubusercontent.com/${repository}/main/data/defesa-civil-br.json`;
const workflow = `https://api.github.com/repos/${repository}/actions/workflows/defesa-civil-sp.yml/dispatches`;
const official = 'https://idapfile.mdr.gov.br/idap/api/rss/cap';

export async function runCapSchedule(scheduledTime, env, request = fetch, now = Date.now()) {
  if (!env.CAP_GITHUB_DISPATCH_TOKEN) throw new Error('Configure CAP_GITHUB_DISPATCH_TOKEN');
  let health = 'unavailable';
  try {
    const response = await request(`${feed}?minute=${Math.floor(now / 60000)}`, {
      redirect: 'manual', signal: AbortSignal.timeout(10000),
    });
    if (response.ok) {
      const data = await response.json();
      if (data.version === 1 && data.scope === 'BRASIL' && data.source === official &&
          Array.isArray(data.alerts) && Number.isSafeInteger(data.checkedAt) &&
          Number.isSafeInteger(data.updatedAt) && data.updatedAt > 0 &&
          data.updatedAt <= data.checkedAt + 60000 && data.checkedAt <= now + 60000) {
        health = now - data.checkedAt >= 900000 ? 'stale' : 'fresh';
      }
    }
  } catch {
    // Record unavailable separately from a valid, stale public feed.
  }
  const response = await request(workflow, {
    method: 'POST', redirect: 'manual', signal: AbortSignal.timeout(10000),
    headers: {
      authorization: `Bearer ${env.CAP_GITHUB_DISPATCH_TOKEN}`,
      accept: 'application/vnd.github+json',
      'content-type': 'application/json',
      'user-agent': 'ArgosOrbis-CAP-scheduler',
    },
    body: JSON.stringify({
      ref: 'main',
      inputs: { scheduler_tick: new Date(scheduledTime).toISOString(), public_health: health },
    }),
  });
  if (!response.ok) throw new Error(`GitHub CAP dispatch failed (${response.status})`);
  return health;
}

export default {
  async scheduled(event, env) {
    const health = await runCapSchedule(event.scheduledTime, env);
    if (health !== 'fresh') console.warn('CAP national public feed:', health);
  },
};
