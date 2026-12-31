import { openPdf, convertPages, closeOcr, pageImage } from './engine.js';
import { toDocx, toXlsx } from './ooxml.js';
import { T } from './i18n.js';
import * as S from './store.js';
import { readPhoto, rotate, clean, pageSize, toPdf } from './photo.js';
import { LANGS, canTranslate, translatePages } from './translate.js';
import { HAND } from './config.js';
import * as H from './hand.js';
const MAIL = '09862625i@gmail.com';
const $ = id => document.getElementById(id), secs = ['start', 'setup', 'busy', 'done'];
let lang = 'he', t = T.he, pdf = null, fileName = '', pages = [], cur = 0, cancelled = false, partial = null, base = null, photoOut = null, trBusy = 0;
const f = (s, o) => s.replace(/\{(\w)\}/g, (_, k) => o[k]);
const show = id => { secs.forEach(s => $(s).hidden = s !== id); scrollTo(0, 0); };
const toast = m => { $('toast').textContent = m; $('toast').classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => $('toast').classList.remove('on'), 2600); };

function setLang(l) {
  lang = T[l] ? l : 'en'; t = T[lang]; document.documentElement.lang = lang; document.documentElement.dir = t.dir; $('lang').value = lang;
  document.querySelectorAll('[data-t]').forEach(e => e.textContent = t[e.dataset.t]); if (H.enabled()) { if (!$('kind').querySelector('[value=handtext]')) $('kind').add(new Option('', 'handtext')); $('kind').querySelector('[value=handtext]').textContent = t.k_handtext; document.querySelector('.local').textContent = t.localNet; if (!$('netBox').hidden) netUi(); } $('range').placeholder = t.all; $('trLang').replaceChildren(new Option(t.tr_none, ''), ...Object.entries(LANGS).map(([k, v]) => new Option(v, k))); $('trLang').value = trNow; drawStars(); try { localStorage.setItem('yamin.lang', lang); } catch { }
  quota(); if (pdf) $('fpages').textContent = pdf.pages === 1 ? t.onePage : `${pdf.pages} ${t.pages}`; if (!$('done').hidden) renderPage();
}
function quota() { const p = S.isPro(), n = S.pagesLeft(), tr = S.trialState(); $('quota').textContent = p ? '' : tr.on ? (tr.fresh ? f(t.trialNew, { n: tr.days }) : tr.days === 1 ? t.trialLast : f(t.trialLeft, { n: tr.days })) : n === 1 ? t.left1 : n ? f(t.left, { n }) : f(t.leftNone, { n: S.FREE_PAGES }); $('quota').hidden = p; $('proBtn').textContent = p ? t.proOn : t.pro; $('proBtn').disabled = p; }

