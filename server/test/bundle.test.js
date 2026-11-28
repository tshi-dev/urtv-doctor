'use strict';
const test = require('node:test');
const assert = require('node:assert');
const path = require('path');
const { load } = require('./load.js');
const { report } = require('./fixture.js');

test('the one-file bundle works beside sync.gs and adds only DOCTOR_, doPost and doGet', () => {
  const plain = load({ bundle: true });
  const before = new Set(Object.keys(load({ bundle: true, extra: [] })));
  const g = load({ bundle: true, extra: [path.join(__dirname, 'sync-names.gs')] });
  const added = Object.keys(plain).filter((k) => !k.startsWith('__') && !['post', 'console', 'Utilities', 'PropertiesService', 'CacheService',
    'LockService', 'ContentService', 'UrlFetchApp', 'SpreadsheetApp', 'Logger'].includes(k));
  assert.strictEqual(added.sort().join(','), 'DOCTOR_,doGet,doPost,doctorSelfTest');
  assert.strictEqual(g.syncReports(), 'sync');
  assert.strictEqual(g.run_(), 'run', 'sync.gs keeps its own run_');
  assert.ok(before.size > 0);
  // and it answers: a report through the bundle's doPost
  const src = load();   // for the hash of the fixture
  const r = report(src);
  const a = g.post({ op: 'report', report: r });
  assert.strictEqual(a.ok, true);
  assert.strictEqual(a.code, src.shortCode_(r.hash));
  assert.ok(g.__sheets.doctor, 'the doctor tab, written at the end');
  assert.strictEqual(JSON.parse(g.doGet().text).service, 'urtv-doctor');
});

test('doctorSelfTest: says what is set, and makes one call when the key is there', () => {
  const g = load({ bundle: true });
  assert.ok(g.doctorSelfTest().includes('NOT SET'));
  const k = load({ bundle: true, props: { ANTHROPIC_API_KEY: 'x' }, fetch: () => ({ code: 200, body: { stop_reason: 'end_turn',
    content: [{ type: 'text', text: JSON.stringify({ action: 'verdict', probes: [], cause: 'clock_off', tips: ['clock_auto'], confidence: 'high' }) }],
    usage: { input_tokens: 100, output_tokens: 20 } } }) });
  const out = k.doctorSelfTest();
  assert.ok(out.includes('model: ok, verdict clock_off clock_auto'), out);
  assert.strictEqual(k.__fetches.length, 1);
  assert.ok(!k.__sheets.doctor, 'nothing written');
});
