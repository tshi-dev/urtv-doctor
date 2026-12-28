'use strict';
// The phone page (docs/share), a door to urtv.tv/report that keeps the small form for when it cannot be opened: it reads the link a TV shows, sends the very report to our own service only
// after the press, and says honestly what came of it. It is made in the website's repository (tools/door.mjs), where a real browser walks through it.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const { load } = require('./load');
const { report } = require('./fixture');

const root = path.join(__dirname, '..', '..');
const html = fs.readFileSync(path.join(root, 'docs/share/index.html'), 'utf8');
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
const form = scripts.find((x) => x.includes('const TO='));
const door = scripts.find((x) => x.includes('door.png'));
const r = report(load({}));
const link = '#d.' + zlib.deflateRawSync(JSON.stringify(r)).toString('base64url');

async function open(answer, hash = link) {
  const els = {}, sent = [];
  const el = (id) => els[id] || (els[id] = { hidden: false, disabled: false, textContent: '', value: id === '[name=kind]:checked' ? 'problem' : '', focus() {} });
  const none = new Proxy({}, { get() { throw new Error('nothing is kept here'); } });
  const env = {
    document: { documentElement: {}, querySelector: el, querySelectorAll: () => [] }, history: { replaceState() {} }, navigator: { language: 'ar' }, window: {}, addEventListener() {}, scrollTo() {},
    location: { hash, search: '', pathname: '/urtv-doctor/share/', hostname: 'tshi-dev.github.io' }, localStorage: none, sessionStorage: none,
    fetch: async (url, o) => { sent.push({ url, o }); return { status: 200, json: async () => { if (answer instanceof Error) throw answer; return answer; } }; },
  };
  new Function(...Object.keys(env), form)(...Object.values(env));
  return { el, sent, press: async () => { await el('#form').onsubmit({ preventDefault() {} }); return el('#said').textContent; } };
}

test('one address for a check, ours, the same as in the app; nothing of Google', () => {
  assert.ok(form.includes("CHECK='https://c.urtv.tv/d'"));
  assert.ok(!/google/i.test(html));
  const java = path.join(root, 'android/app/src/main/java/sa/urtv/doctor/');
  assert.ok(fs.readFileSync(java + 'Config.java', 'utf8').includes('SERVICE = "https://c.urtv.tv/d"'));
  for (const f of ['Sender.java', 'Net.java']) assert.ok(!/script\.google|googleusercontent/.test(fs.readFileSync(java + f, 'utf8')), f);
});

test('nothing goes before the press; then the very report, and the code the TV shows', async () => {
  const p = await open({ ok: true, code: 'D-0000-0000' });
  assert.strictEqual(p.sent.length, 0);
  assert.strictEqual(p.el('#code').textContent, load({}).shortCode_(r.hash));
  await p.press();
  assert.strictEqual(p.el('#thanks').hidden, false);
  assert.strictEqual(p.sent.length, 1);
  assert.strictEqual(p.sent[0].url, 'https://c.urtv.tv/d');
  assert.deepStrictEqual(JSON.parse(p.sent[0].o.body), { op: 'report', report: r });
});

test('no answer, a flood or a fault: never «saved», and it may be pressed again', async () => {
  for (const a of [new Error('off'), { ok: false, error: 'rate' }, { ok: false, error: 'server' }]) {
    const p = await open(a);
    const said = await p.press();
    assert.match(said, /ما انرسل/);
    assert.doesNotMatch(said, /محفوظ/);
    assert.strictEqual(p.el('#send').disabled, false);
  }
});

test('refused for good: a new check is asked for', async () => {
  for (const e of ['time', 'schema']) {
    const p = await open({ ok: false, error: e });
    assert.match(await p.press(), /افحص تلفزيونك من جديد/);
    assert.strictEqual(p.el('#send').disabled, true);
  }
});

test('a broken link says so', async () => {
  const p = await open({}, '#d.abc');
  assert.strictEqual(p.el('#broken').hidden, false);
});

test('the door hands over with everything behind the #', () => {
  let to = '', img;
  new Function('document', 'location', 'Image', 'window', 'CODE', 'setTimeout', door)({ documentElement: {} }, { replace: (u) => { to = u; } }, function Image() { img = this; }, {}, link, () => {});
  img.onload();
  assert.strictEqual(to, 'https://urtv.tv/report' + link);
});
