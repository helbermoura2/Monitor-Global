import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

// Regression: celular 0.1.138 merged to main (PR #1009) but never appeared on
// the phone. The app reads only the mobile-stable manifest
// (PhoneUpdateChannel), and publish-stable is a manual protected step: it
// runs on workflow_dispatch with publish_stable=true, or on a push whose head
// commit message carries '[publish-mobile-stable]'. The squash merge carried
// neither, so only mobile-preview updated and the stable manifest stayed at
// 0.1.137 (versionCode 188); PhoneUpdater then correctly reported the phone
// as up to date. These tests pin the gate and its documentation so a merge
// is never again mistaken for a stable publication.
const workflow = readFileSync(
  new URL('../../.github/workflows/android-mobile-preview.yml', import.meta.url),
  'utf8',
);
const readme = readFileSync(
  new URL('../../android-mobile/README.md', import.meta.url),
  'utf8',
);
const gradle = readFileSync(
  new URL('../../android-mobile/app/build.gradle', import.meta.url),
  'utf8',
);

test('publish-stable gate is dispatch or explicit marker, never merge alone', () => {
  const job = workflow.slice(workflow.indexOf('\n  publish-stable:'));
  assert.match(job, /inputs\.publish_stable == true/);
  assert.match(job, /contains\(github\.event\.head_commit\.message, '\[publish-mobile-stable\]'\)/);
  assert.match(job, /releases\/download\/mobile-stable\/mobile-update\.json|channel':'mobile-stable'/);
});

test('README documents both publication routes and manifest verification', () => {
  assert.match(readme, /O merge sozinho não faz a atualização aparecer no celular/);
  assert.match(readme, /publish_stable/);
  assert.match(readme, /\[publish-mobile-stable\]/);
  assert.match(readme, /mobile-stable\/mobile-update\.json/);
});

test('stable versionCode is exactly one above the preview versionCode', () => {
  const preview = Number(gradle.match(/versionCode\s+(\d+)/)[1]);
  const stable = Number(gradle.match(/output\.versionCode\.set\((\d+)\)/)[1]);
  assert.equal(stable, preview + 1);
  assert.match(gradle, /versionName '\d+\.\d+\.\d+'/);
});
