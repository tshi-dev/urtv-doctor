// «فحص تلفزيونك»'s endpoint (docs/PROTOCOL.md). A web app: Execute as Me, Who has access Anyone (docs/SETUP.md).
// op=report     validate, fold, write the «doctor» tab; answer the code and the server rules' fixes and tips
// op=analyse    the investigation loop: up to 3 rounds of read-only probes, then a verdict from known.json ids or "unknown"
// op=analysis   a verdict decided after the TV stopped waiting
// op=after      Doctor 1010: one look after a restart (urtv-doctor-after/1), linked to its report by install and code

var MAX_BODY_ = 32 * 1024;

function doGet() { return json_({ ok: true, service: 'urtv-doctor', schema: 'urtv-doctor/1' }); }

function doPost(e) {
  var body = e && e.postData ? e.postData.contents : '';
  if (!body || body.length > MAX_BODY_ * 2) return refuse_('size');
  var req;
  try { req = JSON.parse(body); } catch (x) { return refuse_('json'); }
  if (!req || typeof req !== 'object') return refuse_('json');
  try {
    if (req.op === 'report') return json_(opReport_(req, body.length));
    if (req.op === 'analyse') return json_(opAnalyse_(req));
    if (req.op === 'analysis') return json_(opAnalysis_(req));
    if (req.op === 'after') return json_(opAfter_(req, body.length));
  } catch (err) {
    countRefusal_('error');
    return json_({ ok: false, error: 'server' });
  }
  return refuse_('op');
}

function json_(o) { return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON); }

function refuse_(reason) {
  countRefusal_(reason);
  return json_({ ok: false, error: reason });
}

function fail_(reason) {
  countRefusal_(reason);
  return { ok: false, error: reason };
}

// ------------------------------------------------------------ op=report

function opReport_(req, size) {
  var r = req.report;
  if (!r || typeof r !== 'object') return fail_('no_report');
  if (canon_(r).length > MAX_BODY_ || size > MAX_BODY_ + 64) return fail_('size');
  var accept = prop_('ACCEPT_SCHEMAS', 'urtv-doctor/1').split(',');
  if (accept.indexOf(r.schema) < 0) return fail_('schema_version');
  var bad = validate_(CONTRACT.schema, r);
  if (bad) return fail_('schema');
  if (r.app.build < numProp_('MIN_DOCTOR_BUILD', 0)) return fail_('old_build');
  var certs = prop_('DOCTOR_CERT', '');
  if (certs && certs.toLowerCase().split(',').map(function (s) { return s.trim(); }).indexOf(r.app.cert) < 0) return fail_('cert');
  if (reportHash_(r) !== r.hash) return fail_('hash');
  if (r.time.net) {
    var age = Math.abs(Date.now() - Date.parse(r.time.net));
    if (!(age <= 48 * 3600 * 1000)) return fail_('time');
  }
  if (!r.consent.send) return fail_('no_consent');
  if (!rateOk_('rep_all', numProp_('RATE_ALL_6H', 1000))) return fail_('rate_all');
  if (!rateOk_('rep_' + r.install, numProp_('RATE_INSTALL_6H', 4))) return fail_('rate_install');
  var rules = serverRules_(r);
  writeReport_(r, rules);
  countDaily_(r, rules);
  cachePutJson_('rep_' + r.hash, r);
  var analyse = !rules.explained && modelOn_();
  // to the TV: ids only (tip ids from the catalogue, fix ids); the cause stays in the sheet
  return { ok: true, code: shortCode_(r.hash), tips: rules.tips, fixes: rules.fixes, analyse: analyse };
}

function modelOn_() { return prop_('ANALYSIS', 'on') !== 'off' && !!prop_('ANTHROPIC_API_KEY', ''); }

// ------------------------------------------------------------ op=analyse: the investigation loop

function sessionKey_(install, hash) { return 'an_' + install + '_' + String(hash).substring(0, 32); }

