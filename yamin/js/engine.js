// Yamin engine: PDF -> blocks. Everything runs on the user's device.
import { init as initPdfium } from '../vendor/pdfium.js';
import Tess from '../vendor/tesseract.esm.min.js';
const { createWorker } = Tess;
const V = new URL('../vendor/', import.meta.url).href;
const RTL = /[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc]/, LAT = /[A-Za-z\u00c0-\u024f\u0370-\u052f]/;
const DIG = /[0-9\u0660-\u0669\u06f0-\u06f9]/, MARK = /[\u0591-\u05bd\u05bf\u05c1\u05c2\u05c4\u05c5\u05c7\u064b-\u065f\u0670]/;
const CTRL = /[\u200b-\u200f\u202a-\u202e\u2066-\u2069\ufeff\u00ad\u0000-\u001f]/g;
const med = a => { if (!a.length) return 0; const b = [...a].sort((x, y) => x - y); return b[b.length >> 1]; };
export function pageImage(pdf, no, dpi = 96) { if (pdf.photos) { const s = pdf.photos[no], c = document.createElement('canvas'), k = Math.min(1, 1100 / s.width); c.width = s.width * k; c.height = s.height * k; const x = c.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(s, 0, 0, c.width, c.height); return c; } const pg = P.FPDF_LoadPage(pdf.doc, no); upright(pg); const c = render(pg, P.FPDF_GetPageWidthF(pg), P.FPDF_GetPageHeightF(pg), dpi); P.FPDF_ClosePage(pg); return c; }
export const isRtlText = t => { const r = (t.match(/[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc]/g) || []).length, l = (t.match(/[A-Za-z\u00c0-\u024f\u0370-\u052f]/g) || []).length; return r > 0 && r >= l * 0.4; };

let P = null;
async function pdfium() {
  if (P) return P;
  const wasmBinary = await (await fetch(V + 'pdfium.wasm')).arrayBuffer();
  P = await initPdfium({ wasmBinary });
  P.PDFiumExt_Init();
  return P;
}
export class PdfError extends Error { constructor(code) { super(code); this.code = code; } }

export async function openPdf(bytes, password = '') {
  const m = await pdfium(), M = m.pdfium;
  const ptr = M.wasmExports.malloc(bytes.length);
  M.HEAPU8.set(bytes, ptr);
  const doc = m.FPDF_LoadMemDocument(ptr, bytes.length, password);
  if (!doc) { const e = m.FPDF_GetLastError(); M.wasmExports.free(ptr); throw new PdfError(e === 4 ? 'password' : 'badfile'); }
  return { doc, ptr, pages: m.FPDF_GetPageCount(doc), close() { m.FPDF_CloseDocument(doc); M.wasmExports.free(ptr); } };
}

function render(page, wPt, hPt, dpi) {
  const m = P, M = m.pdfium, W = Math.round(wPt * dpi / 72), H = Math.round(hPt * dpi / 72);
  const bmp = m.FPDFBitmap_Create(W, H, 0);
  m.FPDFBitmap_FillRect(bmp, 0, 0, W, H, 0xffffffff);
  m.FPDF_RenderPageBitmap(bmp, page, 0, 0, W, H, 0, 0x01 | 0x10);
  const buf = m.FPDFBitmap_GetBuffer(bmp), st = m.FPDFBitmap_GetStride(bmp), d = new Uint8ClampedArray(W * H * 4);
  for (let y = 0; y < H; y++) d.set(M.HEAPU8.subarray(buf + y * st, buf + y * st + W * 4), y * W * 4);
  for (let i = 3; i < d.length; i += 4) d[i] = 255;
  m.FPDFBitmap_Destroy(bmp);
  const c = document.createElement('canvas'); c.width = W; c.height = H;
  c.getContext('2d', { willReadFrequently: true }).putImageData(new ImageData(d, W, H), 0, 0);
  return c;
}
const grayOf = c => { const { width: W, height: H } = c, d = c.getContext('2d', { willReadFrequently: true }).getImageData(0, 0, W, H).data, g = new Uint8Array(W * H); for (let i = 0, j = 0; i < g.length; i++, j += 4) g[i] = (d[j] * 77 + d[j + 1] * 150 + d[j + 2] * 29) >> 8; return { g, W, H }; };

/* ---------- characters ---------- */
function readChars(page, wPt, hPt) {
  const m = P, M = m.pdfium, tp = m.FPDFText_LoadPage(page), n = m.FPDFText_CountChars(tp), out = [];
  const b = M.wasmExports.malloc(256), K = 20, W = Math.round(wPt * K), H = Math.round(hPt * K);
  const dv = () => new DataView(M.HEAPU8.buffer);
  let pend = 0;
  for (let i = 0; i < n; i++) {
    let u = m.FPDFText_GetUnicode(tp, i);
    if (u <= 32 || u === 0xa0 || u === 0xfffe || u === 0xffff) { if ((u === 32 || u === 0xa0) && out.length) (out[out.length - 1].sp = 1); if (u === 32 || u === 0xa0) pend = 1; continue; }
    if (u >= 0xdc00 && u <= 0xdfff) continue;
    if (u >= 0xd800 && u <= 0xdbff) { const lo = m.FPDFText_GetUnicode(tp, i + 1); if (lo < 0xdc00 || lo > 0xdfff) continue; u = ((u - 0xd800) << 10) + (lo - 0xdc00) + 0x10000; }
    let t = String.fromCodePoint(u).replace(CTRL, ''); if (!t) continue;
    if (u >= 0xfb00 && u <= 0xfefc) t = t.normalize('NFKC');
    if (!m.FPDFText_GetLooseCharBox(tp, i, b)) continue;
    const v = dv(), L = v.getFloat32(b, true), T = v.getFloat32(b + 4, true), R = v.getFloat32(b + 8, true), B = v.getFloat32(b + 12, true);
    const pt = (x, y) => { m.FPDF_PageToDevice(page, 0, 0, W, H, 0, x, y, b + 32, b + 36); const q = dv(); return [q.getInt32(b + 32, true) / K, q.getInt32(b + 36, true) / K]; };
    const p1 = pt(L, T), p2 = pt(R, B);
    const x0 = Math.min(p1[0], p2[0]), x1 = Math.max(p1[0], p2[0]); let y0 = Math.min(p1[1], p2[1]), y1 = Math.max(p1[1], p2[1]);
    if (x1 < 0 || y1 < 0 || x0 > wPt || y0 > hPt) continue;
    let size = (y1 - y0) / 1.17; const fs = m.FPDFText_GetFontSize(tp, i);
    if (m.FPDFText_GetMatrix(tp, i, b + 64)) { const q = dv(), k = Math.hypot(q.getFloat32(b + 72, true), q.getFloat32(b + 76, true)), z = fs * k; if (z > 2 && z < 400) size = z; }
    if (m.FPDFText_GetCharOrigin(tp, i, b + 80, b + 88)) { const q = dv(), o = pt(q.getFloat64(b + 80, true), q.getFloat64(b + 88, true)); if (o[1] > y0 - size && o[1] < y1 + size) { y0 = o[1] - size * .78; y1 = o[1] + size * .22; } }
    const weight = m.FPDFText_GetFontWeight(tp, i);
    m.FPDFText_GetFillColor(tp, i, b + 40, b + 44, b + 48, b + 52); const q = dv();
    const col = [q.getUint32(b + 40, true), q.getUint32(b + 44, true), q.getUint32(b + 48, true)], alpha = q.getUint32(b + 52, true);
    const len = m.FPDFText_GetFontInfo(tp, i, b + 64, 128, b + 60);
    const fn = len > 1 ? new TextDecoder().decode(M.HEAPU8.slice(b + 64, b + 64 + Math.min(len, 128) - 1)) : '';
    out.push({ t, x0, x1, y0, y1, size, bold: weight >= 600 || /bold|black/i.test(fn), col, font: fn, i, sb: pend }); pend = 0;
  }
  M.wasmExports.free(b); m.FPDFText_ClosePage(tp);
  // drop duplicate glyphs drawn on top of each other (shadow / fake bold)
  const grid = new Map(), res = [];
  for (const c of out) {
    const kx = Math.round(c.x0 / 3), ky = Math.round(c.y0 / 3); let dup = false;
    for (let a = -1; a < 2 && !dup; a++) for (let e = -1; e < 2 && !dup; e++) for (const o of grid.get((kx + a) + ',' + (ky + e)) || []) if (o.t === c.t && Math.abs(o.x0 - c.x0) < c.size * .12 && Math.abs(o.y0 - c.y0) < c.size * .12) { dup = true; if (c.x0 !== o.x0 || c.y0 !== o.y0) o.bold = true; break; }
    if (dup) continue;
    const k = kx + ',' + ky; if (!grid.has(k)) grid.set(k, []); grid.get(k).push(c); res.push(c);
  }
  return res;
}

