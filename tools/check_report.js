#!/usr/bin/env node
// Checks one report (a file of urtv-doctor/1 JSON) the way the endpoint does: the schema, the hash and the short code.
// Used by the emulator CI on the reports the app writes to logcat. Prints a one-line summary; exits 1 on any problem.
'use strict';
const fs = require('fs');
const { load } = require('../server/test/load.js');

const g = load();
const report = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'));
const bad = g.validate_(g.CONTRACT.schema, report);
if (bad) { console.error('schema: ' + bad); process.exit(1); }
const h = g.reportHash_(report);
if (h !== report.hash) { console.error('hash differs: ' + h + ' vs ' + report.hash); process.exit(1); }
const v = {};
report.checks.forEach((c) => { v[c.verdict] = (v[c.verdict] || 0) + 1; });
console.log('ok ' + g.shortCode_(report.hash) + ' sdk ' + report.tv.sdk + ' checks ' + report.checks.length + ' ' + JSON.stringify(v) + ' home ' + report.home_cause);
