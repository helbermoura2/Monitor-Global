import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

// Regression: celular 0.1.138 merged to main (PR #1009) but never appeared on
// the phone, because publish-stable required a '[publish-mobile-stable]'
// marker in the head commit message and the squash merge did not carry it.
// Only the preview channel was updated; the app reads mobile-stable, whose
// manifest stayed at 0.1.137 (versionCode 188), so PhoneUpdater correctly
// reported "Versão atualizada". A version bump merged to main must publish
// the stable channel without depending on a commit-message marker.
const workflow = readFileSync(
  new URL('../../.github/workflows/android-mobile-preview.yml', import.meta.url),
  'utf8',
);
const gradle = readFileSync(
  new URL('../../android-mobile/app/build.gradle', import.meta.url),
  'utf8',
);

test('publish-stable runs on push to main without a commit-message marker', () => {
  assert.ok(!workflow.includes('[publish-mobile-stable]'),
    'stable publication must not depend on a forgotten commit-message marker');
  const job = workflow.slice(workflow.indexOf('\n  publish-stable:'));
  assert.match(job, /github\.event_name == 'push'/);
  assert.match(job, /inputs\.publish_stable == true/,
    'manual workflow_dispatch publication stays available');
});

test('publish-stable only uploads when the channel is behind build.gradle', () => {
  const job = workflow.slice(workflow.indexOf('\n  publish-stable:'));
  assert.match(job, /releases\/download\/mobile-stable\/mobile-update\.json/);
  assert.match(job, /code>int\(published\['versionCode'\]\)/);
  assert.match(job, /steps\.gate\.outputs\.publish == 'true'/);
});

test('stable versionCode is exactly one above the preview versionCode', () => {
  const preview = Number(gradle.match(/versionCode\s+(\d+)/)[1]);
  const stable = Number(gradle.match(/output\.versionCode\.set\((\d+)\)/)[1]);
  assert.equal(stable, preview + 1);
  assert.match(gradle, /versionName '\d+\.\d+\.\d+'/);
});
