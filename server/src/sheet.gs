// The «doctor» tab of the reports spreadsheet: one row per report (same install and signature within 7 days are folded into
// one row), with the analysis' verdict and its full probe trail for our triage. Refusals are counted in «doctor_refused».
// Doctor 1010: the looks after a restart in «doctor_after» (and their took_over in the report's row, after1/after2), and one row
// a day in «daily». New columns are only ever added at the end, so an older sheet keeps its columns and gets the new headers.

var COLUMNS_ = ['received', 'seen', 'count', 'code', 'install', 'hash', 'schema', 'doctor_version', 'doctor_build', 'channel',
  'maker', 'model', 'device', 'android', 'sdk', 'urtv_installed', 'home_build', 'home_cause', 'fails', 'warns', 'signature',
  'city', 'rules_cause', 'verdict_cause', 'verdict_tips', 'verdict_confidence', 'verdict_source', 'rounds', 'trail_json',
  'cost_usd', 'report_json',
  // Doctor 1010
  'previous_code', 'after_restart', 'after1', 'after2', 'data_host', 'fallbacks_ok', 'perf', 'off_urtv_keep', 'off_remote_button'];

var AFTER_COLUMNS_ = ['received', 'install', 'code', 'n', 'doctor_build', 'maker', 'model', 'sdk', 'uptime_s', 'boot_s', 'home_default',
  'home_kind', 'took_over', 'ours_enabled', 'wizard', 'wizard_enabled', 'wizard_home', 'launcherx_enabled', 'after_json', 'via'];

var DAILY_COLUMNS_ = ['day', 'reports', 'urtv_yes', 'urtv_no', 'after_looks', 'stayed_home', 'brands', 'causes'];

function tab_(name, header) {
  var ss = SpreadsheetApp.getActive();
  var sh = ss.getSheetByName(name);
  if (!sh) {
    sh = ss.insertSheet(name, ss.getNumSheets());   // at the end: sync.gs reads the first sheet (the form's responses)
    sh.appendRow(header);
    sh.setFrozenRows(1);
  } else if (sh.getLastColumn && sh.getLastColumn() < header.length) {
    // an older tab: the new columns' names after its last one (the old ones are never moved)
    var have = sh.getLastColumn();
    sh.getRange(1, have + 1, 1, header.length - have).setValues([header.slice(have)]);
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
    rounds: '', trail_json: '', cost_usd: '', report_json: JSON.stringify(report),
    previous_code: report.previous_code || '', after_restart: report.consent.after_restart === true ? 'yes' : report.consent.after_restart === false ? 'no' : '',
    after1: '', after2: ''
  };
  var n3 = checkRaw_(report, 'N3'), p1 = checkRaw_(report, 'P1');
  v.data_host = n3 && n3.data ? n3.data : '';
  v.fallbacks_ok = n3 && n3.fallbacks ? n3.fallbacks.filter(function (h) { return h.ok; }).map(function (h) { return h.h; }).join(' ') : '';
  v.perf = perfLine_(report.perf);
  v.off_urtv_keep = p1 && p1.off_urtv_keep ? p1.off_urtv_keep.join(' ') : '';
  v.off_remote_button = p1 && p1.off_remote_button ? p1.off_remote_button.join(' ') : '';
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

function checkRaw_(report, id) {
  for (var i = 0; i < report.checks.length; i++) if (report.checks[i].id === id) return report.checks[i].raw || null;
  return null;
}

// «load 1.17>1.40 cpu 63% (doctor 20%) mem 412/1480 MB procs 14 up 3h»: one readable line; the full block stays in report_json
function perfLine_(p) {
  if (!p) return '';
  var out = [];
  if (p.load_x100_start !== null || p.load_x100_end !== null) out.push('load ' + (p.load_x100_start === null ? '?' : p.load_x100_start / 100) + '>' + (p.load_x100_end === null ? '?' : p.load_x100_end / 100));
  if (p.cpu_busy_pct !== null) out.push('cpu ' + p.cpu_busy_pct + '%' + (p.doctor_cpu_pct !== null ? ' (doctor ' + p.doctor_cpu_pct + '%)' : ''));
  else if (p.doctor_cpu_pct !== null) out.push('doctor cpu ' + p.doctor_cpu_pct + '%');
  out.push('mem ' + p.mem_avail_mb + '/' + p.mem_total_mb + ' MB');
  if (p.procs !== null) out.push(p.procs_source + ' ' + p.procs);
  if (p.top_mem) out.push('top ' + p.top_mem.map(function (t) { return t.pkg + ':' + t.mb; }).join(','));
  out.push('up ' + Math.round(p.uptime_s / 3600) + 'h');
  var a = p.urtv_alive || {};
  var alive = ['home', 'saver', 'extras'].filter(function (k) { return a[k] === true; });
  if (alive.length) out.push('alive ' + alive.join(','));
  return out.join(' ');
}

// the report's row by its code (the code of the report sent, as the TV shows it) and install, else null
function reportByCode_(code, install) {
  var sh = tab_('doctor', COLUMNS_);
  var last = sh.getLastRow();
  if (last < 2) return null;
  var first = Math.max(2, last - 5000);
  var n = last - first + 1;
  var codes = sh.getRange(first, col_('code'), n, 1).getValues();
  var installs = sh.getRange(first, col_('install'), n, 1).getValues();
  for (var i = n - 1; i >= 0; i--) {
    if (codes[i][0] === code && installs[i][0] === install) {
      try { return { row: first + i, report: JSON.parse(sh.getRange(first + i, col_('report_json')).getValue()) }; } catch (e) { return null; }
    }
  }
  return null;
}

// one look after a restart: a row in «doctor_after», its took_over in the report's row; a repeated n is not kept twice
function writeAfter_(a, found) {
  var sh = tab_('doctor_after', AFTER_COLUMNS_);
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var cell = found.row ? (a.n === 1 ? 'after1' : 'after2') : null;
    if (cell) {
      var was = tab_('doctor', COLUMNS_).getRange(found.row, col_(cell)).getValue();
      if (was) return false;
      tab_('doctor', COLUMNS_).getRange(found.row, col_(cell)).setValue(a.took_over + (a.n === 1 && a.boot_s !== null ? ' boot ' + a.boot_s + 's' : ' up ' + a.uptime_s + 's'));
    }
    var tv = found.report.tv || {};
    var h = a.home;
    var v = { received: new Date(), install: a.install, code: a.code, n: a.n, doctor_build: a.app.build, maker: tv.maker || '', model: tv.model || '',
      sdk: a.tv.sdk, uptime_s: a.uptime_s, boot_s: a.boot_s === null ? '' : a.boot_s, home_default: h['default'] || '', home_kind: h.kind,
      took_over: a.took_over, ours_enabled: h.ours_enabled === null ? '' : h.ours_enabled, wizard: h.wizard || '',
      wizard_enabled: h.wizard_enabled === null ? '' : h.wizard_enabled, wizard_home: h.wizard_home === null ? '' : h.wizard_home,
      launcherx_enabled: h.launcherx_enabled === null ? '' : h.launcherx_enabled, after_json: JSON.stringify(a), via: a.via || '' };
    sh.appendRow(AFTER_COLUMNS_.map(function (c) { return v[c]; }));
  } finally {
    lock.releaseLock();
  }
  countDailyAfter_(a);
  return true;
}