async function askPassword(again) { $('passT').textContent = again ? t.passBad : t.password; $('passIn').value = ''; const d = $('pass'); d.returnValue = ''; d.showModal(); return new Promise(r => d.addEventListener('close', () => r(d.returnValue ? $('passIn').value : null), { once: true })); }
let trNow = '', stars = 0;
const isImg = f => /^image\/(jpeg|png|webp)$/.test(f.type) || /\.(jpe?g|png|webp)$/i.test(f.name);
async function loadPhotos(files) {
  let ph; try { ph = []; for (const x of files) ph.push(await readPhoto(x)); } catch (e) { console.error(e); return toast(t.badfile); }
  pdf?.close(); pdf = { photos: ph, pages: ph.length, close() { } }; fileName = files[0].name.replace(/\.[^.]+$/, ''); $('fname').textContent = files[0].name + (ph.length > 1 ? ` +${ph.length - 1}` : ''); thumbs(); ready();
}
function thumbs() { $('thumbs').replaceChildren(...pdf.photos.map((c, i) => { const b = document.createElement('button'); b.title = t.turn; b.setAttribute('aria-label', t.turn + ' ' + (i + 1)); b.append(pageImage(pdf, i)); b.onclick = () => { pdf.photos[i] = rotate(pdf.photos[i]); thumbs(); }; return b; })); }
function kindUi() { const ph = !!pdf?.photos, hand = ph && $('kind').value === 'hand'; $('photoBox').hidden = !ph; $('rangeL').hidden = ph; const net = ph && $('kind').value === 'handtext'; $('opts').hidden = hand || net; $('handInfo').hidden = !hand; $('netBox').hidden = !net; $('netOk').checked = false; $('err1').textContent = ''; if (net) netUi(); }
let netLeft = 0, netSeq = 0;
async function netUi() {
  const my = ++netSeq, B = $('netBuy'); B.hidden = true; netLeft = 0; $('netBal').textContent = t.netLoad; const need = pdf.pages;
  try { const n = await H.balance(); if (my !== netSeq) return; netLeft = n; $('netBal').textContent = f(t.netBal, { n, m: need }); } catch { if (my === netSeq) $('netBal').textContent = t.netOff; return; }
  if (netLeft >= need) return; const o = await H.offer(); if (my !== netSeq) return; if (!o) { $('netBal').textContent += ' ' + t.netStore; return; }
  B.textContent = f(t.netBuy, { n: HAND.pages, p: new Intl.NumberFormat(lang, { style: 'currency', currency: o.price.currency }).format(o.price.value) }); B.hidden = false; B.disabled = false;
  B.onclick = async () => { B.disabled = true; try { if (await H.buy(o)) await netUi(); else { $('netBal').textContent = t.notBought; B.disabled = false; } } catch { $('netBal').textContent = t.netWait; } };
}
async function runNet() {
  if (!$('netOk').checked) { $('err1').textContent = t.netNeed; return; } if (netLeft < pdf.pages) { $('err1').textContent = t.netPages; return; }
  cancelled = false; partial = null; base = null; trBusy++; trNow = ''; $('trLang').value = ''; $('trMsg').hidden = true; ['word', 'excel'].forEach(i => $(i).disabled = false); photoOut = []; netErr = ''; const out = [], N = pdf.pages; show('busy');
  for (let i = 0; i < N && !cancelled; i++) {
    $('stage').textContent = f(t.netRead, { a: i + 1, b: N }); $('fill').style.width = i / N * 100 + '%'; await new Promise(r => setTimeout(r, 20));
    const c = clean(pdf.photos[i]); photoOut.push(c); try { out.push({ no: i + 1, ...(await H.read(c, pageSize(c))) }); } catch (e) { console.error(e); photoOut.pop(); netErr = e.code === 'no_pages' ? t.netPages : e.code === 'busy_today' ? t.netBusy : f(t.netFail, { a: i + 1 }); break; }
  }
  $('netOk').checked = false; if (!out.length) { show('setup'); $('err1').textContent = netErr; netUi(); return; } if (netErr) netErr += ' ' + t.netPart; pages = out; cur = 0; show('done'); renderPage();
}
let netErr = '';
function ready() { $('fpages').textContent = pdf.pages === 1 ? t.onePage : `${pdf.pages} ${t.pages}`; $('range').value = ''; $('err1').textContent = ''; kindUi(); show('setup'); $('go').focus(); }
async function load(file) {
  const all = file && file.length !== undefined ? [...file] : file ? [file] : []; if (all.length && all.every(isImg)) return loadPhotos(all); file = all.find(x => /\.pdf$/i.test(x.name) || x.type === 'application/pdf') || all[0];
  if (!file) return; if (!/\.pdf$/i.test(file.name) && file.type !== 'application/pdf') return toast(t.pdfOnly);
  const bytes = new Uint8Array(await file.arrayBuffer()); let doc = null, pw = '', tries = 0;
  while (!doc) { try { doc = await openPdf(bytes, pw); } catch (e) { if (e.code !== 'password') { console.error(e); return toast(t.badfile); } pw = await askPassword(tries++ > 0); if (pw === null) return; } }
  pdf?.close(); pdf = doc; fileName = file.name.replace(/\.pdf$/i, ''); $('fname').textContent = file.name; ready();
}
function parseRange(s, n) { s = s.trim(); if (!s) return [...Array(n).keys()]; const o = new Set(); for (const p of s.split(/[,;\s]+/).filter(Boolean)) { const m = /^(\d+)(?:[-–](\d+))?$/.exec(p); if (!m) return null; const a = +m[1], b = +(m[2] || a); if (a < 1 || b < a || b > n) return null; for (let i = a; i <= b; i++) o.add(i - 1); } return [...o].sort((a, b) => a - b); }

