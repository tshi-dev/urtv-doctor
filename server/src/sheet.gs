// The «doctor» tab of the reports spreadsheet: one row per report (same install and signature within 7 days are folded into
// one row), with the analysis' verdict and its full probe trail for our triage. Refusals are counted in «doctor_refused».

var COLUMNS_ = ['received', 'seen', 'count', 'code', 'install', 'hash', 'schema', 'doctor_version', 'doctor_build', 'channel',
  'maker', 'model', 'device', 'android', 'sdk', 'urtv_installed', 'home_build', 'home_cause', 'fails', 'warns', 'signature',
  'city', 'rules_cause', 'verdict_cause', 'verdict_tips', 'verdict_confidence', 'verdict_source', 'rounds', 'trail_json',
  'cost_usd', 'report_json'];

function tab_(name, header) {
  var ss = SpreadsheetApp.getActive();
  var sh = ss.getSheetByName(name);
  if (!sh) {
    sh = ss.insertSheet(name, ss.getNumSheets());   // at the end: sync.gs reads the first sheet (the form's responses)
    sh.appendRow(header);
    sh.setFrozenRows(1);
  }
  return sh;
}

function col_(name) { return COLUMNS_.indexOf(name) + 1; }

// the row number holding this value in a column, or 0
function findRow_(sh, colName, value) {
  if (!value) return 0;
  var f = sh.getRange(2, col_(colName), Math.max(1, sh.getLastRow() - 1), 1).createTextFinder(value).matchEntireCell(true).findNext();
  return f ? f.getRow() : 0;
}

function rowValues_(report, rules, now) {
  var home = report.urtv.apps.filter(function (a) { return a.pkg === 'sa.urtv.home'; })[0];
  var fails = report.checks.filter(function (c) { return c.verdict === 'FAIL'; }).map(function (c) { return c.id + ':' + c.why; });
  var warns = report.checks.filter(function (c) { return c.verdict === 'WARN'; }).map(function (c) { return c.id + ':' + c.why; });
  var v = {
    received: now, seen: now, count: 1, code: shortCode_(report.hash), install: report.install, hash: report.hash,
    schema: report.schema, doctor_version: report.app.version, doctor_build: report.app.build, channel: report.app.channel,
    maker: report.tv.maker, model: report.tv.model, device: report.tv.device, android: report.tv.android, sdk: report.tv.sdk,
    urtv_installed: report.urtv.installed, home_build: home ? home.build : '', home_cause: report.home_cause,
    fails: fails.join(' '), warns: warns.join(' '), signature: signature_(report), city: report.city || '',
    rules_cause: rules.cause || '', verdict_cause: '', verdict_tips: '', verdict_confidence: '', verdict_source: '',
    rounds: '', trail_json: '', cost_usd: '', report_json: JSON.stringify(report)
  };
  return COLUMNS_.map(function (c) { return v[c]; });
}

// adds the report, or folds it into the same install's row with the same signature seen in the last 7 days; returns the row
function writeReport_(report, rules) {
  var sh = tab_('doctor', COLUMNS_);
  var now = new Date();
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var last = sh.getLastRow();
    if (last >= 2) {
      var first = Math.max(2, last - 2000);
      var n = last - first + 1;
      var installs = sh.getRange(first, col_('install'), n, 1).getValues();
      var sigs = sh.getRange(first, col_('signature'), n, 1).getValues();
      var seen = sh.getRange(first, col_('seen'), n, 1).getValues();
      var sig = signature_(report);
      for (var i = n - 1; i >= 0; i--) {
        var age = now.getTime() - new Date(seen[i][0]).getTime();
        if (installs[i][0] === report.install && sigs[i][0] === sig && age < 7 * 86400000) {
          var row = first + i;
          var count = parseInt(sh.getRange(row, col_('count')).getValue() || '1', 10);
          sh.getRange(row, col_('seen')).setValue(now);
          sh.getRange(row, col_('count')).setValue(count + 1);
          sh.getRange(row, col_('code')).setValue(shortCode_(report.hash));
          sh.getRange(row, col_('hash')).setValue(report.hash);
          sh.getRange(row, col_('report_json')).setValue(JSON.stringify(report));
          return { row: row, folded: true };
        }
      }
    }
    sh.appendRow(rowValues_(report, rules, now));
    return { row: sh.getLastRow(), folded: false };
  } finally {
    lock.releaseLock();
  }
}

function reportByHash_(hash) {
  var sh = tab_('doctor', COLUMNS_);
  var row = findRow_(sh, 'hash', hash);
  if (!row) return null;
  try { return { row: row, report: JSON.parse(sh.getRange(row, col_('report_json')).getValue()) }; } catch (e) { return null; }
}

function writeVerdict_(hash, verdict, rounds, trail, usd) {
  var sh = tab_('doctor', COLUMNS_);
  var row = findRow_(sh, 'hash', hash);
  if (!row) return;
  sh.getRange(row, col_('verdict_cause')).setValue(verdict.cause || '');
  sh.getRange(row, col_('verdict_tips')).setValue((verdict.tips || []).join(' '));
  sh.getRange(row, col_('verdict_confidence')).setValue(verdict.confidence || '');
  sh.getRange(row, col_('verdict_source')).setValue(verdict.source || '');
  sh.getRange(row, col_('rounds')).setValue(rounds);
  sh.getRange(row, col_('trail_json')).setValue(JSON.stringify(trail).substring(0, 45000));
  sh.getRange(row, col_('cost_usd')).setValue(Math.round(usd * 1e6) / 1e6);
}

function verdictByHash_(hash) {
  var sh = tab_('doctor', COLUMNS_);
  var row = findRow_(sh, 'hash', hash);
  if (!row) return null;
  var cause = sh.getRange(row, col_('verdict_cause')).getValue();
  if (!cause) return null;
  var tips = String(sh.getRange(row, col_('verdict_tips')).getValue() || '');
  return { cause: cause, tips: tips ? tips.split(' ') : [], confidence: sh.getRange(row, col_('verdict_confidence')).getValue(),
    source: sh.getRange(row, col_('verdict_source')).getValue() };
}

// counts a refusal by reason and day; no payload is kept
function countRefusal_(reason) {
  try {
    var sh = tab_('doctor_refused', ['day', 'reason', 'count']);
    var day = riyadhDay_();
    var lock = LockService.getScriptLock();
    lock.waitLock(5000);
    try {
      var last = sh.getLastRow();
      if (last >= 2) {
        var vals = sh.getRange(Math.max(2, last - 200), 1, Math.min(last - 1, 201), 3).getValues();
        for (var i = vals.length - 1; i >= 0; i--) {
          if (String(vals[i][0]) === day && vals[i][1] === reason) {
            sh.getRange(Math.max(2, last - 200) + i, 3).setValue(Number(vals[i][2]) + 1);
            return;
          }
        }
      }
      sh.appendRow(["'" + day, reason, 1]);
    } finally {
      lock.releaseLock();
    }
  } catch (e) { /* counting must never break the answer */ }
}