/* ---------- visual -> logical order ---------- */
const BR = '\ue001', SQ = '\ue002';
const flip = { '(': BR, ')': BR, '[': SQ, ']': SQ };
export function toLogical(cl) { // cl: visual left-to-right clusters (strings; ' ' for gaps)
  const n = cl.length, k = cl.map(s => RTL.test(s) && !DIG.test(s) ? 'R' : LAT.test(s) ? 'L' : DIG.test(s) ? 'N' : 'x');
  // number separators and signs glued to a number
  for (let i = 1; i < n - 1; i++) if (k[i] === 'x' && /^[.,:\/\-+]$/.test(cl[i]) && k[i - 1] === 'N' && k[i + 1] === 'N') k[i] = 'N';
  for (let i = 0; i < n; i++) if (k[i] === 'x' && /^[%₪$€£#°]$/.test(cl[i]) && (k[i - 1] === 'N' || k[i + 1] === 'N')) k[i] = 'N';
  const runs = []; // maximal runs that keep left-to-right order
  let i = 0;
  while (i < n) {
    if (k[i] === 'L' || k[i] === 'N') {
      let j = i, last = i, hasL = k[i] === 'L';
      while (j + 1 < n) {
        const c = k[j + 1];
        if (c === 'R') break;
        if (c === 'x') { j++; continue; }
        // bridge neutrals only when Latin letters are involved on the left side (or no neutral between)
        if (last === j) { last = ++j; if (c === 'L') hasL = true; continue; }
        const word = (() => { let q = j + 1; while (q < n && (k[q] === 'L' || k[q] === 'N')) { if (k[q] === 'L') return true; q++; } return false; })();
        if (hasL || word) { if (c === 'L') hasL = true; last = ++j; } else break;
      }
      // closing bracket / punctuation that belongs to a latin run: "Name (abc)"
      let e = last; if (hasL) { if (/^[-\u2010\u2011]$/.test(cl[last + 1] || '') && k[last] === 'L' && (last + 2 >= n || cl[last + 2] === ' ')) last = e = last + 1; const seg = cl.slice(i, last + 1).join(''); if (cl[last + 1] === ')' && (seg.split('(').length > seg.split(')').length)) e = last + 1; }
      runs.push([i, e, 1]); i = e + 1;
    } else { runs.push([i, i, 0]); i++; }
  }
  let s = '';
  for (const [a, b, l] of runs.reverse()) s += l ? cl.slice(a, b + 1).join('') : (flip[cl[a]] || cl[a]);
  return s;
}
function resolveBrackets(t) { // stored bracket shapes are unreliable in right-to-left text: pair them by position
  t = t.replace(/^(\s*[\u05d0-\u05ea0-9]{1,3})\ue001/, '$1)');
  for (const [ph, a, b] of [[BR, '(', ')'], [SQ, '[', ']']]) {
    const n = t.split(ph).length - 1; if (!n) continue;
    let open = false, k = 0; t = [...t].map((c, i, all) => { if (c === a) { open = true; return c; } if (c === b) { open = false; return c; } if (c !== ph) return c; k++; const last = k === n; if (!open && last && i > 0 && /\S/.test(all[i - 1]) && !/\S/.test(all[i + 1] || ' ')) return b; open = !open; return open ? a : b; }).join('');
  }
  return t;
}

/* ---------- lines ---------- */
function makeLines(chars, rtl, split = true) {
  const base = chars.filter(c => !MARK.test(c.t)), marks = chars.filter(c => MARK.test(c.t));
  base.sort((a, b) => (a.y0 + a.y1) - (b.y0 + b.y1));
  const rows = [];
  for (const c of base) {
    const m = (c.y0 + c.y1) / 2, r = rows[rows.length - 1];
    if (r && Math.abs(r.m - m) < Math.max(r.sz, c.size) * .45) { r.c.push(c); r.m += (m - r.m) / r.c.length; r.sz = Math.max(r.sz, c.size); } else rows.push({ m, sz: c.size, c: [c] });
  }
  const byI = base.concat(marks).sort((a, b) => a.i - b.i), pos = new Map(byI.map((c, i) => [c, i])); base.forEach(c => { c.t2 = null; c.mk = false; });
  for (const k of marks.sort((a, b) => a.i - b.i)) {
    const near = d => { for (let q = pos.get(k) + d; byI[q]; q += d) if (!MARK.test(byI[q].t)) return RTL.test(byI[q].t) && Math.abs(byI[q].y0 + byI[q].y1 - k.y0 - k.y1) < k.size * 1.6 && Math.abs(byI[q].x0 + byI[q].x1 - k.x0 - k.x1) < k.size * 2.6 ? byI[q] : null; return null; };
    const dist = b => b ? Math.max(0, b.x0 - k.x1, k.x0 - b.x1) : 1e9, a = near(-1), z = near(1), nb = dist(z) <= dist(a) + k.size * .12 ? z : a;
    if (nb) { nb.t2 = ((nb.t2 || nb.t) + k.t).normalize('NFC'); nb.mk = true; if (k.sp) nb.sp = 1; if (k.sb) nb.sb = 1; continue; }
    const mx = (k.x0 + k.x1) / 2, my = (k.y0 + k.y1) / 2; let best = null, bd = 1e9;
    for (const r of rows) if (Math.abs(r.m - my) < r.sz * .8) for (const c of r.c) { const d = Math.abs((c.x0 + c.x1) / 2 - mx); if (d < bd && RTL.test(c.t)) { bd = d; best = c; } }
    if (best && bd < best.size) { best.t2 = (best.t2 || best.t) + k.t; best.mk = true; }
  }
  const out = [];
  for (const r of rows) {
    const cs = r.c.sort((a, b) => a.x0 - b.x0 || (rtl ? b.i - a.i : a.i - b.i));
    let seg = [cs[0]];
    const flush = () => out.push(lineOf(seg, rtl));
    for (let i = 1; i < cs.length; i++) {
      const gap = cs[i].x0 - Math.max(...seg.slice(-3).map(c => c.x1));
      if (split && gap > cs[i].size * 1.15) { flush(); seg = [cs[i]]; } else seg.push(cs[i]);
    }
    flush();
  }
  return out;
}
function lineOf(cs, rtl) {
  const cl = [], nik = cs.some(c => c.mk); let p = null, q = null; const AR = /[\u0600-\u06ff]/;
  for (const c of cs) {
    if (p !== null) { const gap = c.x0 - p, ar = (AR.test(c.t) && AR.test(q.t)) || (nik && RTL.test(c.t) && RTL.test(q.t)); if (ar ? gap > c.size * (nik ? 1.1 : .4) || (c.sp && q.sb) : gap > c.size * .15) cl.push(' '); }
    cl.push(c.t2 || c.t); p = Math.max(p ?? 0, c.x1); q = c;
  }
  const vis = cl.join(''), text = rtl || RTL.test(vis) ? toLogical(cl) : vis;
  const cnt = {}; for (const c of cs) { const k = c.col.join(); cnt[k] = (cnt[k] || 0) + 1; }
  const col = Object.entries(cnt).sort((a, b) => b[1] - a[1])[0][0].split(',').map(Number);
  return { text, x0: cs[0].x0, x1: Math.max(...cs.map(c => c.x1)), y0: Math.min(...cs.map(c => c.y0)), y1: Math.max(...cs.map(c => c.y1)), size: med(cs.map(c => c.size)), bold: cs.filter(c => c.bold).length > cs.length / 2, col, font: cs[cs.length >> 1].font };
}

/* ---------- ruled tables from the page picture (150 dpi) ---------- */
export function findTables({ g, W, H }, boxes = null) {
  const hs = [], vs = [], minH = 80, minV = 28;
  const scan = (N, L, at, push, min) => { // N lines of length L
    const hit = (y, x) => { const v = at(y, x), a = at(y - 3, x), b = at(y + 3, x), a1 = at(y - 1, x), b1 = at(y + 1, x); return (Math.min(a, b) - v > 9 && v <= a1 && v <= b1) || (Math.abs(a - b) > 45 && Math.abs(a1 - b1) > 22) || (Math.max(a, b) < 190 && v - Math.max(a, b) > 14 && v >= a1 && v >= b1); };
    const row = y => { const r = new Uint8Array(L); if (y >= 3 && y < N - 3) for (let x = 0; x < L; x++) r[x] = hit(y, x) ? 1 : 0; return r; };
    let up = row(2), cur = row(3), dn = row(4); const soft = !boxes; // photos and scans: a rule may drift by a pixel
    for (let y = 3; y < N - 3; y++) {
      let run = -1, miss = 0, own = 0;
      for (let x = 0; x <= L; x++) {
        const ok = x < L && (cur[x] || (soft && (up[x] || dn[x])));
        if (ok) { if (run < 0) { run = x; own = 0; } own += cur[x]; miss = 0; } else if (run >= 0) { if (++miss > 2 || x === L) { if (x - miss - run >= min && own > (x - miss - run) * .25) push(y, run, x - miss); run = -1; miss = 0; } }
      }
      up = cur; cur = dn; dn = row(y + 2);
    }
  };
  // light smoothing along each direction removes scan noise
  const sx = new Uint8Array(g.length), sy = new Uint8Array(g.length), R = 4;
  for (let y = 0; y < H; y++) { let s = 0, o = y * W; for (let x = -R; x < W; x++) { s += x + R < W ? g[o + x + R] : 255; if (x > R) s -= g[o + x - R - 1]; else if (x >= 0) s -= 0; if (x >= 0) sx[o + x] = s / Math.min(2 * R + 1, x + R + 1); } }
  for (let x = 0; x < W; x++) { let s = 0; for (let y = -R; y < H; y++) { s += y + R < H ? g[(y + R) * W + x] : 255; if (y > R) s -= g[(y - R - 1) * W + x]; if (y >= 0) sy[y * W + x] = s / Math.min(2 * R + 1, y + R + 1); } }
  scan(H, W, (y, x) => sx[y * W + x], (y, a, b) => hs.push({ p: y, a, b }), minH);
  scan(W, H, (x, y) => sy[y * W + x], (x, a, b) => vs.push({ p: x, a, b }), minV);
  const merge = L => { // join pixel rows / broken pieces of the same rule
    L.sort((a, b) => a.p - b.p); const out = [];
    for (const l of L) { let hit = null; for (let i = out.length - 1; i >= 0 && l.p - out[i].q < 5; i--) if (l.a < out[i].b + 12 && l.b > out[i].a - 12) { hit = out[i]; break; } if (hit) { hit.q = l.p; hit.a = Math.min(hit.a, l.a); hit.b = Math.max(hit.b, l.b); hit.ps.push(l.p); } else out.push({ ...l, q: l.p, ps: [l.p] }); }
    out.forEach(l => l.p = med(l.ps)); return out;
  };
  const letters = (l, horiz) => { // strokes that belong to letters are not rules
    if (!boxes) return false; let cov = 0;
    for (const b of boxes) { const [p0, p1, a, e] = horiz ? [b.y0, b.y1, b.x0, b.x1] : [b.x0, b.x1, b.y0, b.y1], m = (p1 - p0) * (horiz ? .14 : .05); if (l.p > p0 + m && l.p < p1 - m) cov += Math.max(0, Math.min(l.b, e) - Math.max(l.a, a)); }
    return cov > (l.b - l.a) * .55;
  };
  const h = merge(hs).filter(l => !letters(l, 1)), v = merge(vs).filter(l => !letters(l, 0)), n = h.length + v.length, par = [...Array(n).keys()], find = i => par[i] === i ? i : par[i] = find(par[i]);
  h.forEach((a, i) => v.forEach((b, j) => { if (b.p > a.a - 7 && b.p < a.b + 7 && a.p > b.a - 7 && a.p < b.b + 7) par[find(i)] = find(h.length + j); }));
  const grp = {}; for (let i = 0; i < n; i++) (grp[find(i)] ||= { h: [], v: [] })[i < h.length ? 'h' : 'v'].push(i < h.length ? h[i] : v[i - h.length]);
  const tabs = [];
  for (const { h: gh, v: gv } of Object.values(grp)) {
    if (gh.length < 2 || gv.length < 2) continue;
    const uniq = (l, d) => { const o = []; for (const p of l.map(x => x.p).sort((a, b) => a - b)) if (!o.length || p - o[o.length - 1] > d) o.push(p); return o; };
    let xs = uniq(gv, 12), ys = uniq(gh, 9);
    xs = xs.filter(x => gv.filter(l => Math.abs(l.p - x) <= 12).reduce((s, l) => s + l.b - l.a, 0) > (ys[ys.length - 1] - ys[0]) * (boxes ? .12 : .34));
    ys = ys.filter(y => gh.filter(l => Math.abs(l.p - y) <= 9).reduce((s, l) => s + l.b - l.a, 0) > (xs[xs.length - 1] - xs[0]) * .3);
    if (xs.length < 3 || ys.length < 2 || (xs.length - 1) * (ys.length - 1) < 4) continue;
    const nr = ys.length - 1, nc = xs.length - 1;
    const vHas = (c, r) => { const a = ys[r], b = ys[r + 1]; let s = 0; for (const l of gv) if (Math.abs(l.p - xs[c]) <= 12) s += Math.max(0, Math.min(l.b, b) - Math.max(l.a, a)); return s > (b - a) * .4; };
    const hHas = (r, c) => { const a = xs[c], b = xs[c + 1]; let s = 0; for (const l of gh) if (Math.abs(l.p - ys[r]) <= 9) s += Math.max(0, Math.min(l.b, b) - Math.max(l.a, a)); return s > (b - a) * .4; };
    const id = Array.from({ length: nr }, () => Array(nc).fill(0)), cells = [];
    for (let r = 0; r < nr; r++) for (let c = 0; c < nc; c++) {
      if (id[r][c]) continue;
      let c2 = c; while (c2 + 1 < nc && !id[r][c2 + 1] && !vHas(c2 + 1, r)) c2++;
      let r2 = r; grow: while (r2 + 1 < nr) { for (let q = c; q <= c2; q++) if (id[r2 + 1][q] || hHas(r2 + 1, q) || (q < c2 && vHas(q + 1, r2 + 1))) break grow; r2++; }
      const cell = { r, c, rs: r2 - r + 1, cs: c2 - c + 1, x0: xs[c], x1: xs[c2 + 1], y0: ys[r], y1: ys[r2 + 1] };
      cells.push(cell); for (let a = r; a <= r2; a++) for (let q = c; q <= c2; q++) id[a][q] = cells.length;
    }
    const cover = r => { let q = 0; for (let c = 0; c < nc; c++) if (hHas(r, c)) q += xs[c + 1] - xs[c]; return q / (xs[nc] - xs[0]); };
    if (cells.length < 4 || cover(0) < .8 || cover(nr) < .8 || xs[nc] - xs[0] < 110) continue;
    tabs.push({ xs, ys, nr, nc, cells, x0: xs[0], x1: xs[nc], y0: ys[0], y1: ys[nr] });
  }
  return tabs.filter(t => !tabs.some(o => o !== t && o.x0 <= t.x0 + 3 && o.x1 >= t.x1 - 3 && o.y0 <= t.y0 + 3 && o.y1 >= t.y1 - 3 && o.cells.length > t.cells.length));
}

/* ---------- lines -> paragraphs, columns, borderless tables ---------- */
const BUL = /^\s*(?:[•◦▪●■\-–*]\s|\d{1,3}[.)\ue001]\s|[\u05d0-\u05ea]{1,2}[.)\ue001]\s)/;
function paragraphs(lines, rtl, L, R) {
  const out = []; let p = null; const wide = R - L;
  for (const l of lines) {
    const start = rtl ? R - l.x1 : l.x0 - L, c = (l.x0 + l.x1) / 2;
    const center = Math.abs(c - (L + R) / 2) < wide * .025 && start > wide * .06;
    const same = p && !BUL.test(l.text) && Math.abs(l.size - p.size) < .8 && l.bold === p.bold && l.y0 - p.y1 < l.size * .75 && l.y0 > p.y0;
    const fw = l.text.split(' ')[0].length / Math.max(1, l.text.length) * (l.x1 - l.x0), room = p ? (rtl ? p.lx0 - L : R - p.lx1) : 0;
    const full = p && (room < fw * 1.3 + l.size * .4 || room < wide * .03);
    if (same && full && !center && !p.center) { const br = /-$/.test(p.text) && LAT.test(l.text[0] || '') ; p.text += (br ? '' : ' ') + l.text; p.y1 = l.y1; p.lx0 = l.x0; p.lx1 = l.x1; p.n++; p.x0 = Math.min(p.x0, l.x0); p.x1 = Math.max(p.x1, l.x1); if (l.doubt) p.doubt = (p.doubt || []).concat(l.doubt); continue; }
    p = { type: 'p', ...l, lx0: l.x0, lx1: l.x1, center, n: 1, indent: Math.max(0, start), rtl };
    out.push(p);
  }
  return out;
}
function layout(lines, rtl, bL, bR) { // -> blocks in reading order
  if (!lines.length) return [];
  const L = bL ?? Math.min(...lines.map(l => l.x0)), R = bR ?? Math.max(...lines.map(l => l.x1)), W = R - L;
  const rows = []; for (const l of [...lines].sort((a, b) => a.y0 + a.y1 - b.y0 - b.y1)) { const m = (l.y0 + l.y1) / 2, r = rows[rows.length - 1]; if (r && Math.abs(r.m - m) < l.size * .5) r.l.push(l); else rows.push({ m, l: [l] }); }
  rows.forEach(r => r.l.sort((a, b) => rtl ? b.x0 - a.x0 : a.x0 - b.x0));
  // two text columns
  let best = null;
  for (let f = .3; f <= .7; f += .02) { const x = L + W * f; const both = rows.filter(r => r.l.some(l => l.x1 < x) && r.l.some(l => l.x0 > x) && !r.l.some(l => l.x0 <= x && l.x1 >= x)); if (!best || both.length > best.both.length) best = { x, both }; }
  if (best && best.both.length >= 6) {
    const ls = best.both.flatMap(r => r.l), lw = med(ls.filter(l => l.x1 < best.x).map(l => l.x1 - l.x0)) / (best.x - L), rw = med(ls.filter(l => l.x0 > best.x).map(l => l.x1 - l.x0)) / (R - best.x);
    if (lw > .62 && rw > .62) {
      const out = [], li = rows.lastIndexOf(best.both[best.both.length - 1]), fi = rows.indexOf(best.both[0]), pitch = med(best.both.slice(1).map((r, i) => r.m - best.both[i].m)); let band = [], tail = [], headN = 0;
      for (let i = li + 1; i < rows.length; i++) if (rows[i].m - rows[i - 1].m > pitch * 1.5) { tail = rows.splice(i); break; }
      for (let i = fi; i > 0; i--) if (rows[i].m - rows[i - 1].m > pitch * 1.5) { headN = i; break; }
      if (headN) out.push(...layout(rows.splice(0, headN).flatMap(r => r.l), rtl, L, R));
      const flush = () => { if (!band.length) return; const a = band.flat(), le = a.filter(l => l.x1 < best.x), ri = a.filter(l => l.x0 > best.x); for (const s of rtl ? [ri, le] : [le, ri]) out.push(...layout(s, rtl)); band = []; };
      for (const r of rows) { if (r.l.some(l => l.x0 <= best.x && l.x1 >= best.x)) { flush(); out.push(...paragraphs(r.l, rtl, L, R)); } else band.push(r.l); }
      flush(); if (tail.length) out.push(...layout(tail.flatMap(r => r.l), rtl, L, R)); return out;
    }
  }
  // not columns: small gaps are just wide spaces
  for (const r of rows) { const o = []; for (const l of r.l) { const q = o[o.length - 1]; if (q && (rtl ? q.x0 - l.x1 : l.x0 - q.x1) < l.size * 1.9) { q.text += ' ' + l.text; q.x0 = Math.min(q.x0, l.x0); q.x1 = Math.max(q.x1, l.x1); q.y0 = Math.min(q.y0, l.y0); q.y1 = Math.max(q.y1, l.y1); if (l.doubt) q.doubt = (q.doubt || []).concat(l.doubt); } else o.push({ ...l }); } r.l = o; }
  // borderless tables: 3+ neighbouring rows that share the same vertical gaps
  const out = []; let i = 0, buf = [];
  const flush = () => { if (buf.length) out.push(...paragraphs(buf.map(r => r.l.length === 1 ? r.l[0] : { ...r.l[0], text: r.l.map(l => l.text).join('\t'), x0: Math.min(...r.l.map(l => l.x0)), x1: Math.max(...r.l.map(l => l.x1)) }), rtl, L, R)); buf = []; };
  while (i < rows.length) {
    let j = i, cols = null;
    while (j < rows.length && rows[j].l.length >= 2 && (j === i || rows[j].m - rows[j - 1].m < rows[j].l[0].size * 3.2)) {
      const nx = (cols || rows[j].l.map(l => [l.x0, l.x1])).map(c => [...c]); let ok = true;
      for (const l of rows[j].l) { const hit = nx.filter(c => l.x0 < c[1] && l.x1 > c[0]); if (hit.length > 1) { ok = false; break; } if (hit.length) { hit[0][0] = Math.min(hit[0][0], l.x0); hit[0][1] = Math.max(hit[0][1], l.x1); } else nx.push([l.x0, l.x1]); }
      if (!ok) break; cols = nx; j++;
    }
    if (j - i >= 3 && cols.length >= 2 && cols.length <= 14) {
      flush(); cols.sort((a, b) => a[0] - b[0]);
      const xs = [cols[0][0] - 4, ...cols.slice(1).map((c, q) => (c[0] + cols[q][1]) / 2), cols[cols.length - 1][1] + 4], cells = [];
      const ys = []; for (let r = i; r < j; r++) ys.push(r === i ? Math.min(...rows[r].l.map(l => l.y0)) - 2 : (rows[r - 1].m + rows[r].m) / 2); ys.push(Math.max(...rows[j - 1].l.map(l => l.y1)) + 2);
      for (let r = i; r < j; r++) for (let c = 0; c < cols.length; c++) cells.push({ r: r - i, c, rs: 1, cs: 1, paras: rows[r].l.filter(l => { const m = (l.x0 + l.x1) / 2; return m > xs[c] && m <= xs[c + 1]; }).map(l => ({ ...l, type: 'p', n: 1, rtl })) });
      out.push({ type: 't', y0: ys[0], y1: ys[ys.length - 1], x0: xs[0], x1: xs[cols.length], xs, ys, nr: j - i, nc: cols.length, cells, rtl, plain: true }); i = j;
    } else buf.push(rows[i++]);
  }
  flush(); return out;
}

