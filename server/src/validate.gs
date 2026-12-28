// A small JSON Schema validator: the subset contract/doctor-report-1.schema.json uses (type, const, enum, pattern, minimum,
// maximum, maxItems, properties, required, additionalProperties false, items, anyOf, allOf with if/then, local $ref).
// Returns null when valid, else the first problem's path (never the value, so nothing from the report lands in a log).

function validate_(schema, value) {
  return check_(schema, value, schema, '$', 0);
}

function typeOf_(v) {
  if (v === null) return 'null';
  if (Array.isArray(v)) return 'array';
  if (typeof v === 'number') return Number.isInteger(v) ? 'integer' : 'number';
  return typeof v;
}

function typeOk_(t, v) {
  var a = typeOf_(v);
  if (t === 'number') return a === 'number' || a === 'integer';
  return a === t;
}

function check_(s, v, root, path, depth) {
  if (depth > 40) return path + ': too deep';
  if (s === true || s === undefined) return null;
  if (s.$ref) {
    var parts = s.$ref.replace(/^#\//, '').split('/');
    var t = root;
    for (var i = 0; i < parts.length; i++) t = t[parts[i]];
    return check_(t, v, root, path, depth + 1);
  }
  if (s.type !== undefined) {
    var types = Array.isArray(s.type) ? s.type : [s.type];
    if (!types.some(function (x) { return typeOk_(x, v); })) return path + ': type';
  }
  if (s.const !== undefined && v !== s.const) return path + ': const';
  if (s.enum && s.enum.indexOf(v) < 0) return path + ': enum';
  if (typeof v === 'string' && s.pattern && !new RegExp(s.pattern).test(v)) return path + ': pattern';
  if (typeof v === 'number') {
    if (s.minimum !== undefined && v < s.minimum) return path + ': minimum';
    if (s.maximum !== undefined && v > s.maximum) return path + ': maximum';
  }
  if (Array.isArray(v)) {
    if (s.maxItems !== undefined && v.length > s.maxItems) return path + ': maxItems';
    if (s.items) {
      for (var j = 0; j < v.length; j++) {
        var e = check_(s.items, v[j], root, path + '[' + j + ']', depth + 1);
        if (e) return e;
      }
    }
  }
  if (v !== null && typeof v === 'object' && !Array.isArray(v)) {
    var props = s.properties || {};
    if (s.required) {
      for (var r = 0; r < s.required.length; r++) if (!Object.prototype.hasOwnProperty.call(v, s.required[r])) return path + '.' + s.required[r] + ': required';
    }
    var keys = Object.keys(v);
    for (var k = 0; k < keys.length; k++) {
      if (Object.prototype.hasOwnProperty.call(props, keys[k])) {   // never a name every object has, as «constructor» or «__proto__»
        var pe = check_(props[keys[k]], v[keys[k]], root, path + '.' + keys[k], depth + 1);
        if (pe) return pe;
      } else if (s.additionalProperties === false) return path + '.' + keys[k] + ': not allowed';
    }
  }
  if (s.anyOf) {
    var any = false;
    for (var a = 0; a < s.anyOf.length && !any; a++) any = check_(s.anyOf[a], v, root, path, depth + 1) === null;
    if (!any) return path + ': anyOf';
  }
  if (s.allOf) {
    for (var b = 0; b < s.allOf.length; b++) {
      var sub = s.allOf[b];
      if (sub['if']) {
        if (check_(sub['if'], v, root, path, depth + 1) === null && sub.then) {
          var te = check_(sub.then, v, root, path, depth + 1);
          if (te) return te;
        }
      } else {
        var ae = check_(sub, v, root, path, depth + 1);
        if (ae) return ae;
      }
    }
  }
  return null;
}
