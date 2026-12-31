// Handwriting to text: the only feature that sends anything out, and only after the user agrees for that file.
import { HAND } from './config.js';
import * as S from './store.js';
const get = k => { try { return JSON.parse(localStorage.getItem(k)); } catch { return null; } }, set = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { } };
export const enabled = () => !!HAND.api;
async function post(p, body) { let r, d; try { r = await fetch(HAND.api + '/' + p, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body), signal: AbortSignal.timeout(120000) }); d = await r.json(); } catch { throw Object.assign(new Error('offline'), { code: 'offline' }); } if (!r.ok) throw Object.assign(new Error(d.error), { code: d.error }); return d; }
export async function balance() { await settle().catch(() => { }); const w = get('yamin.wallet'); return w ? (await post('balance', { wallet: w })).balance : 0; }
export const offer = () => S.item(HAND.item);
export async function settle() { // turns paid purchases into pages; safe to repeat
  for (const p of await S.unspent(HAND.item)) { const r = await post('credit', { itemId: HAND.item, token: p.purchaseToken, wallet: get('yamin.wallet') || undefined }); set('yamin.wallet', r.wallet); await S.consume(p.purchaseToken); }
}
export async function buy(item) { const ok = await S.pay(item); if (ok) await settle(); return ok; }
const jpeg = c => { const k = Math.min(1, 2200 / Math.max(c.width, c.height)), o = document.createElement('canvas'); o.width = Math.round(c.width * k); o.height = Math.round(c.height * k); const x = o.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, o.width, o.height); x.imageSmoothingQuality = 'high'; x.drawImage(c, 0, 0, o.width, o.height); return o.toDataURL('image/jpeg', .88).split(',')[1]; };
export async function read(canvas, [w, h]) {
  const { lines } = await post('read', { wallet: get('yamin.wallet'), image: jpeg(canvas) }), all = lines.map(l => l.text).join(' '), rtl = (all.match(/[\u0590-\u06ff]/g) || []).length >= (all.match(/[A-Za-z]/g) || []).length * .4; let y = 50;
  const blocks = []; for (const l of lines) { if (!l.text.trim()) { y += 10; continue; } blocks.push({ type: 'p', text: l.text, doubt: l.unsure, size: 12, bold: false, n: 1, col: '000000', font: '', rtl, indent: 0, x0: 50, x1: w - 50, y0: y, y1: y + 14 }); y += 19; }
  return { w, h, mode: 'handtext', rtl, blocks };
}