/* ---------- is the hidden text layer usable? ---------- */
function layerBroken(chars, lines) {
  const s = lines.map(l => l.text).join(' ');
  if (chars.length < 12) return true;
  const odd = (s.match(/[\ue005-\uf8ff\ufffd\u0530-\u058f\u10a0-\u10ff\u0700-\u074f]/g) || []).length; if (odd > s.length * .03) return true;
  const w = s.match(/[\u05d0-\u05ea]{2,}/g) || []; if (w.length < 15) return false;
  const a = w.filter(x => /[ךםןףץ]$/.test(x)).length, b = w.filter(x => /^[ךםןףץ]/.test(x)).length;
  return b > a * .15 || a / w.length < .05;
}

/* ---------- OCR ---------- */
let ocr = null;
async function ocrWorkers(langs, onLoad) {
  if (ocr && ocr.langs === langs) return ocr;
  if (ocr) await closeOcr();
  onLoad?.();
  const opt = { workerPath: V + 'worker.min.js', corePath: V.replace(/\/$/, ''), langPath: V + 'lang', gzip: true, cacheMethod: 'none', workerBlobURL: false };
  const main = langs.split('+')[0];
  const [page, cell, num, solo] = await Promise.all([createWorker(langs, 1, opt), createWorker(langs, 1, opt), createWorker('eng', 1, opt), createWorker(main, 1, opt)]);
  await solo.setParameters({ tessedit_pageseg_mode: '7', user_defined_dpi: '300' });
  await page.setParameters({ tessedit_pageseg_mode: '3', user_defined_dpi: '300' });
  await cell.setParameters({ tessedit_pageseg_mode: '6', user_defined_dpi: '300' });
  await num.setParameters({ tessedit_pageseg_mode: '7', user_defined_dpi: '300', tessedit_char_whitelist: '0123456789.,%/-:' });
  return ocr = { langs, main, page, cell, num, solo };
}
export async function closeOcr() { const o = ocr; ocr = null; if (o) await Promise.all([o.page.terminate(), o.cell.terminate(), o.num.terminate(), o.solo.terminate()]); }

