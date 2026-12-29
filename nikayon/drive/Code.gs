// 🧹 החיבור של "ניקיון" לדרייב הזה.
// רץ בתוך חשבון הגוגל שלך בלבד. רק מי שמחזיק בקוד החיבור (הטלפון שלך) יכול להשתמש בו.
// מה הוא יודע לעשות: להראות רשימת קבצים, להעביר קובץ לאשפה, להחזיר מהאשפה, ולמחוק לתמיד רק קובץ שכבר נמצא באשפה.
var API = 'https://www.googleapis.com/drive/v3/';
var FOLDER = 'application/vnd.google-apps.folder', SHORTCUT = 'application/vnd.google-apps.shortcut';

/** להריץ מכאן רק אם צריך לחבר מחדש: הקוד הישן מתבטל, ודף החיבור יציג קוד חדש */
function reconnect() { PropertiesService.getScriptProperties().deleteAllProperties(); }

function doGet() {
  var p = PropertiesService.getScriptProperties(), msg, code = '';
  try {
    var a = about_();
    if (p.getProperty('paired')) msg = 'הדרייב של ' + a.email + ' כבר מחובר לטלפון. אפשר לסגור את הדף.';
    else {
      var key = p.getProperty('key');
      if (!key) { key = (Utilities.getUuid() + Utilities.getUuid()).replace(/-/g, ''); p.setProperty('key', key); }
      code = 'NIK1|' + ScriptApp.getService().getUrl() + '|' + key;
      msg = 'זה קוד החיבור לדרייב של ' + a.email + '. לחץ על הכפתור, ושלח לעצמך בוואטסאפ. אל תשלח אותו לאף אחד אחר.';
    }
  } catch (e) { msg = 'החיבור עוד לא מוכן. שלח ל-Claude צילום של הדף הזה: ' + String(e).slice(0, 300); }
  var esc = function (s) { return String(s).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); };
  return HtmlService.createHtmlOutput('<div dir="rtl" style="font:20px Arial;max-width:560px;margin:40px auto;line-height:1.6"><h2>🧹 ניקיון · חיבור הדרייב</h2><p>' + esc(msg) + '</p>' +
    (code ? '<textarea id="c" dir="ltr" readonly style="width:100%;height:120px;font-size:15px">' + esc(code) + '</textarea><button style="font-size:22px;padding:12px 26px" onclick="var c=document.getElementById(\'c\');c.select();document.execCommand(\'copy\');this.textContent=\'הועתק ✓\'">העתק את הקוד</button>' : '') + '</div>').setTitle('ניקיון');
}

