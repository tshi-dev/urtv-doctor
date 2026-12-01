'use strict';
// Doctor 1010: the check after a restart (op=after), before/after UrTV (previous_code), the setup wizard as the cause, UrTV's data
// fallbacks, the performance snapshot, P1's keep marks, K1's noise and the «daily» tab.
const test = require('node:test');
const assert = require('node:assert');
const { load } = require('./load.js');
const { report } = require('./fixture.js');

const INSTALL = '0123456789ABCDEFGHJKMNPQRS';

function rehash(g, r) {
  r.hash = g.reportHash_(r);
  return r;
}

function withAfter(g, r, yes) {
  r.consent.after_restart = yes;
  return rehash(g, r);
}

function look(code, n, took, extra) {
  return Object.assign({
    schema: 'urtv-doctor-after/1', app: { version: '1.0.0', build: 1010 }, install: INSTALL, code, n, tv: { sdk: 30 },
    uptime_s: n === 1 ? 52 : 660, boot_s: n === 1 ? 41 : null,
    home: { default: took === 'none' ? 'sa.urtv.home' : 'com.google.android.tungsten.setupwraith', kind: took === 'none' ? 'ours' : 'wizard',
      candidates: 3, ours_enabled: true, wizard: 'com.google.android.tungsten.setupwraith', wizard_enabled: true, wizard_home: true, launcherx_enabled: false },
    took_over: took, consent: { after_restart: true },
  }, extra || {});
}

const col = (g, row, n) => row[g.COLUMNS_.indexOf(n)];

test('op=after: kept only for a report that said yes, by install and code; two looks, each once', () => {
  const g = load();
  const r = withAfter(g, report(g, { home_cause: 'wizard_still_home', verdicts: { H3: ['WARN', 'wizard_home'] } }), true);
  const a = g.post({ op: 'report', report: r });
  assert.strictEqual(a.ok, true);
  assert.deepStrictEqual(a.tips, ['wizard_off'], 'UrTV is home but the wizard still answers HOME: «إعداد تلفزيوني» turns it off');
  assert.strictEqual(g.post({ op: 'after', after: look('D-0000-0000', 1, 'none') }).error, 'unknown_report');
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 1, 'none', { install: 'ZZZZZZZZZZZZZZZZZZZZZZZZZZ' }) }).error, 'unknown_report');
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 3, 'none') }).error, 'after_schema');
  assert.strictEqual(g.post({ op: 'after', after: Object.assign(look(a.code, 1, 'none'), { serial: 'X' }) }).error, 'after_schema');
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 1, 'none') }).ok, true);
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 1, 'none') }).stored, false, 'the same look is kept once');
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 2, 'wizard', { via: 'job' }) }).ok, true);
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 2, 'wizard', { via: 'shell' }) }).error, 'after_schema');
  const after = g.__sheets.doctor_after.rows;
  assert.strictEqual(after.length, 3);
  assert.strictEqual(after[0].join(','), g.AFTER_COLUMNS_.join(','));
  assert.strictEqual(after[2][g.AFTER_COLUMNS_.indexOf('took_over')], 'wizard');
  assert.strictEqual(after[2][g.AFTER_COLUMNS_.indexOf('maker')], 'TCL');
  assert.strictEqual(after[2][g.AFTER_COLUMNS_.indexOf('via')], 'job', '1010b: what woke the doctor');
  const row = g.__sheets.doctor.rows[1];
  assert.strictEqual(col(g, row, 'after_restart'), 'yes');
  assert.strictEqual(col(g, row, 'after1'), 'none boot 41s');
  assert.strictEqual(col(g, row, 'after2'), 'wizard up 660s');
  const daily = g.__sheets.daily.rows;
  assert.strictEqual(daily[1][g.DAILY_COLUMNS_.indexOf('after_looks')], 2);
  assert.strictEqual(daily[1][g.DAILY_COLUMNS_.indexOf('stayed_home')], 1);
});

test('op=after: refused without the consent in the report', () => {
  const g = load();
  const r = withAfter(g, report(g), false);
  const a = g.post({ op: 'report', report: r });
  assert.strictEqual(g.post({ op: 'after', after: look(a.code, 1, 'none') }).error, 'no_consent');
  const old = report(g, { install: 'ABCDEFGHJKMNPQRS0123456789' });   // a report before 1010: no after_restart at all
  const b = g.post({ op: 'report', report: old });
  assert.strictEqual(g.post({ op: 'after', after: look(b.code, 1, 'none', { install: 'ABCDEFGHJKMNPQRS0123456789' }) }).error, 'no_consent');
  assert.ok(!g.__sheets.doctor_after || g.__sheets.doctor_after.rows.length === 1);
});

