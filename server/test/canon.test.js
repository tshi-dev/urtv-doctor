'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { load } = require('./load.js');

test('the hash vector agrees with the app (CoreTest.hashVector)', () => {
  const g = load();
  const r = { schema: 'urtv-doctor/1', n: 3, f: 0.25, s: 'سلام', l: [1, 'x'], hash: 'ignored' };
  assert.strictEqual(g.canon_({ f: 0.25, l: [1, 'x'], n: 3, s: 'سلام', schema: 'urtv-doctor/1' }), '{"f":0.25,"l":[1,"x"],"n":3,"s":"سلام","schema":"urtv-doctor/1"}');
  const want = fs.readFileSync(path.join(__dirname, '../../contract/fixtures/hash-vector.txt'), 'utf8').trim();
  assert.strictEqual(g.reportHash_(r), want);
});

test('escapes as the app does', () => {
  const g = load();
  assert.strictEqual(g.canon_({ a: 'q"\\\n', b: [true, null, 1] }), '{"a":"q\\"\\\\\\u000a","b":[true,null,1]}');
});

test('short code', () => {
  const g = load();
  assert.strictEqual(g.shortCode_('0000000000'), 'D-0000-0000');
  assert.strictEqual(g.shortCode_('ffffffffff'), 'D-ZZZZ-ZZZZ');
});