function opAnalyse_(req) {
  if (typeof req.install !== 'string' || !/^[0-9A-HJKMNP-TV-Z]{26}$/.test(req.install)) return fail_('install');
  if (typeof req.hash !== 'string' || !/^[0-9a-f]{64}$/.test(req.hash)) return fail_('hash');
  var round = req.round;
  if (typeof round !== 'number' || round < 0 || round > CONTRACT.probes.max_rounds) return fail_('round');
  var key = sessionKey_(req.install, req.hash);
  var done = cacheGetJson_('verdict_' + req.hash);
  if (done) return done;
  var s = cacheGetJson_(key);
  if (round === 0) {
    if (s) return s.last || { ok: true, status: 'later' };
    var report = cacheGetJson_('rep_' + req.hash);
    if (!report) {
      var found = reportByHash_(req.hash);
      report = found ? found.report : null;
    }
    if (!report || report.install !== req.install) return fail_('unknown_report');
    var rules = serverRules_(report);
    if (rules.explained || !modelOn_()) return finish_(req.hash, key, null, rulesVerdict_(rules, 'rules'), 0, [], 0);
    if (!rateOk_('an_' + req.install, numProp_('ANALYSES_INSTALL_6H', 3))) return finish_(req.hash, key, null, rulesVerdict_(rules, 'rules_rate'), 0, [], 0);
    s = { round: 0, asked: [], allAsked: [], trail: [], usd: 0, started: Date.now(), rules: rules,
      messages: [{ role: 'user', content: 'The report:\n' + JSON.stringify(modelView_(report)) }] };
  } else {
    if (!s || s.round !== round) return fail_('round');
    if (req.stop) {
      s.trail.push({ round: round, stop: String(req.stop).substring(0, 16) });
      return finish_(req.hash, key, s, rulesVerdict_(s.rules, 'stopped'), round, s.trail, s.usd);
    }
    var results = validResults_(req.results, s.asked);
    if (!results) return fail_('results');
    s.trail.push({ round: round, asked: s.asked, results: results });
    s.messages.push({ role: 'user', content: 'Probe results, round ' + round + ':\n' + JSON.stringify(results) });
  }
  if (Date.now() - s.started > 5 * 60 * 1000) return finish_(req.hash, key, s, rulesVerdict_(s.rules, 'timeout'), round, s.trail, s.usd);
  if (!budgetOk_()) return finish_(req.hash, key, s, rulesVerdict_(s.rules, 'rules_cap'), round, s.trail, s.usd);
  var last = round >= CONTRACT.probes.max_rounds;
  var call = callModel_(s.messages, last);
  addSpend_(call.usd || 0);
  s.usd += call.usd || 0;
  if (!call.ok) {
    s.trail.push({ round: round, error: call.error });
    return finish_(req.hash, key, s, rulesVerdict_(s.rules, 'model_' + call.error), round, s.trail, s.usd);
  }
  var out = checkOutput_(call.output, s.allAsked, last);
  if (!out) {
    s.trail.push({ round: round, error: 'invalid_output' });
    return finish_(req.hash, key, s, rulesVerdict_(s.rules, 'model_invalid'), round, s.trail, s.usd);
  }
  s.messages.push({ role: 'assistant', content: call.content });
  if (out.action === 'probe') {
    s.round = round + 1;
    s.asked = out.probes;
    s.allAsked = s.allAsked.concat(out.probes);
    s.last = { ok: true, status: 'probe', round: s.round, probes: out.probes };
    cachePutJson_(key, s);
    return s.last;
  }
  out.source = 'model';
  s.trail.push({ round: round, verdict: out });
  return finish_(req.hash, key, s, out, round, s.trail, s.usd);
}

function rulesVerdict_(rules, source) {
  return { cause: rules.cause || 'unknown', tips: rules.tips || [], confidence: rules.cause ? 'medium' : 'low', source: source };
}

