// Free quota and Microsoft Store purchases (Digital Goods API). Prices come from the Store.
export const FREE_PAGES = 5, ITEMS = { monthly: 'yamin_monthly', yearly: 'yamin_yearly', once: 'yamin_lifetime' };
const STORE = 'https://store.microsoft.com/billing', DAY = 864e5;
const get = k => { try { return JSON.parse(localStorage.getItem(k)); } catch { return null; } }, set = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { } };
const today = () => { const d = new Date(); return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate(); };
let pro = false, svc = null, mem = { d: '', n: 0 };
export const isPro = () => pro;
const quota = () => { const q = get('yamin.quota') || mem; return q.d === today() ? q : { d: today(), n: 0 }; };
export const pagesLeft = () => pro ? Infinity : Math.max(0, FREE_PAGES - quota().n);
export const usePages = n => { if (pro) return; const q = quota(); q.n += n; mem = q; set('yamin.quota', q); };
async function service() { if (svc) return svc; if (!('getDigitalGoodsService' in window)) return null; try { return svc = await window.getDigitalGoodsService(STORE); } catch { return null; } }
export async function refresh() {
  const saved = get('yamin.pro'), s = await service();
  if (s) { try { pro = (await s.listPurchases()).some(p => Object.values(ITEMS).includes(p.itemId)); set('yamin.pro', pro ? { t: Date.now() } : null); return pro; } catch { /* offline: use the grace period below */ } }
  return pro = !!(saved && Date.now() - saved.t < 14 * DAY);
}
export async function offers() { const s = await service(); if (!s) return null; try { const d = await s.getDetails(Object.values(ITEMS)); return Object.fromEntries(Object.entries(ITEMS).map(([k, id]) => [k, d.find(x => x.itemId === id)]).filter(e => e[1])); } catch { return null; } }
export async function buy(item) {
  const r = new PaymentRequest([{ supportedMethods: STORE, data: { sku: item.itemId } }]);
  let res; try { res = await r.show(); } catch { return false; }
  await res.complete('success'); await refresh(); if (!pro) { pro = true; set('yamin.pro', { t: Date.now() }); } return true;
}
