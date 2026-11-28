'use strict';
// The owner's end-to-end check of the deployed endpoint (run by .github/workflows/endpoint-check.yml, whose runner can reach
// script.google.com). Prints an op=report body for ONE made-up report, never a real TV. It is all PASS (nothing to analyse,
// no model call) and marked as a test so the owner can find and delete its row in the «doctor» tab:
//   install 0000000000000000000000TEST, tv.maker "TEST", tv.model "endpoint-check".
// usage: node tools/endpoint_check.js <build> <cert sha-256> > body.json
const { load } = require('../server/test/load.js');
const { report } = require('../server/test/fixture.js');

const build = parseInt(process.argv[2], 10);
const cert = String(process.argv[3] || '').toLowerCase().replace(/:/g, '');
if (!(build > 0) || !/^[0-9a-f]{64}$/.test(cert)) {
  console.error('usage: node tools/endpoint_check.js <build> <cert sha-256>');
  process.exit(2);
}
const g = load({});
const r = report(g, { install: '0000000000000000000000TEST', verdicts: { N1: ['PASS', 'ok'], H3: ['PASS', 'ok'] }, home_cause: 'ok' });
r.app = { version: '1.0.0', build: build, cert: cert, channel: 'doctor-beta' };
r.tv = Object.assign({}, r.tv, { maker: 'TEST', model: 'endpoint-check', device: 'test' });
r.checks.forEach((c) => { if (c.id === 'D1') c.raw = r.tv; });
delete r.hash;
r.hash = g.reportHash_(r);
const bad = g.validate_(g.CONTRACT.schema, r);
if (bad) {
  console.error('the made-up report does not pass the schema: ' + JSON.stringify(bad));
  process.exit(1);
}
process.stdout.write(JSON.stringify({ op: 'report', report: r }));