function finish_(hash, key, s, verdict, rounds, trail, usd) {
  // to the TV: only catalogue tip ids, which the app turns into its own words; cause and confidence stay in the sheet
  var answer = { ok: true, status: 'done', tips: tipsOnly_(verdict.tips) };
  writeVerdict_(hash, verdict, rounds, trail, usd || 0);
  cachePutJson_('verdict_' + hash, answer);
  if (s) {
    s.last = answer;
    cachePutJson_(key, s);
  }
  return answer;
}

// ------------------------------------------------------------ op=after (Doctor 1010): «does it stay home after a restart?»

// a look is kept only when its report is in the sheet for the same install, and that report said yes to the check after a
// restart; at most 2 per install (n 1 and 2), each once
function opAfter_(req, size) {
  var a = req.after;
  if (!a || typeof a !== 'object') return fail_('no_after');
  if (size > 8 * 1024 || canon_(a).length > 8 * 1024) return fail_('size');
  if (validate_(CONTRACT.after, a)) return fail_('after_schema');
  if (a.app.build < numProp_('MIN_DOCTOR_BUILD', 0)) return fail_('old_build');
  if (!rateOk_('after_' + a.install, 4)) return fail_('rate_after');
  var found = reportByCode_(a.code, a.install);
  if (!found) return fail_('unknown_report');
  if (!found.report.consent || found.report.consent.after_restart !== true) return fail_('no_consent');
  var stored = writeAfter_(a, found);
  return { ok: true, stored: stored };
}

// ------------------------------------------------------------ op=analysis

function opAnalysis_(req) {
  if (typeof req.hash !== 'string' || !/^[0-9a-f]{64}$/.test(req.hash)) return fail_('hash');
  var c = cacheGetJson_('verdict_' + req.hash);
  if (c) return c;
  var v = verdictByHash_(req.hash);
  if (!v) return { ok: true, status: 'later' };
  return { ok: true, status: 'done', tips: tipsOnly_(v.tips) };
}

// the only thing from an analysis that reaches the TV: known tip ids, each once, at most three
function tipsOnly_(tips) {
  return (Array.isArray(tips) ? tips : []).filter(function (t, i, a) {
    return typeof t === 'string' && tipIds_().indexOf(t) >= 0 && a.indexOf(t) === i;
  }).slice(0, 3);
}

// ------------------------------------------------------------ the owner's check, run from the editor (doctorSelfTest)

// one model call on a made-up report (never a real row); writes nothing to the sheet; logs what it found
function selfTest_() {
  var lines = [];
  lines.push('ANTHROPIC_API_KEY: ' + (prop_('ANTHROPIC_API_KEY', '') ? 'set' : 'NOT SET (the analysis stays off, rules only)'));
  lines.push('AI_DAILY_USD: ' + numProp_('AI_DAILY_USD', 1) + ', spent today: ' + spentToday_().toFixed(4));
  lines.push('DOCTOR_CERT: ' + (prop_('DOCTOR_CERT', '') ? 'set' : 'empty (any signer accepted, fine for debug builds)'));
  var made = { tv: { maker: 'Demo', model: 'TV', device: 'demo', android: '11', sdk: 30, build_id: 'x', patch: '', leanback: true, google_tv: true },
    urtv_installed: true, urtv_apps: [], home_cause: 'ok',
    checks: [{ id: 'T1', verdict: 'FAIL', why: 'clock_off', raw: { offset_s: 3600, auto_time: 0, auto_zone: 1, zone_same: null } }] };
  if (prop_('ANTHROPIC_API_KEY', '')) {
    var call = callModel_([{ role: 'user', content: 'The report:\n' + JSON.stringify(made) }], true);
    addSpend_(call.usd || 0);
    if (call.ok) {
      var out = checkOutput_(call.output, [], true);
      lines.push('model: ok, verdict ' + (out ? out.cause + ' ' + out.tips.join(',') : 'unusable') + ', cost $' + (call.usd || 0).toFixed(5));
    } else {
      lines.push('model: FAILED (' + call.error + ')');
    }
  }
  var text = lines.join('\n');
  Logger.log(text);
  return text;
}