async function run() {
  if (pdf.photos && $('kind').value === 'handtext') return runNet(); netErr = '';
  let list = parseRange($('range').value, pdf.pages); if (!list) { $('err1').textContent = t.badRange; return; }
  const left = S.pagesLeft(); if (!left) return openPro(); partial = list.length > left ? { a: left, b: list.length } : null; list = list.slice(0, left);
  cancelled = false; $('fill').style.width = '0'; $('stage').textContent = f(t.reading, { a: 1, b: list.length }); show('busy');
  base = null; trBusy++; trNow = ''; $('trMsg').hidden = true; ['word', 'excel'].forEach(i => $(i).disabled = false); $('trLang').value = ''; photoOut = null; const hand = pdf.photos && $('kind').value === 'hand';
  try {
    let doc = pdf;
    if (pdf.photos) { photoOut = []; for (let i = 0; i < list.length; i++) { if (cancelled) throw Object.assign(new Error(), { code: 'cancelled' }); $('stage').textContent = t.clean; $('fill').style.width = i / list.length * 100 + '%'; await new Promise(r => setTimeout(r, 20)); photoOut.push(clean(pdf.photos[i])); } doc = { photos: photoOut, sizes: photoOut.map(pageSize) }; }
    if (hand) pages = photoOut.map((c, i) => { const [w, h] = doc.sizes[i], k = (w - 52) / w; return { no: i + 1, w, h, mode: 'hand', rtl: true, blocks: [{ type: 'i', canvas: c, x0: 26, x1: 26 + w * k, y0: 26, y1: 26 + h * k }] }; });
    else pages = await convertPages(doc, list, { langs: $('ocrlang').value, isCancelled: () => cancelled, onProgress: p => {
      const q = Math.min(1, (p.page + (p.part || 0)) / p.total); $('fill').style.width = q * 100 + '%'; $('fill').parentNode.setAttribute('aria-valuenow', Math.round(q * 100));
      const o = { a: Math.min(p.page + 1, p.total), b: p.total }; $('stage').textContent = p.stage === 'load' ? t.loading : f(p.stage === 'scan' ? t.scanning : t.reading, o); } });
    S.usePages(pages.filter(p => p.mode !== 'empty').length); quota(); cur = 0; show('done'); renderPage();
  } catch (e) { show('setup'); if (e.code !== 'cancelled') { console.error(e); $('err1').textContent = t.fail; } }
  closeOcr();
}
function translate() { return translateTo($('trLang').value); }
async function translateTo(to) {
  const my = ++trBusy, M = $('trMsg'), say = (m, w) => { M.textContent = m; M.hidden = !m; M.classList.toggle('warn', !!w); }, lock = v => ['word', 'excel'].forEach(i => $(i).disabled = v);
  base ||= pages; pages = base; trNow = ''; renderPage(); if (!to) { lock(false); return say(''); }
  const back = m => { $('trLang').value = ''; lock(false); say(m, 1); };
  if (!canTranslate()) return back(t.trNo); lock(true); say(t.trLoad);
  try {
    const r = await translatePages(base, to, p => my === trBusy && say(p.a ? f(t.trWork, p) : t.trLoad + (p.load ? ` ${Math.round(p.load * 100)}%` : '')), () => my !== trBusy); if (my !== trBusy) return;
    if (r.same) return back(t.trSame); if (r.unavailable) return back(t.trPair); pages = r.pages; trNow = to; lock(false); renderPage(); say(t.trNote, 1);
  } catch (e) { console.error(e); if (my === trBusy) back(t.trFail); }
}
const allParas = p => p.blocks.flatMap(b => b.type === 'p' ? [b] : b.type === 't' ? b.cells.flatMap(c => c.paras) : []);
function note() {
  const n = (trNow ? base : pages).reduce((s, p) => s + allParas(p).reduce((a, q) => a + (q.doubt?.length || 0), 0), 0), scan = pages.some(p => p.mode === 'scan'), tabs = pages.some(p => p.blocks.some(b => b.type === 't')), hand = pages[0]?.mode === 'hand', N = $('note'); N.textContent = '';
  $('excel').hidden = $('trBox').hidden = $('markBox').hidden = hand; $('savePdf').hidden = !photoOut;
  const add = (m, w) => { const d = document.createElement('div'); d.textContent = m; if (w) d.className = 'warn'; N.append(d); };
  if (netErr) add(netErr, 1); if (pages[0]?.mode === 'handtext') add(t.handNote, 1); if (partial) add(f(t.partial, partial), 1); if (scan) add(t.scanNote, 1); if (trNow) { if (n) add(f(t.trDoubt, { n }), 1); } else if (n) add(n === 1 ? t.check1 : f(t.check, { n }), 1); else if (scan) add(t.noDoubt); if (hand) add(t.handInfo); else if (!tabs) add(t.noTables);
}
function paraEl(p, tag = 'p') {
  const e = document.createElement(tag); e.dir = p.rtl ? 'rtl' : 'ltr'; e.contentEditable = 'plaintext-only'; e.spellcheck = false; e.style.fontSize = Math.max(12, Math.min(30, (p.size || 11) * 1.25)) + 'px'; if (p.bold) e.style.fontWeight = 700; if (p.center) e.style.textAlign = 'center';
  let rest = [[p.text, 0]]; for (const d of new Set(p.doubt || [])) if (d) rest = rest.flatMap(([s, h]) => { const i = h ? -1 : s.indexOf(d); return i < 0 ? [[s, h]] : [[s.slice(0, i), 0], [d, 1], [s.slice(i + d.length), 0]]; });
  for (const [s, h] of rest) if (s) { if (h) { const m = document.createElement('mark'); m.textContent = s; e.append(m); } else e.append(s); }
  e.addEventListener('blur', () => { const v = e.textContent.replace(/\s*\n\s*/g, ' '); if (v !== p.text) { p.text = v; p.doubt = []; e.textContent = v; note(); } }); return e;
}
function renderPage() {
  const p = pages[cur]; note(); $('pno').textContent = `${t.page} ${p.no} (${cur + 1}/${pages.length})`; $('prev').disabled = !cur; $('next').disabled = cur === pages.length - 1;
  $('orig').replaceChildren(pageImage(pdf, p.no - 1, 110)); const V = $('view'); V.replaceChildren(); V.scrollTop = 0;
  if (!p.blocks.length) { V.textContent = t.empty; return; }
  for (const b of p.blocks) {
    if (b.type === 'p') V.append(paraEl(b)); else if (b.type === 'i' && b.canvas) { const i = new Image(); i.src = b.canvas.toDataURL(); i.alt = ''; i.style.width = (b.x1 - b.x0) / p.w * 100 + '%'; const w = document.createElement('div'); const c = (b.x0 + b.x1) / 2; w.style.textAlign = Math.abs(c - p.w / 2) < p.w * .08 ? 'center' : c > p.w / 2 ? 'right' : 'left'; w.append(i); V.append(w); }
    else if (b.type === 't') { const T_ = document.createElement('table'); T_.dir = b.rtl ? 'rtl' : 'ltr'; if (b.plain) T_.className = 'plain'; const cg = document.createElement('colgroup'), W = b.xs.slice(1).map((x, i) => x - b.xs[i]); if (b.rtl) W.reverse(); W.forEach(w => { const c = document.createElement('col'); c.style.width = w / (b.x1 - b.x0) * 100 + '%'; cg.append(c); }); T_.append(cg);
      for (let r = 0; r < b.nr; r++) { const tr = T_.insertRow(), cs = b.cells.filter(c => c.r === r).sort((x, y) => b.rtl ? y.c - x.c : x.c - y.c); for (const c of cs) { const td = tr.insertCell(); td.colSpan = c.cs; td.rowSpan = c.rs; if (c.bg && c.bg !== 'FFFFFF') { td.style.background = '#' + c.bg; if (parseInt(c.bg.slice(0, 2), 16) * .3 + parseInt(c.bg.slice(2, 4), 16) * .59 + parseInt(c.bg.slice(4), 16) * .11 < 128) td.style.color = '#fff'; } for (const q of c.paras) { q.rtl = b.rtl; td.append(paraEl(q)); } } } V.append(T_); }
  }
}
function save(bytes, ext, mime) { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([bytes], { type: mime })); a.download = fileName + (trNow ? ` (${LANGS[trNow]})` : '') + ext; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 20000); toast(t.saved); if (S.askRating()) setTimeout(openRate, 900); }
function drawStars() { $('stars').replaceChildren(...[1, 2, 3, 4, 5].map(n => { const b = document.createElement('button'); b.type = 'button'; b.textContent = '★'; b.className = n <= stars ? 'on' : ''; b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', n === stars); b.setAttribute('aria-label', f(t.star, { n })); b.onclick = () => { stars = n; $('rateMail').disabled = false; drawStars(); $('stars').children[n - 1].focus(); }; return b; })); }
function openRate() { if ($('done').hidden || document.querySelector('dialog[open]')) return; stars = 0; $('rateTxt').value = ''; $('rateMail').disabled = true; drawStars(); $('rate').showModal(); }
const mailto = (s, b) => `mailto:${MAIL}?subject=${encodeURIComponent(s)}&body=${encodeURIComponent(b)}`;
async function openPro() {
  const tr = S.trialState(); $('proTitle').textContent = tr.on ? t.proTitle : t.trialOver; $('proText').textContent = f(tr.on ? t.proText : t.trialOverText, { n: S.FREE_PAGES, d: S.TRIAL_DAYS }); $('closePro').textContent = tr.on ? t.close : t.stayFree; $('proMsg').textContent = S.pagesLeft() ? '' : t.tryTomorrow; const O = $('offers'); O.replaceChildren(); if (!$('pro').open) $('pro').showModal();
  const o = await S.offers(); if (!o || !Object.keys(o).length) { O.textContent = t.storeOnly; return; }
  for (const k of ['monthly', 'yearly']) if (o[k]) { const d = document.createElement('div'); d.className = 'offer'; const l = document.createElement('div'); const pr = new Intl.NumberFormat(lang, { style: 'currency', currency: o[k].price.currency }).format(o[k].price.value); l.append(Object.assign(document.createElement('b'), { textContent: t[k] }), Object.assign(document.createElement('small'), { textContent: `${pr} ${{ monthly: t.perMonth, yearly: t.perYear }[k]}` })); const b = Object.assign(document.createElement('button'), { className: 'primary', textContent: t.buy }); b.onclick = async () => { b.disabled = true; const ok = await S.buy(o[k]); b.disabled = false; $('proMsg').textContent = ok ? t.bought : t.notBought; quota(); if (ok) O.replaceChildren(); }; d.append(l, b); O.append(d); }
  O.append(Object.assign(document.createElement('small'), { textContent: t.cancelNote }));
}
$('pick').onclick = () => $('file').click(); $('file').onchange = e => { load([...e.target.files]); e.target.value = ''; };
addEventListener('dragover', e => { e.preventDefault(); $('drop').classList.add('over'); }); addEventListener('dragleave', e => { if (!e.relatedTarget) $('drop').classList.remove('over'); });
addEventListener('drop', e => { e.preventDefault(); $('drop').classList.remove('over'); if ($('busy').hidden) load([...e.dataTransfer.files]); });
document.querySelectorAll('.again').forEach(b => b.onclick = () => { show('start'); $('pick').focus(); });
$('go').onclick = run; $('range').onkeydown = e => e.key === 'Enter' && run(); $('stop').onclick = () => { cancelled = true; };
$('prev').onclick = () => { cur--; renderPage(); }; $('next').onclick = () => { cur++; renderPage(); };
$('word').onclick = () => save(toDocx(pages, { mark: $('mark').checked, title: fileName }), '.docx', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document');
$('excel').onclick = () => save(toXlsx(pages, { mark: $('mark').checked, names: (p, k) => p ? `${t.page} ${p} ${t.table} ${k}` : fileName }), '.xlsx', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
$('proBtn').onclick = $('quota').onclick = openPro; $('closePro').onclick = () => $('pro').close(); $('restore').onclick = async () => { await S.refresh(); quota(); $('proMsg').textContent = S.isPro() ? t.bought : t.notFound; };
$('kind').onchange = kindUi; $('trLang').onchange = translate; $('savePdf').onclick = async () => save(await toPdf(photoOut), '.pdf', 'application/pdf');
$('rateMail').onclick = () => { location.href = mailto(t.mailSubj, `${f(t.mailRate, { n: stars })}\n\n${$('rateTxt').value}`); $('rate').close(); toast(t.rateThanks); }; $('rateDone').onclick = () => { $('rate').close(); if (stars) toast(t.rateThanks); }; $('rate').addEventListener('close', () => { if ($('rateNo').checked) S.stopRating(); });
$('termsBox').addEventListener('cancel', e => e.preventDefault()); let okd = false; $('termsBox').addEventListener('close', () => { if (!okd) $('termsBox').showModal(); }); $('tmOk').onchange = e => { $('tmGo').disabled = !e.target.checked; }; $('tmGo').onclick = () => { if (!$('tmOk').checked) return; okd = true; S.agree(); $('termsBox').close(); start(); }; document.querySelectorAll('[data-l]').forEach(b => b.onclick = () => setLang(b.dataset.l));
$('lang').onchange = e => setLang(e.target.value);
let first = null; try { first = localStorage.getItem('yamin.lang'); } catch { } setLang(first || (navigator.language || 'he').slice(0, 2).replace('iw', 'he'));
const start = () => S.refresh().then(() => { quota(); if (!S.isPro() && !S.trialState().on && !S.askedToday()) openPro(); });
if (S.agreed()) start(); else $('termsBox').showModal();
if ('launchQueue' in window) launchQueue.setConsumer(async p => { if (p.files?.length) load(await p.files[0].getFile()); });
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js');
