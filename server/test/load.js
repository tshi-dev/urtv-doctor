// Loads the Apps Script files into one Node context with small fakes of the Apps Script services, for the tests and for
// tools/check_report.js. The fakes keep everything in memory; UrlFetchApp answers from a function the test sets.
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const crypto = require('crypto');

function load(opts) {
  opts = opts || {};
  if (opts.bundle) return loadFiles(opts, [path.join(__dirname, '..', 'dist', 'doctor.gs')].concat(opts.extra || []));
  const dir = path.join(__dirname, '..', 'src');
  return loadFiles(opts, fs.readdirSync(dir).filter((n) => n.endsWith('.gs')).sort().map((n) => path.join(dir, n)));
}

function loadFiles(opts, files) {
  opts = opts || {};
  const props = Object.assign({}, opts.props || {});
  const cache = {};
  const sheets = {};
  const fetches = [];
  const ctx = {
    console,
    Logger: { log: () => {} },
    Utilities: {
      DigestAlgorithm: { SHA_256: 'sha256' },
      Charset: { UTF_8: 'utf8' },
      computeDigest: (alg, text) => Array.from(crypto.createHash('sha256').update(text, 'utf8').digest()).map((b) => (b > 127 ? b - 256 : b)),
      formatDate: (d) => new Date(d.getTime() + 3 * 3600 * 1000).toISOString().substring(0, 10),
    },
    PropertiesService: { getScriptProperties: () => ({ getProperty: (k) => (k in props ? props[k] : null), setProperty: (k, v) => { props[k] = String(v); } }) },
    CacheService: { getScriptCache: () => ({ get: (k) => (k in cache ? cache[k] : null), put: (k, v) => { cache[k] = String(v); } }) },
    LockService: { getScriptLock: () => ({ waitLock: () => {}, releaseLock: () => {} }) },
    ContentService: { MimeType: { JSON: 'json' }, createTextOutput: (t) => ({ text: t, setMimeType() { return this; } }) },
    UrlFetchApp: {
      fetch: (url, o) => {
        fetches.push({ url, options: o, body: JSON.parse(o.payload) });
        const r = (opts.fetch || (() => ({ code: 500, body: '' })))(url, JSON.parse(o.payload), o);
        return { getResponseCode: () => r.code, getContentText: () => (typeof r.body === 'string' ? r.body : JSON.stringify(r.body)) };
      },
    },
    SpreadsheetApp: { getActive: () => fakeSpreadsheet(sheets) },
  };
  vm.createContext(ctx);
  for (const f of files) vm.runInContext(fs.readFileSync(f, 'utf8'), ctx, { filename: path.basename(f) });
  ctx.__props = props;
  ctx.__cache = cache;
  ctx.__sheets = sheets;
  ctx.__fetches = fetches;
  ctx.post = (obj) => JSON.parse(ctx.doPost({ postData: { contents: JSON.stringify(obj) } }).text);
  return ctx;
}

function fakeSpreadsheet(sheets) {
  return {
    getSheetByName: (n) => sheets[n] || null,
    insertSheet: (n, at) => {
      if (at !== Object.keys(sheets).length + 1) throw new Error('a new tab must go at the end, after the form responses');
      return (sheets[n] = fakeSheet());
    },
    getNumSheets: () => Object.keys(sheets).length + 1,
  };
}

function fakeSheet() {
  const rows = [];
  const sh = {
    rows,
    appendRow: (r) => rows.push(r.slice()),
    setFrozenRows: () => {},
    getLastRow: () => rows.length,
    getLastColumn: () => (rows[0] ? rows[0].length : 0),
    getRange: (row, col, nr, nc) => range(rows, row, col, nr || 1, nc || 1),
  };
  return sh;
}

function range(rows, row, col, nr, nc) {
  return {
    getValues: () => {
      const out = [];
      for (let i = 0; i < nr; i++) {
        const r = rows[row - 1 + i] || [];
        const line = [];
        for (let j = 0; j < nc; j++) line.push(r[col - 1 + j] === undefined ? '' : r[col - 1 + j]);
        out.push(line);
      }
      return out;
    },
    getValue: () => (rows[row - 1] || [])[col - 1],
    setValue: (v) => { rows[row - 1][col - 1] = v; },
    setValues: (vals) => { vals.forEach((line, i) => line.forEach((v, j) => { rows[row - 1 + i][col - 1 + j] = v; })); },
    createTextFinder: (value) => ({
      matchEntireCell() { return this; },
      findNext: () => {
        for (let i = 0; i < nr; i++) {
          const r = rows[row - 1 + i];
          if (r && String(r[col - 1]) === String(value)) return { getRow: () => row + i };
        }
        return null;
      },
    }),
  };
}

module.exports = { load };
