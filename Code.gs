// 📮 התיבה של משמרת הקודש – מעבירה את היומן מהמחשבים לטלפון.
// כל מה שעובר כאן מוצפן. רק הטלפון והמחשבים שחוברו אליו יכולים לקרוא. אין כאן מיילים ואין גישה לשום דבר בחשבון.
// t = שם התיבה (נגזר מקוד החיבור), b = a (פקודה מהטלפון, נמחקת אחרי חצי שעה) או r (דיווח ויומן של מחשב, נשמר), id = מזהה, m = ההודעה המוצפנת
var MAX_IDS = 45, MAX_LEN = 8500, MAX_BOXES = 6, TTL = 1800;

function doGet() { return out({ ok: true, box: 1 }); }

function doPost(e) {
  try {
    var x = JSON.parse(e.postData.contents);
    if (!/^[0-9a-f]{32}$/.test(x.t || '') || !/^[ar]$/.test(x.b || '')) return out({ err: 'bad' });
    var c = CacheService.getScriptCache(), p = PropertiesService.getScriptProperties(), k = x.b + '_' + x.t;
    if (x.op === 'get') {
      var o = {}, ids = JSON.parse((x.b === 'r' ? p.getProperty('i' + k) : c.get('i' + k)) || '[]');
      // חלקי יומן האתרים (עם v במזהה) נשלחים רק כשמבקשים אותם בשם
      ids = Array.isArray(x.ids) ? ids.filter(function (i) { return x.ids.indexOf(i) >= 0; }) : ids.filter(function (i) { return i.indexOf('v') < 0; });
      ids.forEach(function (id) { var m = x.b === 'r' ? p.getProperty(k + '_' + id) : c.get(k + '_' + id); if (m) o[id] = m; });
      return out({ ok: true, m: o });
    }
    if (!/^[0-9a-z]{4,32}$/.test(x.id || '')) return out({ err: 'bad' });
    var lock = LockService.getScriptLock(); lock.waitLock(10000);
    try {
      var list = JSON.parse((x.b === 'r' ? p.getProperty('i' + k) : c.get('i' + k)) || '[]').filter(function (i) { return i !== x.id; });
      if (x.op === 'put') {
        if (typeof x.m !== 'string' || x.m.length > MAX_LEN) return out({ err: 'long' });
        var boxes = JSON.parse(p.getProperty('boxes') || '[]');
        if (boxes.indexOf(x.t) < 0) { if (boxes.length >= MAX_BOXES) return out({ err: 'full' }); boxes.push(x.t); p.setProperty('boxes', JSON.stringify(boxes)); }
        list.push(x.id);
        while (list.length > MAX_IDS) { var old = list.shift(); if (x.b === 'r') p.deleteProperty(k + '_' + old); else c.remove(k + '_' + old); }
        if (x.b === 'r') p.setProperty(k + '_' + x.id, x.m); else c.put(k + '_' + x.id, x.m, TTL);
      } else if (x.op === 'del') { if (x.b === 'r') p.deleteProperty(k + '_' + x.id); else c.remove(k + '_' + x.id); }
      else return out({ err: 'bad' });
      if (x.b === 'r') p.setProperty('i' + k, JSON.stringify(list)); else c.put('i' + k, JSON.stringify(list), TTL);
      return out({ ok: true });
    } finally { lock.releaseLock(); }
  } catch (err) { return out({ err: String(err).slice(0, 200) }); }
}
function out(o) { return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON); }