function skewOf({ g, W, H }) { // degrees, from row-projection sharpness
  const pts = []; for (let y = 2; y < H - 2; y += 1) for (let x = 0; x < W; x += 3) if (g[y * W + x] < 110) pts.push(x, y);
  if (pts.length < 400) return 0; const st = Math.max(1, Math.floor(pts.length / 60000)) * 2;
  const score = d => { const t = Math.tan(d * Math.PI / 180), h = new Float64Array(H + 400); for (let i = 0; i < pts.length; i += st) { const y = Math.round(pts[i + 1] - pts[i] * t) + 200; if (y >= 0 && y < h.length) h[y]++; } let s = 0; for (let i = 1; i < h.length; i++) s += (h[i] - h[i - 1]) ** 2; return s; };
  let b = 0, bs = score(0); for (let d = -4; d <= 4.01; d += .25) { const s = score(d); if (s > bs * 1.02) { bs = s; b = d; } }
  for (let d = b - .2; d <= b + .21; d += .05) { const s = score(d); if (s > bs) { bs = s; b = d; } }
  return Math.abs(b) < .06 ? 0 : b;
}
const crop = (c, x, y, w, h, pad = 0, scale = 1, inv = false) => { const o = document.createElement('canvas'); o.width = Math.round(w * scale + pad * 2); o.height = Math.round(h * scale + pad * 2); const k = o.getContext('2d', { willReadFrequently: true }); k.fillStyle = '#fff'; k.fillRect(0, 0, o.width, o.height); if (inv) k.filter = 'invert(1)'; k.imageSmoothingQuality = 'high'; k.drawImage(c, x, y, w, h, pad, pad, w * scale, h * scale); return o; };
const tidy = s => s.replace(CTRL, '').replace(/(@[\w.\-]*\.)[lI1][lI1]$/, '$1il').replace(/\s+/g, ' ').replace(/([A-Za-z0-9])([.\-]) (?=[A-Za-z0-9]+(?:[.@]|\s|$))/g, (m, a, b, i, all) => all.includes('@') ? a + b : m).trim();
const digits = s => s.replace(/[^0-9]/g, '');

