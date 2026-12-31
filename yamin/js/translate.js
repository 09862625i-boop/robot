// Translation with the browser's own on-device translator (Translator API). No text leaves the computer.
export const LANGS = { he: 'עברית', en: 'English', ar: 'العربية', ru: 'Русский', fr: 'Français', es: 'Español', de: 'Deutsch', uk: 'Українська', am: 'አማርኛ' };
export const canTranslate = () => 'Translator' in self;
const RTL = new Set(['he', 'ar']), LET = /\p{L}{2,}/u, paras = pages => pages.flatMap(p => p.blocks.flatMap(b => b.type === 'p' ? [b] : b.type === 't' ? b.cells.flatMap(c => c.paras) : []));
async function sourceOf(text) {
  const n = r => (text.match(r) || []).length, s = [['he', n(/[\u05d0-\u05ea]/g)], ['ar', n(/[\u0621-\u064a]/g)], ['ru', n(/[\u0400-\u04ff]/g)], ['en', n(/[A-Za-z]/g)]].sort((a, b) => b[1] - a[1])[0][0];
  if ((s === 'en' || s === 'ru') && 'LanguageDetector' in self) try { const d = await LanguageDetector.create(), r = await d.detect(text.slice(0, 3000)); if (r[0]?.confidence > .5 && r[0].detectedLanguage !== 'und') return r[0].detectedLanguage.split('-')[0]; } catch { }
  return s;
}
const copy = pages => pages.map(p => ({ ...p, blocks: p.blocks.map(b => b.type === 't' ? { ...b, cells: b.cells.map(c => ({ ...c, paras: c.paras.map(q => ({ ...q })) })) } : { ...b }) }));
function flip(b) { const a = b.xs[0] + b.xs[b.xs.length - 1]; b.xs = b.xs.map(x => a - x).reverse(); b.cells.forEach(c => c.c = b.nc - c.c - c.cs); b.rtl = !b.rtl; }
export async function translatePages(pages, target, onProgress, stopped) {
  const out = copy(pages), ps = paras(out).filter(p => LET.test(p.text)), src = await sourceOf(ps.map(p => p.text).join('\n')); if (src === target) return { same: true };
  if (await Translator.availability({ sourceLanguage: src, targetLanguage: target }) === 'unavailable') return { unavailable: true };
  const tr = await Translator.create({ sourceLanguage: src, targetLanguage: target, monitor(m) { m.addEventListener('downloadprogress', e => onProgress({ load: e.loaded })); } }), rtl = RTL.has(target);
  try { for (let i = 0; i < ps.length; i++) { if (stopped()) return { stopped: true }; onProgress({ a: i + 1, b: ps.length }); const p = ps[i], parts = p.text.split('\t'), r = []; for (const x of parts) r.push(LET.test(x) ? (await tr.translate(x)).trim() : x); p.text = r.join('\t'); p.doubt = []; } } finally { tr.destroy?.(); }
  for (const pg of out) { pg.rtl = rtl; for (const b of pg.blocks) { if (b.type === 'p') b.rtl = rtl; else if (b.type === 't') { if (!!b.rtl !== rtl) flip(b); b.cells.forEach(c => c.paras.forEach(q => q.rtl = rtl)); } } }
  return { pages: out };
}
