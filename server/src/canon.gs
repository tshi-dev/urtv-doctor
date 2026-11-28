// The canonical JSON of a report and its hash: the same rules as the app (sa.urtv.doctor.core.Json, Codes).
// Keys sorted by UTF-16 code units, no spaces, strings escaped only for '"', '\' and characters under 0x20 (as \u00xx),
// whole numbers without a fraction. The hash is SHA-256 of the canonical JSON of everything but "hash".

function canon_(v) {
  if (v === null || v === undefined) return 'null';
  if (typeof v === 'boolean') return v ? 'true' : 'false';
  if (typeof v === 'number') return isFinite(v) ? String(v) : 'null';
  if (typeof v === 'string') return canonStr_(v);
  if (Array.isArray(v)) return '[' + v.map(canon_).join(',') + ']';
  var keys = Object.keys(v).sort();
  var parts = [];
  for (var i = 0; i < keys.length; i++) parts.push(canonStr_(keys[i]) + ':' + canon_(v[keys[i]]));
  return '{' + parts.join(',') + '}';
}

function canonStr_(s) {
  var out = '"';
  for (var i = 0; i < s.length; i++) {
    var c = s.charCodeAt(i);
    var ch = s.charAt(i);
    if (ch === '"' || ch === '\\') out += '\\' + ch;
    else if (c < 0x20) out += '\\u00' + (c < 16 ? '0' : '') + c.toString(16);
    else out += ch;
  }
  return out + '"';
}

function sha256Hex_(text) {
  var bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, text, Utilities.Charset.UTF_8);
  var hex = '';
  for (var i = 0; i < bytes.length; i++) {
    var b = (bytes[i] + 256) % 256;
    hex += (b < 16 ? '0' : '') + b.toString(16);
  }
  return hex;
}

function reportHash_(report) {
  var copy = {};
  Object.keys(report).forEach(function (k) { if (k !== 'hash') copy[k] = report[k]; });
  return sha256Hex_(canon_(copy));
}

var CROCKFORD_ = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';

// «D-XXXX-XXXX» from the first 40 bits of the hash, as the app shows it
function shortCode_(hash) {
  var v = parseInt(hash.substring(0, 10), 16);
  var c = '';
  for (var i = 0; i < 8; i++) {
    c = CROCKFORD_.charAt(v % 32) + c;
    v = Math.floor(v / 32);
  }
  return 'D-' + c.substring(0, 4) + '-' + c.substring(4);
}
