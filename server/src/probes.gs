// The investigation probes on the server side: the model only names a probe id and its parameters; everything is checked
// against contract/probes.json (the same lists the app checks again before running anything). The app's answers are cleaned.

function probeSpec_(id) {
  var l = CONTRACT.probes.probes;
  for (var i = 0; i < l.length; i++) if (l[i].id === id) return l[i];
  return null;
}

// a round's asks, or null when any is outside the lists, repeats an earlier ask, or there are more than max_per_round
function validProbes_(asks, earlier) {
  if (!Array.isArray(asks) || asks.length === 0 || asks.length > CONTRACT.probes.max_per_round) return null;
  var seen = {};
  (earlier || []).forEach(function (a) { seen[canon_(a)] = true; });
  var out = [];
  for (var i = 0; i < asks.length; i++) {
    var a = asks[i];
    if (!a || typeof a !== 'object' || Object.keys(a).length !== 2) return null;
    var spec = probeSpec_(a.id);
    if (!spec || !a.params || typeof a.params !== 'object' || Array.isArray(a.params)) return null;
    var names = Object.keys(spec.params);
    var got = Object.keys(a.params);
    if (got.length !== names.length) return null;
    var clean = { id: a.id, params: {} };
    for (var j = 0; j < names.length; j++) {
      var v = a.params[names[j]];
      if (typeof v !== 'string' || spec.params[names[j]].enum.indexOf(v) < 0) return null;
      clean.params[names[j]] = v;
    }
    var key = canon_(clean);
    if (seen[key]) return null;
    seen[key] = true;
    out.push(clean);
  }
  return out;
}

// machine values only, as the app's Sanitize: token strings, at most 40 items or keys, depth 5
function sanitize_(v, depth) {
  if (v === null || typeof v === 'boolean') return v;
  if (typeof v === 'number') return isFinite(v) ? v : null;
  if (typeof v === 'string') return v.replace(/[^A-Za-z0-9._:,\/+-]/g, '').substring(0, 64);
  if ((depth || 0) >= 5) return null;
  if (Array.isArray(v)) return v.slice(0, 40).map(function (x) { return sanitize_(x, (depth || 0) + 1); });
  if (typeof v === 'object') {
    var out = {};
    Object.keys(v).slice(0, 40).forEach(function (k) {
      var kk = sanitize_(k, 0);
      if (kk) out[kk] = sanitize_(v[k], (depth || 0) + 1);
    });
    return out;
  }
  return null;
}

// the app's results for the asks of this round: only answers to what was asked, cleaned, at most 8 KB
function validResults_(results, asked) {
  if (!Array.isArray(results) || results.length > asked.length) return null;
  var want = {};
  asked.forEach(function (a) { want[canon_(a)] = true; });
  var out = [];
  for (var i = 0; i < results.length; i++) {
    var r = results[i];
    if (!r || typeof r !== 'object') return null;
    var key = canon_({ id: r.id, params: r.params });
    if (!want[key]) return null;
    delete want[key];
    out.push({ id: r.id, params: r.params, ok: r.ok === true, ms: typeof r.ms === 'number' ? Math.round(r.ms) : null, value: sanitize_(r.value, 1) });
  }
  if (canon_(out).length > 8192) return null;
  return out;
}