// ------------------------------------------------------------ «daily»: one row a day (Asia/Riyadh)

// adds "key:n" counts in a text like «TCL:3 Sony:1»
function addCount_(text, key) {
  var parts = String(text || '').split(' ').filter(function (s) { return s; });
  var found = false;
  parts = parts.map(function (p) {
    var i = p.lastIndexOf(':');
    if (p.substring(0, i) === key) { found = true; return key + ':' + (parseInt(p.substring(i + 1), 10) + 1); }
    return p;
  });
  if (!found) parts.push(key + ':1');
  return parts.join(' ');
}

function dailyRow_(sh, day) {
  var last = sh.getLastRow();
  if (last >= 2) {
    var vals = sh.getRange(Math.max(2, last - 10), 1, Math.min(last - 1, 11), 1).getValues();
    for (var i = vals.length - 1; i >= 0; i--) if (String(vals[i][0]).replace(/^'/, '') === day) return Math.max(2, last - 10) + i;
  }
  sh.appendRow(["'" + day, 0, 0, 0, 0, 0, '', '']);
  return sh.getLastRow();
}

function dailyCol_(name) { return DAILY_COLUMNS_.indexOf(name) + 1; }

function bump_(sh, row, name, by) {
  var c = sh.getRange(row, dailyCol_(name));
  c.setValue(Number(c.getValue() || 0) + (by === undefined ? 1 : by));
}

// every accepted report: its brand, its cause (the rules' or the HOME cause, else none) and whether UrTV is installed
function countDaily_(report, rules) {
  try {
    var sh = tab_('daily', DAILY_COLUMNS_);
    var lock = LockService.getScriptLock();
    lock.waitLock(5000);
    try {
      var row = dailyRow_(sh, riyadhDay_());
      bump_(sh, row, 'reports');
      bump_(sh, row, report.urtv.installed ? 'urtv_yes' : 'urtv_no');
      var brand = String(report.tv.maker || 'unknown').replace(/[\s:]/g, '_').substring(0, 24);
      sh.getRange(row, dailyCol_('brands')).setValue(addCount_(sh.getRange(row, dailyCol_('brands')).getValue(), brand));
      var cause = rules.cause || (report.home_cause && report.home_cause !== 'ok' ? report.home_cause : 'none');
      sh.getRange(row, dailyCol_('causes')).setValue(addCount_(sh.getRange(row, dailyCol_('causes')).getValue(), cause));
    } finally {
      lock.releaseLock();
    }
  } catch (e) { /* the summary must never break the answer */ }
}

function countDailyAfter_(a) {
  try {
    var sh = tab_('daily', DAILY_COLUMNS_);
    var lock = LockService.getScriptLock();
    lock.waitLock(5000);
    try {
      var row = dailyRow_(sh, riyadhDay_());
      bump_(sh, row, 'after_looks');
      if (a.took_over === 'none') bump_(sh, row, 'stayed_home');
    } finally {
      lock.releaseLock();
    }
  } catch (e) { /* the summary must never break the answer */ }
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