test('before and after UrTV, data fallbacks, the performance snapshot and P1 marks land in their columns', () => {
  const g = load();
  const r = report(g);
  r.previous_code = 'D-7K3Q-X9AB';
  const n3 = r.checks.find((c) => c.id === 'N3');
  n3.raw = { hosts: [{ h: 'raw.githubusercontent.com', ok: false, dns_ms: 20, ms: null, fail: 'timeout', http: null }], speed_kbs: null,
    fallbacks: [{ h: 'cdn.jsdelivr.net', ok: true, dns_ms: 12, ms: 300, fail: '', http: 200 }, { h: 'tshi-dev.github.io', ok: false, dns_ms: null, ms: null, fail: 'dns', http: null }],
    data: 'fallback' };
  const p1 = r.checks.find((c) => c.id === 'P1');
  p1.raw = { checked: 93, visible: 20, off_ours: [], off_tv: 2, off_unknown: ['com.netflix.ninja', 'com.zeasn.whaleos.settings'], recognizer: true,
    speech_activity: true, accounts_pkgs_on: true, off_urtv_keep: ['com.netflix.ninja'], off_remote_button: ['com.netflix.ninja'] };
  r.perf = { window_ms: 10012, load_x100_start: 117, load_x100_end: 140, cpu_busy_pct: null, doctor_cpu_pct: 21, mem_total_mb: 1480, mem_avail_mb: 412,
    procs: null, procs_source: 'none', top_mem: null, uptime_s: 7300, urtv_alive: { home: null, saver: null, extras: null } };
  rehash(g, r);
  assert.strictEqual(g.post({ op: 'report', report: r }).ok, true);
  const row = g.__sheets.doctor.rows[1];
  assert.strictEqual(col(g, row, 'previous_code'), 'D-7K3Q-X9AB');
  assert.strictEqual(col(g, row, 'data_host'), 'fallback');
  assert.strictEqual(col(g, row, 'fallbacks_ok'), 'cdn.jsdelivr.net');
  assert.strictEqual(col(g, row, 'off_urtv_keep'), 'com.netflix.ninja');
  assert.strictEqual(col(g, row, 'off_remote_button'), 'com.netflix.ninja');
  assert.strictEqual(col(g, row, 'perf'), 'load 1.17>1.4 doctor cpu 21% mem 412/1480 MB up 2h');
  const bad = JSON.parse(JSON.stringify(r));
  bad.previous_code = 'D-123';
  assert.strictEqual(g.post({ op: 'report', report: rehash(g, bad) }).error, 'schema');
  const top = JSON.parse(JSON.stringify(r));
  top.perf.top_mem = [1, 2, 3, 4, 5, 6].map((i) => ({ pkg: 'other', mb: i }));
  assert.strictEqual(g.post({ op: 'report', report: rehash(g, top) }).error, 'schema', 'at most 5 packages');
});

test('K1: a key nobody pressed (builds before 1010) is noise, never the cause; a lost key is', () => {
  const g = load({ props: { ANTHROPIC_API_KEY: 'test-key-not-real' } });
  const old = report(g, { home_cause: 'ok', verdicts: { H3: ['PASS', 'no_wizard'], N1: ['PASS', 'strong'], K1: ['FAIL', 'missing:back'] } });
  const rules = g.serverRules_(old);
  assert.strictEqual(rules.cause, null);
  assert.strictEqual(rules.explained, true, 'no analysis for noise');
  assert.ok(!JSON.stringify(g.modelView_(old)).includes('missing:back'), 'the model never sees it');
  assert.strictEqual(g.post({ op: 'report', report: old }).analyse, false);
  const lost = report(g, { install: 'ABCDEFGHJKMNPQRS0123456789', home_cause: 'ok', verdicts: { H3: ['PASS', 'no_wizard'], N1: ['PASS', 'strong'], K1: ['FAIL', 'lost:down'] } });
  assert.strictEqual(g.serverRules_(lost).cause, 'remote_keys_missing');
});

test('«daily»: reports, UrTV yes/no, brands and causes per day', () => {
  const g = load();
  g.post({ op: 'report', report: report(g) });
  const sony = report(g, { install: 'ABCDEFGHJKMNPQRS0123456789', home_cause: 'not_installed', verdicts: { H3: ['PASS', 'no_wizard'] } });
  sony.tv.maker = 'Sony';
  sony.urtv = { installed: false, apps: [] };
  g.post({ op: 'report', report: rehash(g, sony) });
  const d = g.__sheets.daily.rows;
  assert.strictEqual(d.length, 2);
  const c = (n) => d[1][g.DAILY_COLUMNS_.indexOf(n)];
  assert.strictEqual(c('reports'), 2);
  assert.strictEqual(c('urtv_yes'), 1);
  assert.strictEqual(c('urtv_no'), 1);
  assert.strictEqual(c('brands'), 'TCL:1 Sony:1');
  assert.strictEqual(c('causes'), 'wizard_owns_home:1 wifi_weak:1');
});

test('an older «doctor» tab gets the new headers after its own, never moved', () => {
  const g = load();
  const old = g.COLUMNS_.slice(0, g.COLUMNS_.indexOf('report_json') + 1);
  g.SpreadsheetApp.getActive().insertSheet('doctor', 1).appendRow(old);
  g.post({ op: 'report', report: report(g) });
  const rows = g.__sheets.doctor.rows;
  assert.deepStrictEqual(rows[0], g.COLUMNS_);
  assert.strictEqual(rows[1].length, g.COLUMNS_.length);
});
