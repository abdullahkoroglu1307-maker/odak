/**
 * Odak · Birlikte sunucusu
 * Abdullah ve Cemre'nin telefonları bu adrese bağlanır: sohbet, ortak odak odası,
 * sorular, ortak hedef ve günlük programlar burada tutulur.
 *
 * Kurulum / güncelleme:
 * 1. script.google.com'daki Odak projesini aç (yoksa Yeni proje), her şeyi silip bu dosyayı yapıştır.
 * 2. ODA_KODU'nu sadece ikisinin bileceği bir kelimeyle değiştir.
 * 3. İlk kurulum: Dağıt > Yeni dağıtım > Web uygulaması, "Ben" olarak çalıştır, erişim "Herkes".
 *    Güncelleme: Dağıt > Dağıtımları yönet > kalem simgesi > Sürüm: Yeni sürüm > Dağıt (adres değişmez).
 * 4. İlk çalıştırmada Google izin isterse onayla (mesajları bir tabloda tutmak için).
 */
const ODA_KODU = 'BURAYI-DEGISTIR';

const KEEP_DAYS = 30;
const MAX_MSGS = 300;

function doGet() {
  return ContentService.createTextOutput('Odak birlikte sunucusu çalışıyor.');
}

function doPost(e) {
  let body;
  try { body = JSON.parse(e.postData.contents); } catch (err) { return json({ ok: false, error: 'bad-json' }); }
  if (!body || body.key !== ODA_KODU) return json({ ok: false, error: 'bad-key' });
  const me = String(body.me || '');

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const props = PropertiesService.getScriptProperties();
    if (body.act === 'img') return json({ ok: true, img: questionImage(body.id) });

    const ops = body.ops || [];
    for (const op of ops) apply(props, op, me);
    if (ops.length) prune(props);

    const all = props.getProperties();
    const state = {};
    for (const k in all) {
      if (k === 'SHEET_ID' || k === 'SEQ') continue;
      try { state[k] = JSON.parse(all[k]); } catch (err) {}
    }
    return json({
      ok: true,
      now: Date.now(),
      state: state,
      msgs: messagesSince(Number(body.since || 0)),
      qs: questions()
    });
  } finally {
    lock.releaseLock();
  }
}

function apply(props, op, me) {
  if (!op || !op.t) return;
  if (op.t === 'set' && op.k) {
    props.setProperty(op.k, JSON.stringify({ y: op.y || 's', v: String(op.v) }));
  } else if (op.t === 'add' && op.k) {
    const cur = read(props, op.k);
    const n = (cur ? Number(cur.v) : 0) + Number(op.v || 0);
    props.setProperty(op.k, JSON.stringify({ y: op.y || 'l', v: String(n) }));
  } else if (op.t === 'msg') {
    addMessage(me, op.kind || 'text', String(op.text || '').slice(0, 2000));
  } else if (op.t === 'q_add') {
    const id = nextId();
    sheet('sorular').appendRow([id, Date.now(), me, op.subj || '', String(op.text || '').slice(0, 2000), String(op.img || ''), op.correct || '', '', '']);
    addMessage(me, 'system', 'yeni soru gönderdi (' + (op.subj || 'soru') + ')');
  } else if (op.t === 'q_ans') {
    const sh = sheet('sorular');
    const rows = sh.getDataRange().getValues();
    for (let i = 1; i < rows.length; i++) {
      if (String(rows[i][0]) === String(op.id) && !rows[i][7]) {
        sh.getRange(i + 1, 8, 1, 2).setValues([[op.answer, Date.now()]]);
        const ok = String(rows[i][6]) === String(op.answer);
        addMessage(me, 'system', 'soruyu ' + (ok ? 'doğru' : 'yanlış') + ' cevapladı (' + rows[i][3] + ')');
        break;
      }
    }
  }
}

function read(props, k) {
  const s = props.getProperty(k);
  if (!s) return null;
  try { return JSON.parse(s); } catch (err) { return null; }
}

function prune(props) {
  const limit = new Date(Date.now() - KEEP_DAYS * 86400000).toISOString().slice(0, 10);
  for (const k of props.getKeys()) {
    const m = k.match(/_(\d{4}-\d{2}-\d{2})$/);
    if (m && m[1] < limit) props.deleteProperty(k);
  }
}

// ---------- Tablo ----------

function book() {
  const props = PropertiesService.getScriptProperties();
  let id = props.getProperty('SHEET_ID');
  if (id) {
    try { return SpreadsheetApp.openById(id); } catch (err) {}
  }
  const ss = SpreadsheetApp.create('Odak birlikte');
  ss.getSheets()[0].setName('mesajlar').appendRow(['id', 'zaman', 'kim', 'tur', 'metin']);
  ss.insertSheet('sorular').appendRow(['id', 'zaman', 'kim', 'ders', 'metin', 'resim', 'dogru', 'cevap', 'cevapZamani']);
  props.setProperty('SHEET_ID', ss.getId());
  return ss;
}

function sheet(name) {
  return book().getSheetByName(name);
}

function nextId() {
  const props = PropertiesService.getScriptProperties();
  const n = Number(props.getProperty('SEQ') || '0') + 1;
  props.setProperty('SEQ', String(n));
  return n;
}

function addMessage(me, kind, text) {
  if (!text) return;
  const sh = sheet('mesajlar');
  sh.appendRow([nextId(), Date.now(), me, kind, text]);
  const extra = sh.getLastRow() - 1 - 2000;
  if (extra > 0) sh.deleteRows(2, extra);
}

function messagesSince(since) {
  const rows = sheet('mesajlar').getDataRange().getValues();
  const out = [];
  for (let i = Math.max(1, rows.length - MAX_MSGS); i < rows.length; i++) {
    const r = rows[i];
    if (Number(r[0]) > since) out.push({ id: Number(r[0]), ts: Number(r[1]), from: r[2], kind: r[3], text: String(r[4]) });
  }
  return out;
}

function questions() {
  const rows = sheet('sorular').getDataRange().getValues();
  const out = [];
  for (let i = Math.max(1, rows.length - 80); i < rows.length; i++) {
    const r = rows[i];
    out.push({
      id: Number(r[0]), ts: Number(r[1]), from: r[2], subj: r[3], text: String(r[4]),
      img: String(r[5]).length > 0, correct: r[6], answer: r[7], ats: Number(r[8] || 0)
    });
  }
  return out;
}

function questionImage(id) {
  const rows = sheet('sorular').getDataRange().getValues();
  for (let i = 1; i < rows.length; i++) if (String(rows[i][0]) === String(id)) return String(rows[i][5]);
  return '';
}

function json(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