function doPost(e) {
  try {
    var x = JSON.parse(e.postData.contents), p = PropertiesService.getScriptProperties(), key = p.getProperty('key');
    if (!key || x.key !== key) return out_({ err: 'key' });
    if (x.op === 'hi') { var a = about_(); p.setProperty('paired', '1'); return out_(a); }
    if (x.op === 'about') return out_(about_());
    if (x.op === 'folders') return out_(list_("mimeType='" + FOLDER + "' and trashed=false", 'id,name,parents', x.page, function (f) { return [f.id, f.name, (f.parents || [])[0] || '']; }));
    if (x.op === 'files' || x.op === 'bin')
      return out_(list_("'me' in owners and trashed=" + (x.op === 'bin') + " and mimeType!='" + FOLDER + "' and mimeType!='" + SHORTCUT + "'",
        'id,name,mimeType,size,quotaBytesUsed,md5Checksum,modifiedTime,viewedByMeTime,trashedTime,shared,starred,parents,hasThumbnail,imageMediaMetadata(width,height,cameraMake)', x.page, function (f) {
          var m = f.imageMediaMetadata || {};
          return { i: f.id, n: f.name, m: f.mimeType, s: Number(f.size || f.quotaBytesUsed || 0), h: f.md5Checksum || '', t: Date.parse(f.modifiedTime), v: f.viewedByMeTime ? Date.parse(f.viewedByMeTime) : 0,
            b: f.trashedTime ? Date.parse(f.trashedTime) : 0, sh: !!f.shared, st: !!f.starred, p: (f.parents || [])[0] || '', th: !!f.hasThumbnail, w: m.width || 0, g: m.height || 0, c: !!m.cameraMake };
        }));
    var ids = (x.ids || []).filter(function (i) { return /^[\w-]{10,120}$/.test(i); }).slice(0, 50);
    if (x.op === 'trash' || x.op === 'untrash') return out_(each_(ids, function (i) { return { url: API + 'files/' + i + '?fields=id,trashed', method: 'patch', contentType: 'application/json', payload: JSON.stringify({ trashed: x.op === 'trash' }) }; }));
    if (x.op === 'purge') {
      // קודם בודקים שהקובץ באמת באשפה. קובץ שלא באשפה לא נמחק לעולם
      var r = fetch_(ids.map(function (i) { return { url: API + 'files/' + i + '?fields=trashed,ownedByMe' }; }));
      var can = ids.filter(function (i, k) { if (r[k].getResponseCode() !== 200) return false; var f = JSON.parse(r[k].getContentText()); return f.trashed && f.ownedByMe; });
      var d = each_(can, function (i) { return { url: API + 'files/' + i, method: 'delete' }; });
      return out_({ ok: d.ok, bad: ids.filter(function (i) { return d.ok.indexOf(i) < 0; }) });
    }
    if (x.op === 'thumbs') {
      ids = ids.slice(0, 12);
      var l = fetch_(ids.map(function (i) { return { url: API + 'files/' + i + '?fields=thumbnailLink' }; })), links = [], who = [], o = {};
      ids.forEach(function (i, k) { var u = l[k].getResponseCode() === 200 && JSON.parse(l[k].getContentText()).thumbnailLink; if (u) { who.push(i); links.push({ url: u.replace(/=s\d+$/, '=s' + (x.big ? 900 : 160)) }); } });
      if (links.length) fetch_(links).forEach(function (q, k) { if (q.getResponseCode() === 200) { var b = q.getBlob(); if (/^image\//.test(b.getContentType())) o[who[k]] = 'data:' + b.getContentType() + ';base64,' + Utilities.base64Encode(b.getBytes()); } });
      return out_({ t: o });
    }
    return out_({ err: 'op' });
  } catch (err) { return out_({ err: String(err).slice(0, 300) }); }
}

function out_(o) { return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON); }
function fetch_(reqs) {
  if (!reqs.length) return [];
  var h = { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() };
  return UrlFetchApp.fetchAll(reqs.map(function (r) { r.headers = h; r.muteHttpExceptions = true; return r; }));
}
function get_(url) {
  for (var n = 0; ; n++) {
    var r = fetch_([{ url: url }])[0], c = r.getResponseCode();
    if (c === 200) return JSON.parse(r.getContentText());
    if (n >= 2 || !(c === 429 || c >= 500 || (c === 403 && /rate/i.test(r.getContentText())))) throw new Error(c + ' ' + r.getContentText().slice(0, 250));
    Utilities.sleep(1000 * (n + 1));
  }
}
function about_() {
  if (false) DriveApp.createFile('', '');   // כאן רק כדי שגוגל תבקש את ההרשאה לדרייב
  var a = get_(API + 'about?fields=user(emailAddress),storageQuota');
  var q = a.storageQuota || {};
  return { email: a.user.emailAddress, total: Number(q.limit || 0), used: Number(q.usage || 0), drive: Number(q.usageInDrive || 0), trash: Number(q.usageInDriveTrash || 0) };
}
function list_(q, fields, page, map) {
  var all = [], t0 = Date.now();
  do {
    var r = get_(API + 'files?pageSize=1000&spaces=drive&fields=' + encodeURIComponent('nextPageToken,files(' + fields + ')') + '&q=' + encodeURIComponent(q) + (page ? '&pageToken=' + encodeURIComponent(page) : ''));
    all = all.concat(r.files.map(map)); page = r.nextPageToken || '';
  } while (page && all.length < 3000 && Date.now() - t0 < 20000);
  return { list: all, next: page };
}
/** פעולה על כל קובץ בנפרד, עם ניסיון שני למי שגוגל ביקשה ממנו להאט */
function each_(ids, req) {
  var ok = [], left = ids;
  for (var n = 0; n < 3 && left.length; n++) {
    if (n) Utilities.sleep(1500 * n);
    var again = [], r = fetch_(left.map(req));
    left.forEach(function (i, k) { var c = r[k].getResponseCode(); if (c >= 200 && c < 300) ok.push(i); else if (c === 429 || c >= 500 || (c === 403 && /rate/i.test(r[k].getContentText()))) again.push(i); });
    left = again;
  }
  return { ok: ok, bad: ids.filter(function (i) { return ok.indexOf(i) < 0; }) };
}
