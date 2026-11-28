// A stand-in for the existing project's sync.gs (private, in urtv-reports): its global names only, so the bundle test can show
// that doctor.gs and sync.gs live side by side in one Apps Script project without touching each other's names.
var REPO = 'stand-in', BRANCH = 'main', DIR = 'reports', TZ = 'Asia/Riyadh', MAX_ROWS = 2000, HEADER = 'h', API = 'a';
function syncReports() { return 'sync'; }
function dryRun() { return 'dry'; }
function run_() { return 'run'; }
function reportSheet_() { return 'first sheet'; }
function isoTime_() { return 'iso'; }
function csvRow_() { return 'csv'; }
function ensureNewline_() { return 'nl'; }
function headers_() { return 'headers'; }
function getFile_() { return 'get'; }
function putFile_() { return 'put'; }
