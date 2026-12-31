// סביבת בדיקה מקומית: D1 מדומה מעל sqlite, בינה מלאכותית מדומה
import { DatabaseSync } from 'node:sqlite'; import fs from 'fs'; import worker from './worker.js';
export function make(o = {}) {
  const db = new DatabaseSync(':memory:'); db.exec(fs.readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
  const st = (q, a = []) => ({ bind: (...x) => st(q, x), first: async () => db.prepare(q).get(...a) || null, run: async () => ({ meta: { changes: Number(db.prepare(q).run(...a).changes) } }) });
  const ai = { calls: 0, mode: 'ok' };
  const env = { ORIGIN: 'http://localhost:8134', MODEL: 'test', AI_KEY: 'k', DAY_CAP: 50, PACK_ITEM: 'yamin_hand_10', PACK_PAGES: 10, DB: { prepare: q => st(q), batch: async l => { const r = []; db.exec('BEGIN'); for (const s of l) r.push(await s.run()); db.exec('COMMIT'); return r; } }, VERIFY: async (i, t) => ({ ok: t.startsWith('good') }), FETCH: async () => { ai.calls++; if (ai.mode === 'bad') return new Response('x', { status: 500 }); return Response.json({ candidates: [{ finishReason: ai.mode === 'cut' ? 'MAX_TOKENS' : 'STOP', content: { parts: [{ text: JSON.stringify({ lines: [{ text: 'שלום לכולם, הפגישה ביום שלישי', unsure: [] }, { text: 'יש להביא 24 מחברות', unsure: ['24', 'לא קיים'] }, { text: '', unsure: [] }, { text: 'תודה, [?]', unsure: ['[?]'] }] }) }] } }] }); }, ...o };
  return { env, ai, db, call: async (p, body, origin = env.ORIGIN) => { const r = await worker.fetch(new Request('http://x/api/' + p, { method: 'POST', headers: { origin, 'content-type': 'application/json' }, body: JSON.stringify(body) }), env); return { s: r.status, ...(await r.json()) }; } };
}
