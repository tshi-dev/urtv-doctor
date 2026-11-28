// Script Properties, rate limits (CacheService, 6 h windows) and the analysis provider's daily cost cap.
// Apps Script does not give the script the sender's IP address; none is read or stored.

function prop_(name, def) {
  var v = PropertiesService.getScriptProperties().getProperty(name);
  return v === null || v === undefined || v === '' ? def : v;
}

function numProp_(name, def) {
  var v = parseFloat(prop_(name, ''));
  return isFinite(v) ? v : def;
}

var SIX_HOURS_ = 6 * 3600;

// counts one more in a 6-hour window; false when the limit is already reached (the count is then not raised)
function rateOk_(key, limit) {
  var cache = CacheService.getScriptCache();
  var lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    var n = parseInt(cache.get(key) || '0', 10);
    if (n >= limit) return false;
    cache.put(key, String(n + 1), SIX_HOURS_);
    return true;
  } finally {
    lock.releaseLock();
  }
}

function riyadhDay_() { return Utilities.formatDate(new Date(), 'Asia/Riyadh', 'yyyy-MM-dd'); }

function spentToday_() { return parseFloat(PropertiesService.getScriptProperties().getProperty('ai_usd_' + riyadhDay_()) || '0'); }

// whether one more call fits under AI_DAILY_USD (default 1), keeping room for one call's worst case
function budgetOk_() {
  return spentToday_() + 0.01 <= numProp_('AI_DAILY_USD', 1);
}

function addSpend_(usd) {
  if (!usd) return;
  var lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    var p = PropertiesService.getScriptProperties();
    var k = 'ai_usd_' + riyadhDay_();
    p.setProperty(k, String(parseFloat(p.getProperty(k) || '0') + usd));
  } finally {
    lock.releaseLock();
  }
}

function cacheGetJson_(key) {
  var v = CacheService.getScriptCache().get(key);
  if (!v) return null;
  try { return JSON.parse(v); } catch (e) { return null; }
}

function cachePutJson_(key, obj, seconds) {
  var s = JSON.stringify(obj);
  if (s.length < 95000) CacheService.getScriptCache().put(key, s, seconds || SIX_HOURS_);
}
