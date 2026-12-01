// Layer 2 of «تحليل»: the server's rules (contract/known.json, or the private copy in the Script Property KNOWN_JSON).
// A HOME cause is taken from the report's home_cause; the others match id:VERDICT:why-prefix patterns, in rule_order.

function known_() {
  var raw = prop_('KNOWN_JSON', '');
  if (raw) {
    try {
      var k = JSON.parse(raw);
      if (k && Array.isArray(k.causes) && k.causes.every(function (c) { return /^[a-z_]{2,40}$/.test(c.id); })) return k;
    } catch (e) { /* the public list below */ }
  }
  return CONTRACT.known;
}

function causeIds_() { return known_().causes.map(function (c) { return c.id; }); }

function causeById_(id) {
  var l = known_().causes;
  for (var i = 0; i < l.length; i++) if (l[i].id === id) return l[i];
  return null;
}

function tipIds_() { return CONTRACT.tips.map(function (t) { return t.id; }); }

function classOf_(checkId) {
  for (var i = 0; i < CONTRACT.classes.length; i++) if (CONTRACT.classes[i].checks.indexOf(checkId) >= 0) return CONTRACT.classes[i].id;
  return null;
}

function sigs_(report) {
  return report.checks.filter(function (c) { return c.verdict === 'FAIL' || c.verdict === 'WARN'; })
    .map(function (c) { return c.id + ':' + c.verdict + ':' + c.why; });
}

// known.json's noise (Doctor 1010): signatures that are never a cause nor an unexplained FAIL, e.g. K1:FAIL:missing, which
// doctor builds before 1010 gave a key nobody pressed
function isNoise_(sig) {
  var n = (known_().noise || CONTRACT.known.noise || {}).match || [];
  for (var i = 0; i < n.length; i++) if (sig.indexOf(n[i]) === 0) return true;
  return false;
}

function signature_(report) {
  var s = sigs_(report);
  s.sort();
  return report.home_cause + '|' + s.join(',');
}

// {cause, tips, fixes: {class: version}, explained: every FAIL is covered by a rule}
function serverRules_(report) {
  var k = known_();
  var sigs = sigs_(report).filter(function (s) { return !isNoise_(s); });
  var out = { cause: null, tips: [], fixes: {}, explained: true };
  var hc = report.home_cause;
  var homeProblem = hc && hc !== 'ok' && hc !== 'not_installed' && hc !== 'unknown';
  if (homeProblem) {
    var c = causeById_(hc);
    if (c) {
      out.cause = hc;
      if (c.fixed_in) out.fixes.home = c.fixed_in;
    }
  }
  var covered = {};
  var order = k.rule_order || k.causes.map(function (c) { return c.id; });
  order.forEach(function (id) {
    var c = causeById_(id);
    if (!c || !c.match) return;
    sigs.forEach(function (s) {
      c.match.forEach(function (m) {
        if (s.indexOf(m) === 0) {
          covered[s] = true;
          if (!out.cause) out.cause = id;
          if (c.fixed_in) out.fixes[classOf_(s.split(':')[0])] = c.fixed_in;
        }
      });
    });
  });
  if (out.cause) {
    var cc = causeById_(out.cause);
    out.tips = (cc && cc.tips ? cc.tips : []).filter(function (t) { return tipIds_().indexOf(t) >= 0; }).slice(0, 2);
  }
  sigs.forEach(function (s) { if (s.indexOf(':FAIL:') > 0 && !covered[s]) out.explained = false; });
  if (hc === 'unknown' || hc === 'unknown_own_home') out.explained = false;
  return out;
}
