/**
 * Odak eşitleme sunucusu.
 * Telefon ve bilgisayar bu adrese dakikada bir bağlanır, bakiye, program ve ödevleri ortak tutar.
 *
 * Kurulum:
 * 1. script.google.com > Yeni proje, bu dosyanın tamamını yapıştır.
 * 2. Aşağıdaki AILE_KODU'nu sadece senin bileceğin bir kelimeyle değiştir.
 * 3. Dağıt > Yeni dağıtım > Tür: Web uygulaması.
 *    Şu kullanıcı olarak çalıştır: Ben. Erişimi olanlar: Herkes.
 * 4. Çıkan "/exec" ile biten adresi telefona ve bilgisayara gir.
 */
const AILE_KODU = 'BURAYI-DEGISTIR';

const MAX_LOG = 80;
const KEEP_DAYS = 30;

function doGet() {
  return ContentService.createTextOutput('Odak sunucusu çalışıyor.');
}

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return json({ ok: false, error: 'bad-json' });
  }
  if (!body || body.key !== AILE_KODU) return json({ ok: false, error: 'bad-key' });

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const props = PropertiesService.getScriptProperties();
    const ops = body.ops || [];
    for (const op of ops) apply(props, op);
    if (ops.length) prune(props);
    const all = props.getProperties();
    const state = {};
    for (const k in all) {
      try { state[k] = JSON.parse(all[k]); } catch (err) {}
    }
    return json({ ok: true, now: Date.now(), state: state });
  } finally {
    lock.releaseLock();
  }
}

function apply(props, op) {
  if (!op || !op.t) return;
  if (op.t === 'set' && op.k) {
    props.setProperty(op.k, JSON.stringify({ y: op.y || 's', v: String(op.v) }));
  } else if (op.t === 'add' && op.k) {
    const cur = read(props, op.k);
    const n = (cur ? Number(cur.v) : 0) + Number(op.v || 0);
    props.setProperty(op.k, JSON.stringify({ y: op.y || 'l', v: String(n) }));
  } else if (op.t === 'log' && op.v) {
    const cur = read(props, 'log');
    let arr = [];
    try { arr = cur ? JSON.parse(cur.v) : []; } catch (err) { arr = []; }
    arr.unshift(op.v);
    arr = arr.slice(0, MAX_LOG);
    props.setProperty('log', JSON.stringify({ y: 's', v: JSON.stringify(arr) }));
  }
}

function read(props, k) {
  const s = props.getProperty(k);
  if (!s) return null;
  try { return JSON.parse(s); } catch (err) { return null; }
}

function prune(props) {
  const limit = new Date(Date.now() - KEEP_DAYS * 86400000).toISOString().slice(0, 10);
  const keys = props.getKeys();
  for (const k of keys) {
    const m = k.match(/^(day|esc|ilr)_(\d{4}-\d{2}-\d{2})$/);
    if (m && m[2] < limit) props.deleteProperty(k);
  }
}

function json(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
