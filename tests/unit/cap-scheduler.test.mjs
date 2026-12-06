import test from 'node:test';
import assert from 'node:assert/strict';
import {runCapSchedule} from '../../worker/cap-scheduler.mjs';

const now = Date.parse('2026-12-06T00:15:00Z');
const env = {CAP_GITHUB_DISPATCH_TOKEN: 'fixture'};
function snapshot(age) {
  return {
    version: 1, scope: 'BRASIL', source: 'https://idapfile.mdr.gov.br/idap/api/rss/cap',
    checkedAt: now - age, updatedAt: now - age - 1000, alerts: [],
  };
}
for (const [age, expected] of [[1000, 'fresh'], [900000, 'stale'], [-61000, 'unavailable']]) {
  test(`dispatches a tick when public feed is ${expected}`, async () => {
    const calls = [];
    const status = await runCapSchedule(now, env, async (url, options) => {
      calls.push([url, options]);
      return calls.length === 1 ? Response.json(snapshot(age)) : new Response(null, {status: 204});
    }, now);
    assert.equal(status, expected);
    assert.equal(calls[0][0], `https://raw.githubusercontent.com/helbermoura2/Monitor-Global/main/data/defesa-civil-br.json?minute=${now / 60000}`);
    assert.equal(calls[0][1].headers, undefined);
    assert.match(calls[1][0], /actions\/workflows\/defesa-civil-sp\.yml\/dispatches$/);
    assert.equal(calls[1][1].headers.authorization, 'Bearer fixture');
    assert.deepEqual(JSON.parse(calls[1][1].body), {
      ref: 'main', inputs: {scheduler_tick: '2026-12-06T00:15:00.000Z', public_health: expected},
    });
  });
}

test('reports rejected dispatch without exposing its response', async () => {
  await assert.rejects(runCapSchedule(now, env, async () => new Response('private', {status: 403}), now),
    /^Error: GitHub CAP dispatch failed \(403\)$/);
});
test('does not dispatch without a credential', async () => {
  await assert.rejects(runCapSchedule(now, {}, () => assert.fail('unexpected fetch'), now),
    /Configure CAP_GITHUB_DISPATCH_TOKEN/);
});