function inkBox(cv) { const { g, W, H } = grayOf(cv); let bg = med(Array.from({ length: 200 }, (_, i) => g[Math.floor(i * g.length / 200)])), x0 = W, x1 = 0, y0 = H, y1 = 0, n = 0; const inv = bg < 128; const col = new Uint16Array(W), row = new Uint16Array(H); for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if (Math.abs(g[y * W + x] - bg) > 70) { col[x]++; row[y]++; n++; } for (let x = 0; x < W; x++) if (col[x] > 1) { x0 = Math.min(x0, x); x1 = x; } for (let y = 0; y < H; y++) if (row[y] > 1) { y0 = Math.min(y0, y); y1 = y; } return { x0, x1, y0, y1, n, bg, inv, W, H }; }

function wipeRules(cv) { // remove leftovers of the table rules around a cell
  const { g, W, H } = grayOf(cv), bg = med(Array.from({ length: 200 }, (_, i) => g[Math.floor(i * g.length / 200)])), c = cv.getContext('2d'); c.fillStyle = `rgb(${bg},${bg},${bg})`;
  const ex = Math.min(16, H * .2 | 0), ey = Math.min(16, W * .12 | 0);
  for (const y of [...Array(ex).keys(), ...Array(ex).keys()].map((v, i) => i < ex ? v : H - 1 - v)) { let n = 0; for (let x = 0; x < W; x++) if (Math.abs(g[y * W + x] - bg) > 40) n++; if (n > W * .3) c.fillRect(0, y - 1, W, 3); }
  for (const x of [...Array(ey).keys(), ...Array(ey).keys()].map((v, i) => i < ey ? v : W - 1 - v)) { let n = 0; for (let y = 0; y < H; y++) if (Math.abs(g[y * W + x] - bg) > 40) n++; if (n > H * .6) c.fillRect(x - 1, 0, 3, H); }
}
async function readCell(cv, x, y, w, h, O) {
  const raw = crop(cv, x, y, w, h); wipeRules(raw); const k = inkBox(raw);
  if (k.n < 25 || k.x1 <= k.x0 || k.y1 <= k.y0) return { text: '', doubt: [], bg: k.bg };
  const m = 6, X = Math.max(0, k.x0 - m), Y = Math.max(0, k.y0 - m), CW = Math.min(k.W, k.x1 + m) - X, CH = Math.min(k.H, k.y1 + m) - Y;
  const lineH = CH < 80 ? CH : 45, sc = Math.min(2, Math.max(1, 48 / lineH)), img = crop(raw, X, Y, CW, CH, 30, sc, k.inv);
  const { data } = await O.cell.recognize(img, {}, { blocks: true, text: true });
  const lines = await fixLines(data, img, O), words = lines.flat(); let text = tidy(lines.map(orderWords).join(' ')); const doubt = [];
  // second reading with a digits-only reader for numbers
  const letters = (text.match(/[A-Za-z\u05d0-\u05ea\u0621-\u064a]/g) || []).length;
  const oneLine = CH < 75;
  if (!oneLine && /\d/.test(text) && letters <= 2) { // several numbers under each other
    const g = grayOf(crop(raw, X, Y, CW, CH, 0, 1, k.inv)), rows = []; let s = -1, z = 0;
    for (let y = 0; y <= g.H; y++) { let n = 0; if (y < g.H) for (let x = 0; x < g.W; x++) if (g.g[y * g.W + x] < 150) n++; if (n > 1) { if (s < 0) s = y; z = 0; } else if (s >= 0 && (++z > 5 || y === g.H)) { if (y - z - s > 8) rows.push([s, y - z + 1]); s = -1; z = 0; } }
    const r = []; for (const [a, b] of rows) r.push(await readNumber(raw, X, Y + Math.max(0, a - 4), CW, b - a + 8, k.inv, O));
    if (r.length && r.every(Boolean)) { text = r.map(q => q.text).join(' '); r.forEach(q => q.doubt && doubt.push(q.text)); } else doubt.push(text);
  } else if (oneLine && letters <= 2) {
    const n = await readNumber(raw, X, Y, CW, CH, k.inv, O);
    if (n) { if (n.text !== text) { text = n.text; } if (n.doubt) doubt.push(text); } else if (/\d/.test(text) || !text) doubt.push(text || '?');
  } else for (const q of words) if (q.conf < 62 || (/\d/.test(q.text) && q.conf < 80)) doubt.push(q.text);
  if (/^[₪$€\s]*0[₪$€\s]*$/.test(text) && /[₪$€]/.test(text) && !doubt.length) doubt.push(text);
  return { text, doubt, bg: k.bg };
}
async function fixLines(data, img, O) { // second opinion for weak or suspicious words
  const lines = (data.blocks || []).flatMap(b => b.paragraphs.flatMap(p => p.lines.map(l => l.words.filter(w => w.text.trim()).map(w => ({ text: tidy(w.text), conf: w.confidence, b: w.bbox }))))).filter(l => l.length);
  const rtlDoc = RTL.test(lines.map(l => l.map(w => w.text).join(' ')).join(' ')) && O.main !== 'eng';
  for (const l of lines) for (const w of l) {
    const odd = w.conf < 70 || (rtlDoc && w.text.length < 8 && !/[a-z]{4}/.test(w.text) && /^[^\u0590-\u06ff]*[A-Za-z]{2,}[^\u0590-\u06ff]*$/.test(w.text) && !/[@./]/.test(w.text) && w.conf < 97);
    if (!odd || O.main === 'eng') continue;
    const bw = w.b.x1 - w.b.x0, bh = w.b.y1 - w.b.y0; if (bw < 6 || bh < 6) continue;
    const c = crop(img, w.b.x0 - 4, w.b.y0 - 5, bw + 8, bh + 10, 24, Math.min(2, Math.max(1, 44 / bh)));
    const d = (await O.solo.recognize(c)).data, t = tidy(d.text);
    w.alt = t; w.altConf = d.confidence;
    if (t && (RTL.test(w.text) || !RTL.test(t) || /^[\u0590-\u06ff"'.,:()\-]+$/.test(t)) && (RTL.test(w.text) || !RTL.test(t) || w.text.length < 6 || d.confidence > 88) && d.confidence > w.conf + (RTL.test(t) && !RTL.test(w.text) ? -10 : 4) && t.length >= w.text.length - 2) { w.text = t; w.conf = d.confidence; }
  }
  // a lone bracket inside a word: complete order by position
  if (rtlDoc) for (const l of lines) for (const w of l) { const m = /^(\(?)(\d{1,3})([-\u2013])(\d{1,3})(\)?)$/.exec(w.text); if (m && +m[2] > +m[4]) { w.text = m[1] + m[4] + m[3] + m[2] + m[5]; w.conf = Math.min(w.conf, 60); } }
  return lines;
}
const rtlLine = ws => isRtlText(ws.map(w => w.text).join(' '));
const pairScan = t => { // printed brackets that were read mirrored
  if (/^[^()]*\)[^()]+\([^()]*$/.test(t)) t = t.replace(/\)([^()]+)\(/, '($1)');
  return t.replace(/\(([^()]*?)\s\(([A-Za-z0-9.\-%]+)(?=[\s,.]|$)(?![^(]*\))/g, '($1 $2)');
};
function orderWords(ws) { return pairScan(orderRaw(ws)); }
function orderRaw(ws) {
  if (!ws.some(w => RTL.test(w.text))) return [...ws].sort((a, b) => a.b.x0 - b.b.x0).map(w => w.text).join(' ');
  const s = [...ws].sort((a, b) => a.b.x0 - b.b.x0), n = s.length, k = s.map(w => RTL.test(w.text) ? 'R' : LAT.test(w.text) ? 'L' : DIG.test(w.text) ? 'N' : 'x'), runs = [];
  for (let i = 0; i < n;) { let j = i; if (k[i] === 'L' || k[i] === 'N') { while (j + 1 < n && (k[j + 1] === 'L' || k[j + 1] === 'N')) j++; if (!k.slice(i, j + 1).includes('L')) j = i; } runs.push(s.slice(i, j + 1)); i = j + 1; }
  return runs.reverse().flat().map(w => w.text).join(' ');
}
const wordsOf = d => (d.blocks || []).flatMap(b => b.paragraphs.flatMap(p => p.lines.flatMap(l => l.words.filter(w => w.text.trim()).map(w => ({ text: w.text.trim(), conf: w.confidence, b: w.bbox })))));
// split the ink into glyph groups; a leading/trailing symbol such as a shekel sign is read separately
async function readNumber(raw, X, Y, CW, CH, inv, O) {
  const base = crop(raw, X, Y, CW, CH, 0, 1, inv), { g, W, H } = grayOf(base), ink = new Uint8Array(W);
  for (let x = 0; x < W; x++) for (let y = 0; y < H; y++) if (g[y * W + x] < 150) { ink[x] = 1; break; }
  const parts = []; let s = -1, z = 0; const gapMin = Math.max(6, H * .2);
  for (let x = 0; x <= W; x++) { if (x < W && ink[x]) { if (s < 0) s = x; z = 0; } else if (s >= 0 && (++z > gapMin || x === W)) { parts.push([s, x - z + 1]); s = -1; z = 0; } }
  const got = [];
  for (const [a, b] of parts) {
    const im = crop(base, Math.max(0, a - 3), 0, b - a + 6, H, 30, Math.min(2.2, Math.max(1, 60 / H)));
    const n = (await O.num.recognize(im)).data, h = (await O.cell.recognize(im)).data;
    got.push({ n: n.text.trim(), nc: n.confidence, h: tidy(h.text), hc: h.confidence, w: b - a });
  }
  const isShekel = p => p.w < H * 1.5 && (/[₪]/.test(p.h) || /^(nw|w|n|m|ny|הש|ש|₪|0|ע|נ|ח|ש"ח|\W*)$/i.test(p.h)) && digits(p.n).length <= 2 && p.nc < 75;
  let cur = '', body = [], low = false;
  got.forEach((p, i) => { if ((i === 0 || i === got.length - 1) && got.length > 1 && isShekel(p)) { cur = '₪'; return; } if (!digits(p.n)) { body.push({ t: p.h, bad: true }); return; } const hd = digits(p.h), nd = digits(p.n); let t = p.n; if (hd !== nd) { low = true; if (hd && p.hc > p.nc + 15 && !/[א-ת]/.test(p.h)) t = p.h; } else if (/[%()+]/.test(p.h) && !/[א-תA-Za-z]/.test(p.h)) t = p.h; if (p.nc < 70 && p.hc < 70) low = true; body.push({ t }); });
  if (!body.length || body.some(b => b.bad)) return null;
  return { text: body.map(b => b.t).join(' ') + (cur ? ' ' + cur : ''), doubt: low, got };
}

// boldness from the picture, for text whose font does not say
function weigh(lines, G, k, lim = 1.27) {
  const m = lines.map(l => { const x0 = Math.max(0, Math.floor(l.x0 * k)), x1 = Math.min(G.W, Math.ceil(l.x1 * k)), y0 = Math.max(0, Math.floor(l.y0 * k)), y1 = Math.min(G.H, Math.ceil(l.y1 * k)); let s = 0, hi = 0, lo = 255, n = 0; for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { const v = G.g[y * G.W + x]; if (v > hi) hi = v; if (v < lo) lo = v; } if (hi - lo < 60) return null; const edge = G.g[y0 * G.W + x0] > (hi + lo) / 2; for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { const v = G.g[y * G.W + x]; s += (edge ? hi - v : v - lo) / (hi - lo); } n = l.text.replace(/[\s.,:;'"\-–|]/g, '').length; return n < 3 || (l.text.match(/[\u05d0-\u05ea\u0621-\u064a]/g) || []).length < 3 ? null : s / n / (l.size * k) ** 2; });
  const base = med(m.filter(v => v)); lines.forEach((l, i) => { if (m[i] && m[i] > base * lim) l.bold = true; }); return m.map(v => v && +(v / base).toFixed(2));
}
/* ---------- main ---------- */
function images(page, wPt, hPt, chars) {
  const m = P, M = m.pdfium, b = M.wasmExports.malloc(32), r = [], n = m.FPDFPage_CountObjects(page), K = 20;
  for (let i = 0; i < n; i++) {
    const o = m.FPDFPage_GetObject(page, i); if (m.FPDFPageObj_GetType(o) !== 3) continue;
    if (!m.FPDFPageObj_GetBounds(o, b, b + 4, b + 8, b + 12)) continue;
    const v = new DataView(M.HEAPU8.buffer), [l, bt, rr, t] = [0, 4, 8, 12].map(q => v.getFloat32(b + q, true));
    const pt = (x, y) => { m.FPDF_PageToDevice(page, 0, 0, Math.round(wPt * K), Math.round(hPt * K), 0, x, y, b + 16, b + 20); const q = new DataView(M.HEAPU8.buffer); return [q.getInt32(b + 16, true) / K, q.getInt32(b + 20, true) / K]; };
    const a = pt(l, t), z = pt(rr, bt), x0 = Math.max(0, Math.min(a[0], z[0])), x1 = Math.min(wPt, Math.max(a[0], z[0])), y0 = Math.max(0, Math.min(a[1], z[1])), y1 = Math.min(hPt, Math.max(a[1], z[1]));
    if (x1 - x0 < 22 || y1 - y0 < 16 || (x1 - x0) * (y1 - y0) > wPt * hPt * .6) continue;
    if (chars.filter(c => c.x0 > x0 && c.x1 < x1 && c.y0 > y0 && c.y1 < y1).length > 25) continue;
    if (r.some(q => q.x0 <= x0 + 2 && q.x1 >= x1 - 2 && q.y0 <= y0 + 2 && q.y1 >= y1 - 2)) continue;
    r.push({ type: 'i', x0, x1, y0, y1 });
  }
  M.wasmExports.free(b); return r;
}
const hex = c => c.map(v => Math.min(255, v).toString(16).padStart(2, '0')).join('').toUpperCase();
function bgAt(cv, x0, y0, x1, y1) { // cell background colour
  const w = Math.max(1, Math.round(x1 - x0 - 10)), h = Math.max(1, Math.round(y1 - y0 - 8)), d = cv.getContext('2d', { willReadFrequently: true }).getImageData(Math.round(x0 + 5), Math.round(y0 + 4), w, h).data, n = {}; let top = null;
  for (let i = 0; i < d.length; i += 4 * 7) { const k = (d[i] >> 2) + ',' + (d[i + 1] >> 2) + ',' + (d[i + 2] >> 2); const e = n[k] ||= { n: 0, c: [d[i], d[i + 1], d[i + 2]] }; if (++e.n > (top?.n || 0)) top = e; }
  return top ? top.c : [255, 255, 255];
}

const span = (ls, bs) => { const a = [...ls, ...bs.filter(b => b.type === 't')]; return a.length ? [Math.min(...a.map(q => q.x0)), Math.max(...a.map(q => q.x1))] : [0, 1]; };
function upright(pg) { // text drawn sideways: turn the page
  const m = P, tp = m.FPDFText_LoadPage(pg), n = Math.min(600, m.FPDFText_CountChars(tp)), v = [0, 0, 0, 0]; let c = 0;
  for (let i = 0; i < n; i++) { if (m.FPDFText_GetUnicode(tp, i) <= 32) continue; v[((Math.round(m.FPDFText_GetCharAngle(tp, i) / (Math.PI / 2)) % 4) + 4) % 4]++; c++; }
  m.FPDFText_ClosePage(tp); if (c < 12) return; const best = v.indexOf(Math.max(...v)); if (v[best] > c * .8 && best !== m.FPDFPage_GetRotation(pg)) m.FPDFPage_SetRotation(pg, best);
}
export async function convertPages(pdf, pageNos, { langs = 'heb+eng', onProgress = () => {}, isCancelled = () => false } = {}) {
  const m = P, pages = [];
  for (let q = 0; q < pageNos.length; q++) {
    if (isCancelled()) throw new PdfError('cancelled');
    onProgress({ page: q, total: pageNos.length, stage: 'read' });
    await new Promise(r => setTimeout(r));
    if (pdf.photos) { // a photo of a printed page
      const src = pdf.photos[pageNos[q]], [w, h] = pdf.sizes[pageNos[q]], big = document.createElement('canvas'); big.width = Math.round(w * 300 / 72); big.height = Math.round(h * 300 / 72); const x = big.getContext('2d', { willReadFrequently: true }); x.imageSmoothingQuality = 'high'; x.drawImage(src, 0, 0, big.width, big.height);
      pages.push({ no: pageNos[q] + 1, w, h, ...(await scanPage(null, w, h, langs, s => onProgress({ page: q, total: pageNos.length, ...s }), isCancelled, big)) }); continue;
    }
    const pg = m.FPDF_LoadPage(pdf.doc, pageNos[q]); if (!pg) throw new PdfError('badfile');
    upright(pg);
    const w = m.FPDF_GetPageWidthF(pg), h = m.FPDF_GetPageHeightF(pg);
    const chars = readChars(pg, w, h), rtl = isRtlText(chars.map(c => c.t).join(''));
    const lines = makeLines(chars, rtl);
    let res;
    if (chars.length === 0 && blank(render(pg, w, h, 50))) res = { blocks: [], mode: 'empty', rtl };
    else if (!layerBroken(chars, lines)) res = textPage(pg, w, h, chars, rtl);
    else res = await scanPage(pg, w, h, langs, s => onProgress({ page: q, total: pageNos.length, ...s }), isCancelled);
    m.FPDF_ClosePage(pg);
    pages.push({ no: pageNos[q] + 1, w, h, ...res });
  }
  const each = f => pages.forEach(p => p.blocks.forEach(b => b.type === 'p' ? f(b) : b.type === 't' && b.cells.forEach(c => c.paras.forEach(f))));
  each(p => { p.text = resolveBrackets(p.text).replace(/ +/g, ' ').trim(); });
  onProgress({ page: pageNos.length, total: pageNos.length, stage: 'done' });
  return pages;
}
const blank = c => { const { g } = grayOf(c); let n = 0; for (const v of g) if (v < 200) n++; return n < 12; };

function textPage(pg, w, h, chars, rtl) {
  const D = 150, z = 72 / D, cv = render(pg, w, h, D), G = grayOf(cv), tabs = findTables(G, chars.map(c => ({ x0: c.x0 / z, x1: c.x1 / z, y0: c.y0 / z, y1: c.y1 / z })));
  const inside = (c, t) => { const x = (c.x0 + c.x1) / 2 / z, y = (c.y0 + c.y1) / 2 / z; return x > t.x0 && x < t.x1 && y > t.y0 && y < t.y1; };
  const used = new Set(), all = [], blocks = [], imgs = images(pg, w, h, chars);
  const big = imgs.length ? render(pg, w, h, 220) : null;
  for (const t of tabs) {
    const cc = chars.filter(c => inside(c, t)); if (cc.length < 4) continue;
    if (med(t.ys.slice(1).map((y, i) => y - t.ys[i])) * z < med(cc.map(c => c.size)) * 1.05) continue;
    if (cc.filter(c => t.ys.some(y => y * z > c.y0 + (c.y1 - c.y0) * .22 && y * z < c.y1 - (c.y1 - c.y0) * .22)).length > cc.length * .15) continue;
    if (cc.filter(c => t.xs.some(x => x * z > c.x0 + 1 && x * z < c.x1 - 1)).length > cc.length * .2) continue; cc.forEach(c => used.add(c));
    const trtl = isRtlText(cc.map(c => c.t).join('')) || (rtl && !cc.some(c => LAT.test(c.t)));
    const cells = t.cells.map(k => { const kc = cc.filter(c => inside(c, k)), bg = bgAt(cv, k.x0, k.y0, k.x1, k.y1); const ls = makeLines(kc, trtl, false); all.push(...ls); return { ls, k, r: k.r, c: k.c, rs: k.rs, cs: k.cs, bg: hex(bg), paras: [] }; });
    blocks.push({ type: 't', x0: t.x0 * z, x1: t.x1 * z, y0: t.y0 * z, y1: t.y1 * z, xs: t.xs.map(x => x * z), ys: t.ys.map(y => y * z), nr: t.nr, nc: t.nc, cells, rtl: trtl });
  }
  for (const i of imgs) { const k = 220 / 72; i.canvas = crop(big, i.x0 * k, i.y0 * k, (i.x1 - i.x0) * k, (i.y1 - i.y0) * k); }
  // free text between tables/images keeps vertical order
  const free = makeLines(chars.filter(c => !used.has(c)), rtl), cuts = [...blocks.filter(b => b.type === 't'), ...imgs].sort((a, b) => a.y0 - b.y0), out = [];
  all.push(...free); if (all.some(l => !l.font)) weigh(all.filter(l => !l.font), G, D / 72);
  for (const b of blocks) for (const c of b.cells) { if (c.ls.length) c.paras = paragraphs(c.ls, b.rtl, c.k.x0 * z + 3, c.k.x1 * z - 3); delete c.ls; delete c.k; }
  const [pL, pR] = span(free, blocks); let rest = free; for (const c of cuts) { const up = rest.filter(l => (l.y0 + l.y1) / 2 < (c.type === 't' ? c.y0 : (c.y0 + c.y1) / 2)); rest = rest.filter(l => !up.includes(l)); out.push(...layout(up, rtl, pL, pR), c); }
  out.push(...layout(rest, rtl, pL, pR)); out.forEach(b => { if (b.type === 'p') b.col = hex(b.col); else if (b.cells) b.cells.forEach(c => c.paras.forEach(p => { if (Array.isArray(p.col)) p.col = hex(p.col); })); });
  return { blocks: out, mode: 'text', rtl };
}

async function scanPage(pg, w, h, langs, prog, isCancelled, ready) {
  const O = await ocrWorkers(langs, () => prog({ stage: 'load' }));
  prog({ stage: 'scan', part: 0 });
  let cv = ready || render(pg, w, h, 300); const half = () => { const c = document.createElement('canvas'); c.width = cv.width >> 1; c.height = cv.height >> 1; const k = c.getContext('2d', { willReadFrequently: true }); k.imageSmoothingQuality = 'high'; k.drawImage(cv, 0, 0, c.width, c.height); return c; };
  let sm = half(); const a = skewOf(grayOf(sm));
  if (a) { const c = document.createElement('canvas'); c.width = cv.width; c.height = cv.height; const k = c.getContext('2d', { willReadFrequently: true }); k.fillStyle = '#fff'; k.fillRect(0, 0, c.width, c.height); k.translate(c.width / 2, c.height / 2); k.rotate(-a * Math.PI / 180); k.drawImage(cv, -c.width / 2, -c.height / 2); cv = c; sm = half(); }
  const z = 72 / 300, tabs = findTables(grayOf(sm)), blocks = [], clean = crop(cv, 0, 0, cv.width, cv.height), kx = clean.getContext('2d');
  const total = tabs.reduce((s, t) => s + t.cells.length, 0) + 6; let done = 0;
  for (const t of tabs) {
    const cells = []; 
    for (const k of t.cells) {
      if (isCancelled()) throw new PdfError('cancelled');
      const r = await readCell(cv, k.x0 * 2 + 7, k.y0 * 2 + 7, (k.x1 - k.x0) * 2 - 14, (k.y1 - k.y0) * 2 - 14, O);
      const bg = r.bg < 225 ? hex(bgAt(sm, k.x0, k.y0, k.x1, k.y1)) : 'FFFFFF';
      cells.push({ r: k.r, c: k.c, rs: k.rs, cs: k.cs, bg, paras: r.text ? [{ type: 'p', text: r.text, doubt: r.doubt, size: 10, bold: false, n: 1, col: r.bg < 110 ? 'FFFFFF' : '000000', rtl: true }] : [] });
      prog({ stage: 'scan', part: ++done / total });
    }
    if (cells.every(c => !c.paras.length)) continue;
    const trtl = isRtlText(cells.flatMap(c => c.paras.map(p => p.text)).join(' ')); cells.forEach(c => c.paras.forEach(p => p.rtl = trtl));
    blocks.push({ type: 't', x0: t.x0 * 2 * z, x1: t.x1 * 2 * z, y0: t.y0 * 2 * z, y1: t.y1 * 2 * z, xs: t.xs.map(x => x * 2 * z), ys: t.ys.map(y => y * 2 * z), nr: t.nr, nc: t.nc, cells, rtl: trtl });
    kx.fillStyle = '#fff'; kx.fillRect(t.x0 * 2 - 8, t.y0 * 2 - 8, (t.x1 - t.x0) * 2 + 16, (t.y1 - t.y0) * 2 + 16);
  }
  const { data } = await O.page.recognize(clean, {}, { blocks: true, text: true }), lines = [];
  for (const l of await fixLines(data, clean, O)) {
    const ws = l.filter(x => x.conf > 4 || /[\u05d0-\u05ea0-9]{2}/.test(x.text)).map(x => ({ ...x, bbox: x.b, confidence: x.conf })); if (!ws.length) continue;
    const text = () => tidy(orderWords(ws)); if (!/[A-Za-z0-9\u05d0-\u05ea\u0621-\u06ff]/.test(text())) continue;
    if (ws.length > 2) { const e = rtlLine(ws) ? ws.reduce((a, b) => a.b.x0 > b.b.x0 ? a : b) : ws.reduce((a, b) => a.b.x0 < b.b.x0 ? a : b); if (/^[+*«»>¢©®°•\-]{1,2}$/.test(e.text)) { e.text = '•'; e.confidence = 99; } }
    const conf = ws.reduce((s, x) => s + x.confidence, 0) / ws.length; if (conf < 30 && text().length < 5) continue;
    const doubt = ws.filter(x => x.confidence < 62 || (/\d/.test(x.text) && x.confidence < 78)).map(x => x.text);
    const hs = ws.map(x => x.bbox.y1 - x.bbox.y0), bb = { x0: Math.min(...ws.map(x => x.bbox.x0)), x1: Math.max(...ws.map(x => x.bbox.x1)), y0: Math.min(...ws.map(x => x.bbox.y0)), y1: Math.max(...ws.map(x => x.bbox.y1)) };
    lines.push({ text: text(), doubt, x0: bb.x0 * z, x1: bb.x1 * z, y0: bb.y0 * z, y1: bb.y1 * z, rh: med(hs) * z, bold: false, col: '000000', font: '' });
  }
  const mh = med(lines.map(l => l.rh)); lines.forEach(l => l.size = l.rh * 1.25); const Gc = lines.length ? grayOf(clean) : null; if (lines.length > 2) weigh(lines, Gc, 300 / 72, 1.5); lines.forEach(l => { const s = l.rh * 1.25; l.size = Math.abs(l.rh - mh) < mh * .22 ? Math.round(mh * 1.25) : Math.round(s); l.size = Math.min(30, Math.max(8, l.size)); l.bold ||= l.rh > mh * 1.22; });
  const rtl = isRtlText(lines.map(l => l.text).join(' ') + blocks.flatMap(b => b.cells.flatMap(c => c.paras.map(p => p.text))).join(' '));
  const [pL, pR] = span(lines, blocks); let rest = lines; const out = []; for (const c of blocks.sort((x, y) => x.y0 - y.y0)) { const up = rest.filter(l => (l.y0 + l.y1) / 2 < c.y0); rest = rest.filter(l => !up.includes(l)); out.push(...layout(up, rtl, pL, pR), c); } out.push(...layout(rest, rtl, pL, pR));
  prog({ stage: 'scan', part: 1 });
  return { blocks: out, mode: 'scan', rtl };
}
