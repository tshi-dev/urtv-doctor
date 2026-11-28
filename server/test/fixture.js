'use strict';
// A made-up report (never a real row): a TV whose setup wizard answers Home, and a weak Wi-Fi.
const IDS = ['D1', 'D2', 'D3', 'H1', 'H2', 'H3', 'H4', 'H5', 'H6', 'H7', 'H8', 'S1', 'S2', 'S3', 'S4', 'S5', 'S6', 'S7', 'S8',
  'K1', 'K2', 'K3', 'K4', 'K5', 'N1', 'N2', 'N3', 'T1', 'Q1', 'A1', 'P1', 'V1', 'U1', 'C1'];

function report(g, opts) {
  opts = opts || {};
  const tv = { maker: 'TCL', model: 'Smart-TV-Pro', device: 'g08', android: '11', sdk: 30, build_id: 'RTT2.1', patch: '2025-01-05', leanback: true, google_tv: true };
  const verdicts = Object.assign({ N1: ['WARN', 'weak_signal'], H3: ['WARN', 'wizard_home'] }, opts.verdicts || {});
  const raws = {
    D1: tv,
    N1: { transport: 'wifi', validated: true, rssi: -71 },
    S8: { animator: 1, transition: 0.5, window: 1 },
    H3: { wizard: 'com.google.android.tungsten.setupwraith', wizard_enabled: true, wizard_home: true, provisioned: 1, setup_complete: 1, cast_device: false },
  };
  const r = {
    schema: 'urtv-doctor/1',
    app: { version: '1.0.0', build: 7, cert: 'a'.repeat(64), channel: 'doctor-beta' },
    install: opts.install || '0123456789ABCDEFGHJKMNPQRS',
    time: { net: new Date().toISOString().substring(0, 19) + 'Z', source: 'date-header', offset_s: 2 },
    tv,
    urtv: { installed: true, apps: [{ pkg: 'sa.urtv.home', version: '4.4.0', build: 517, enabled: true, ours: true }] },
    checks: IDS.map((id) => ({ id, verdict: (verdicts[id] || ['PASS'])[0], why: (verdicts[id] || ['PASS', 'ok'])[1], raw: raws[id] || null })),
    home_cause: opts.home_cause || 'wizard_owns_home',
    consent: { send: opts.send !== false, city: false },
  };
  r.hash = g.reportHash_(r);
  return r;
}

module.exports = { report };
