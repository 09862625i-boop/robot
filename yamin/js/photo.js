// Photos of pages: straightening the light, and saving them as a PDF. All on the device.
import { strToU8 } from '../vendor/fflate.js';
const mk = (w, h) => { const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(w)); c.height = Math.max(1, Math.round(h)); return c; };
const ctx = c => c.getContext('2d', { willReadFrequently: true });
export async function readPhoto(file) {
  const b = await createImageBitmap(file, { imageOrientation: 'from-image' }), k = Math.min(1, 3500 / Math.max(b.width, b.height)), c = mk(b.width * k, b.height * k), x = ctx(c);
  x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height); x.imageSmoothingQuality = 'high'; x.drawImage(b, 0, 0, c.width, c.height); b.close(); return c;
}
export function rotate(c) { const o = mk(c.height, c.width), x = ctx(o); x.translate(o.width, 0); x.rotate(Math.PI / 2); x.drawImage(c, 0, 0); return o; }
export function clean(c) { // removes shadows and paper tint, keeps ink colours
  const W = c.width, H = c.height, sw = Math.max(8, Math.round(W / 24)), sh = Math.max(8, Math.round(H / 24)), s = mk(sw, sh), sx = ctx(s); sx.imageSmoothingQuality = 'high'; sx.drawImage(c, 0, 0, sw, sh);
  const im = sx.getImageData(0, 0, sw, sh); let d = im.data;
  for (let p = 0; p < 3; p++) { const o = new Uint8ClampedArray(d); for (let y = 0; y < sh; y++) for (let x = 0; x < sw; x++) for (let q = 0; q < 3; q++) { let m = 0; for (let a = -1; a < 2; a++) for (let b = -1; b < 2; b++) { const Y = y + a, X = x + b; if (Y >= 0 && X >= 0 && Y < sh && X < sw) m = Math.max(m, d[(Y * sw + X) * 4 + q]); } o[(y * sw + x) * 4 + q] = m; } d = o; }
  im.data.set(d); sx.putImageData(im, 0, 0); const bg = mk(W, H), bx = ctx(bg); bx.imageSmoothingQuality = 'high'; bx.filter = 'blur(' + Math.round(W / 60) + 'px)'; bx.drawImage(s, 0, 0, W, H); bx.filter = 'none';
  const B = bx.getImageData(0, 0, W, H).data, x = ctx(c), I = x.getImageData(0, 0, W, H), D = I.data;
  for (let i = 0; i < D.length; i += 4) for (let q = 0; q < 3; q++) { const v = D[i + q] * 255 / Math.max(50, B[i + q]); D[i + q] = (v - 45) * 255 / 180; }
  const o = mk(W, H); ctx(o).putImageData(I, 0, 0); return o;
}
export const pageSize = c => { const land = c.width > c.height, k = 842 / Math.max(c.width, c.height), w = c.width * k, h = c.height * k, f = Math.min(1, 595 / Math.min(w, h)); return land ? [w * f, h * f] : [w * f, h * f]; };
export async function toPdf(canvases) {
  const parts = [], off = []; let len = 0; const put = u => { if (typeof u === 'string') u = strToU8(u, true); parts.push(u); len += u.length; }, obj = (n, body) => { off[n] = len; put(`${n} 0 obj\n`); body(); put('\nendobj\n'); };
  put('%PDF-1.4\n%\xe2\xe3\xcf\xd3\n'); const N = canvases.length;
  obj(1, () => put('<</Type/Catalog/Pages 2 0 R>>')); obj(2, () => put(`<</Type/Pages/Count ${N}/Kids[${canvases.map((_, i) => `${3 + i * 3} 0 R`).join(' ')}]>>`));
  for (let i = 0; i < N; i++) {
    const c = canvases[i], [w, h] = pageSize(c).map(v => +v.toFixed(2)), n = 3 + i * 3, jpg = new Uint8Array(await (await new Promise(r => c.toBlob(r, 'image/jpeg', .85))).arrayBuffer()), st = `q ${w} 0 0 ${h} 0 0 cm /I Do Q`;
    obj(n, () => put(`<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${w} ${h}]/Resources<</XObject<</I ${n + 1} 0 R>>>>/Contents ${n + 2} 0 R>>`));
    obj(n + 1, () => { put(`<</Type/XObject/Subtype/Image/Width ${c.width}/Height ${c.height}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${jpg.length}>>stream\n`); put(jpg); put('\nendstream'); });
    obj(n + 2, () => put(`<</Length ${st.length}>>stream\n${st}\nendstream`));
  }
  const x = len, T = 3 + N * 3; put(`xref\n0 ${T}\n0000000000 65535 f \n` + Array.from({ length: T - 1 }, (_, i) => String(off[i + 1]).padStart(10, '0') + ' 00000 n \n').join('') + `trailer<</Size ${T}/Root 1 0 R>>\nstartxref\n${x}\n%%EOF`);
  const out = new Uint8Array(len); let p = 0; for (const u of parts) { out.set(u, p); p += u.length; } return out;
}
