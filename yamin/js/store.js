// Free quota and Microsoft Store purchases (Digital Goods API). Prices come from the Store.
export const FREE_PAGES = 2, TRIAL_DAYS = 4, ITEMS = { monthly: 'yamin_monthly', yearly: 'yamin_yearly' };
const STORE = 'https://store.microsoft.com/billing', DAY = 864e5;
const get = k => { try { return JSON.parse(localStorage.getItem(k)); } catch { return null; } }, set = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { } };
const today = () => { const d = new Date(); return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate(); };
let pro = false, svc = null, mem = { d: '', n: 0 };
export const isPro = () => pro;
// Full trial without a card: starts with the first conversion, counted on this computer.
let tmem = null;
const trial = () => { const x = get('yamin.trial') || tmem; if (!x) return null; const m = Math.max(x.m || 0, Date.now()); if (m > (x.m || 0) + 6e4) { x.m = m; tmem = x; set('yamin.trial', x); } return { s: x.s, m }; };
export const trialState = () => { const x = trial(); if (!x) return { on: true, fresh: true, days: TRIAL_DAYS }; const left = x.s + TRIAL_DAYS * DAY - x.m; return { on: left > 0, days: Math.max(0, Math.ceil(left / DAY)) }; };
export const unlimited = () => pro || trialState().on;
export const askedToday = () => { const d = get('yamin.asked') === today(); set('yamin.asked', today()); return d; };
export const TERMS = '2026-12-31';
export const agreed = () => get('yamin.terms')?.v === TERMS; export const agree = () => set('yamin.terms', { v: TERMS, t: new Date().toISOString() });
export const askRating = () => !get('yamin.norate'); export const stopRating = () => set('yamin.norate', true);
const quota = () => { const q = get('yamin.quota') || mem; return q.d === today() ? q : { d: today(), n: 0 }; };
export const pagesLeft = () => unlimited() ? Infinity : Math.max(0, FREE_PAGES - quota().n);
export const usePages = n => { if (pro) return; if (n && !get('yamin.trial') && !tmem) { tmem = { s: Date.now(), m: Date.now() }; set('yamin.trial', tmem); } if (trialState().on) return; const q = quota(); q.n += n; mem = q; set('yamin.quota', q); };
async function service() { if (svc) return svc; if (!('getDigitalGoodsService' in window)) return null; try { return svc = await window.getDigitalGoodsService(STORE); } catch { return null; } }
export async function refresh() {
  const saved = get('yamin.pro'), s = await service();
  if (s) { try { pro = (await s.listPurchases()).some(p => Object.values(ITEMS).includes(p.itemId)); set('yamin.pro', pro ? { t: Date.now() } : null); return pro; } catch { /* offline: use the grace period below */ } }
  return pro = !!(saved && Date.now() - saved.t < 14 * DAY);
}
export async function offers() { const s = await service(); if (!s) return null; try { const d = await s.getDetails(Object.values(ITEMS)); return Object.fromEntries(Object.entries(ITEMS).map(([k, id]) => [k, d.find(x => x.itemId === id)]).filter(e => e[1])); } catch { return null; } }
export async function item(id) { const s = await service(); if (!s) return null; try { return (await s.getDetails([id])).find(x => x.itemId === id) || null; } catch { return null; } }
export async function unspent(id) { const s = await service(); if (!s) return []; try { return (await s.listPurchases()).filter(p => p.itemId === id); } catch { return []; } }
export async function consume(token) { const s = await service(); await s?.consume(token); }
export async function pay(item) { try { const res = await new PaymentRequest([{ supportedMethods: STORE, data: { sku: item.itemId } }]).show(); await res.complete('success'); return true; } catch { return false; } }
export async function buy(item) {
  const r = new PaymentRequest([{ supportedMethods: STORE, data: { sku: item.itemId } }]);
  let res; try { res = await r.show(); } catch { return false; }
  await res.complete('success'); await refresh(); if (!pro) { pro = true; set('yamin.pro', { t: Date.now() }); } return true;
}
