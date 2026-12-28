'use strict';
// The phone page (docs/share): it reads the link a TV shows, sends the same report to our own service only after the press, and says honestly what came of it.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const { load } = require('./load');
const { report } = require('./fixture');

const root = path.join(__dirname, '..', '..');
const html = fs.readFileSync(path.join(root, 'docs/share/index.html'), 'utf8');
const script = html.slice(html.indexOf('<script>') + 8, html.lastIndexOf('</script>'));
const r = report(load({}));

async function open(answer, hash) {
  const els = {}, sent = [];
  const el = (id) => els[id] || (els[id] = { id, hidden: id === 'send', textContent: '' });
  const link = hash === undefined ? '#d.' + zlib.deflateRawSync(JSON.stringify(r)).toString('base64url') : hash;
  const fetch = async (url, o) => { sent.push({ url, o }); return { json: async () => { if (answer instanceof Error) throw answer; return answer; } }; };
  new Function('document', 'location', 'fetch', script)({ getElementById: el }, { hash: link }, fetch);
  for (let i = 0; i < 50 && !els.code && !(els.state && els.state.textContent); i++) await new Promise((f) => setTimeout(f, 5));
  await new Promise((f) => setTimeout(f, 20));
  return { els, sent, press: async () => { await el('send').onclick(); return el('state').textContent; } };
}

test('one address, ours, the same as in the app; nothing of Google', () => {
  assert.deepStrictEqual(script.match(/https?:\/\/[^'"]+/g), ['https://c.urtv.tv/d']);
  const java = path.join(root, 'android/app/src/main/java/sa/urtv/doctor/');
  assert.ok(fs.readFileSync(java + 'Config.java', 'utf8').includes('SERVICE = "https://c.urtv.tv/d"'));
  for (const f of ['Sender.java', 'Net.java']) assert.ok(!/script\.google|googleusercontent/.test(fs.readFileSync(java + f, 'utf8')), f);
});

test('nothing goes before the press; then the very report', async () => {
  const p = await open({ ok: true, code: 'D-0000-0000' });
  assert.strictEqual(p.sent.length, 0);
  assert.match(p.els.code.textContent, /^D-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}$/);
  assert.match(await p.press(), /^وصل التقرير/);
  assert.strictEqual(p.sent.length, 1);
  assert.deepStrictEqual(JSON.parse(p.sent[0].o.body), { op: 'report', report: r });
});

test('no answer, a flood or a fault: it may be pressed again', async () => {
  for (const a of [new Error('off'), { ok: false, error: 'rate' }, { ok: false, error: 'server' }]) {
    const p = await open(a);
    assert.match(await p.press(), /جرّب بعد شوي/);
    assert.strictEqual(p.els.send.disabled, false);
  }
});

test('refused for good: a new check is asked for, never «arrived»', async () => {
  for (const e of ['time', 'schema']) {
    const p = await open({ ok: false, error: e });
    assert.match(await p.press(), /افحص التلفزيون من جديد/);
    assert.strictEqual(p.els.send.disabled, true);
  }
});

test('a link without a report', async () => {
  assert.match((await open({}, '')).els.state.textContent, /الرابط ناقص/);
});
