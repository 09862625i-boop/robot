// Builds .docx and .xlsx files from the engine's blocks.
import { zipSync, strToU8 } from '../vendor/fflate.js';
const esc = s => String(s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\ufffe\uffff]/g, '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const RTL = /[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc]/, tw = pt => Math.round(pt * 20);
const HEAD = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n';
const fontOf = f => /david/i.test(f) ? 'David' : /times|frank|nimbus rom|serif(?!.*sans)/i.test(f) && !/sans/i.test(f) ? 'Times New Roman' : /calibri|carlito/i.test(f) ? 'Calibri' : /tahoma/i.test(f) ? 'Tahoma' : /miriam/i.test(f) ? 'Miriam' : /courier|mono/i.test(f) ? 'Courier New' : 'Arial';
const lum = h => { const v = parseInt(h || '000000', 16); return (v >> 16) * .3 + ((v >> 8) & 255) * .59 + (v & 255) * .11; };

function runs(p, mark, bg) {
  const font = fontOf(p.font || ''), size = Math.max(12, Math.round((p.size || 11) * 2)); let col = p.col || '000000';
  if (lum(col) > 200 && lum(bg || 'FFFFFF') > 200) col = '000000';
  const pr = (rtl, hl) => `<w:rPr><w:rFonts w:ascii="${font}" w:hAnsi="${font}" w:cs="${font}"/>${p.bold ? '<w:b/><w:bCs/>' : ''}${lum(col) > 45 ? `<w:color w:val="${col}"/>` : ''}<w:sz w:val="${size}"/><w:szCs w:val="${size}"/>${hl ? '<w:highlight w:val="yellow"/>' : ''}${rtl ? '<w:rtl/>' : ''}</w:rPr>`;
  let parts = [[p.text, false]];
  if (mark) for (const d of new Set(p.doubt || [])) if (d) parts = parts.flatMap(([t, h]) => { if (h) return [[t, h]]; const i = t.indexOf(d); return i < 0 ? [[t, h]] : [[t.slice(0, i), false], [d, true], [t.slice(i + d.length), false]]; });
  let o = '';
  for (const [t, h] of parts) for (const seg of t.match(p.rtl ? /[A-Za-z\u00c0-\u052f](?:[\w@.\/&:+\-\u00c0-\u052f ]*[\w\u00c0-\u052f])?|\t|[^A-Za-z\u00c0-\u052f\t]+/g : /\t|[^\t]+/g) || []) {
    o += seg === '\t' ? `<w:r>${pr(p.rtl, h)}<w:tab/></w:r>` : `<w:r>${pr(p.rtl && !/^[A-Za-z\u00c0-\u052f]/.test(seg), h)}<w:t xml:space="preserve">${esc(seg)}</w:t></w:r>`;
  }
  return o;
}
function para(p, { before = 0, mark, bg, width, brk } = {}) {
  const tabs = p.text.includes('\t') ? `<w:tabs><w:tab w:val="right" w:pos="${tw(width || 450)}"/></w:tabs>` : '';
  const ind = !p.center && p.indent > 9 && p.indent < 220 && width ? `<w:ind w:left="${tw(p.indent)}"/>` : '';
  return `<w:p><w:pPr>${brk ? '<w:pageBreakBefore/>' : ''}${tabs}${p.rtl ? '<w:bidi/>' : ''}<w:spacing w:before="${tw(before)}" w:after="0"/>${ind}${p.center ? '<w:jc w:val="center"/>' : ''}</w:pPr>${runs(p, mark, bg)}</w:p>`;
}
function table(b, mark) {
  const wide = b.x1 - b.x0 < 300 ? 1.12 : 1, W = b.xs.slice(1).map((x, i) => tw((x - b.xs[i]) * wide)), cols = b.rtl ? [...W].reverse() : W, bd = b.plain ? 'nil' : 'single', side = n => `<w:${n} w:val="${bd}" w:sz="4" w:space="0" w:color="808080"/>`;
  let o = `<w:tbl><w:tblPr>${b.rtl ? '<w:bidiVisual/>' : ''}<w:tblW w:w="${W.reduce((a, c) => a + c, 0)}" w:type="dxa"/><w:tblBorders>${['top', 'left', 'bottom', 'right', 'insideH', 'insideV'].map(side).join('')}</w:tblBorders><w:tblLayout w:type="fixed"/><w:tblCellMar><w:left w:w="40" w:type="dxa"/><w:right w:w="40" w:type="dxa"/></w:tblCellMar></w:tblPr><w:tblGrid>${cols.map(w => `<w:gridCol w:w="${w}"/>`).join('')}</w:tblGrid>`;
  for (let r = 0; r < b.nr; r++) {
    let row = b.cells.filter(c => c.r <= r && c.r + c.rs > r).sort((x, y) => x.c - y.c); if (b.rtl) row.reverse();
    o += `<w:tr><w:trPr><w:trHeight w:val="${tw(Math.max(8, b.ys[r + 1] - b.ys[r]) * .9)}" w:hRule="atLeast"/></w:trPr>`;
    for (const c of row) {
      const w = W.slice(c.c, c.c + c.cs).reduce((a, v) => a + v, 0), first = c.r === r;
      o += `<w:tc><w:tcPr><w:tcW w:w="${w}" w:type="dxa"/>${c.cs > 1 ? `<w:gridSpan w:val="${c.cs}"/>` : ''}${c.rs > 1 ? (first ? '<w:vMerge w:val="restart"/>' : '<w:vMerge/>') : ''}${c.bg && lum(c.bg) < 251 ? `<w:shd w:val="clear" w:color="auto" w:fill="${c.bg}"/>` : ''}<w:vAlign w:val="center"/></w:tcPr>`;
      o += first && c.paras.length ? c.paras.map(p => para({ ...p, rtl: b.rtl }, { mark, bg: c.bg })).join('') : `<w:p><w:pPr>${b.rtl ? '<w:bidi/>' : ''}<w:spacing w:before="0" w:after="0"/></w:pPr></w:p>`;
      o += '</w:tc>';
    }
    o += '</w:tr>';
  }
  return o + '</w:tbl>';
}
const b64 = u => Uint8Array.from(atob(u.split(',')[1]), c => c.charCodeAt(0));

export function toDocx(pages, { mark = true, title = '' } = {}) {
  const files = {}, rels = []; let body = '', img = 0, prevSect = '';
  const live = pages.filter(p => p.blocks.length);
  live.forEach((pg, pi) => {
    const bs = pg.blocks, x0 = Math.min(...bs.map(b => b.x0)), x1 = Math.max(...bs.map(b => b.x1)), y0 = Math.min(...bs.map(b => b.y0));
    const cl = (v, a, z) => Math.max(a, Math.min(z, v)), mg = { l: cl(x0 - 2, 22, 100), r: cl(pg.w - x1 - 2, 22, 100), t: cl(y0 - 4, 22, 90), b: 28 }, width = pg.w - mg.l - mg.r;
    const sect = `<w:sectPr>${'<w:type w:val="nextPage"/>'}<w:pgSz w:w="${tw(pg.w)}" w:h="${tw(pg.h)}"${pg.w > pg.h ? ' w:orient="landscape"' : ''}/><w:pgMar w:top="${tw(mg.t)}" w:right="${tw(mg.r)}" w:bottom="${tw(mg.b)}" w:left="${tw(mg.l)}" w:header="300" w:footer="300" w:gutter="0"/>${pg.rtl ? '<w:bidi/>' : ''}</w:sectPr>`;
    if (pi) body += `<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="20" w:lineRule="exact"/>${prevSect}</w:pPr></w:p>`; prevSect = sect;
    let y = y0, last = '';
    for (const b of bs) {
      const gap = Math.max(0, Math.min(36, b.y0 - y)) * .8; y = Math.max(y, b.y1);
      if (b.type === 'p') body += para(b, { before: last === 't' ? Math.max(4, gap) : gap, mark, width });
      else if (b.type === 't') { if (last === 't' || gap > 3) body += `<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="${tw(Math.max(3, gap))}" w:lineRule="exact"/></w:pPr></w:p>`; body += table(b, mark); }
      else if (b.canvas) {
        const n = ++img, cx = Math.round((b.x1 - b.x0) * 12700), cy = Math.round((b.y1 - b.y0) * 12700), c = (b.x0 + b.x1) / 2, jc = Math.abs(c - pg.w / 2) < pg.w * .08 ? 'center' : (c > pg.w / 2) === pg.rtl ? 'left' : 'right';
        files[`word/media/image${n}.png`] = b64(b.canvas.toDataURL('image/png')); rels.push(`<Relationship Id="rImg${n}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image${n}.png"/>`);
        body += `<w:p><w:pPr>${pg.rtl ? '<w:bidi/>' : ''}<w:spacing w:before="${tw(gap)}" w:after="0"/><w:jc w:val="${jc}"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="${cx}" cy="${cy}"/><wp:docPr id="${n}" name="Image ${n}"/><a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:nvPicPr><pic:cNvPr id="${n}" name="image${n}.png"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="rImg${n}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${cx}" cy="${cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>`;
      }
      last = b.type;
    }
    if (last === 't') body += '<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="20" w:lineRule="exact"/></w:pPr></w:p>';
  });
  if (!live.length) { body = '<w:p/>'; prevSect = '<w:sectPr/>'; }
  files['[Content_Types].xml'] = strToU8(HEAD + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>');
  files['_rels/.rels'] = strToU8(HEAD + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>');
  files['docProps/core.xml'] = strToU8(HEAD + `<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>${esc(title)}</dc:title></cp:coreProperties>`);
  files['word/styles.xml'] = strToU8(HEAD + '<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/><w:sz w:val="22"/><w:szCs w:val="22"/><w:lang w:val="en-US" w:bidi="he-IL"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style></w:styles>');
  files['word/_rels/document.xml.rels'] = strToU8(HEAD + `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rSt" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>${rels.join('')}</Relationships>`);
  files['word/document.xml'] = strToU8(HEAD + `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"><w:body>${body}${prevSect.replace('nextPage', 'nextPage')}</w:body></w:document>`);
  return zipSync(files, { level: 6 });
}

/* ---------- Excel ---------- */
const colName = i => { let s = ''; for (i++; i; i = Math.floor((i - 1) / 26)) s = String.fromCharCode(65 + (i - 1) % 26) + s; return s; };
export function numberOf(t) { // -> {v, f} or null. Long codes, phones and ids stay as text.
  let s = t.replace(/[\u200e\u200f]/g, '').trim(), neg = false, cur = '', pct = false;
  if (/^\(.*\)$/.test(s)) { neg = true; s = s.slice(1, -1).trim(); }
  const c = /[₪$€£]/.exec(s); if (c) { cur = c[0]; s = s.replace(c[0], '').trim(); }
  if (/%/.test(s)) { pct = true; s = s.replace('%', '').trim(); }
  if (/^[-\u2212]/.test(s)) { neg = !neg; s = s.slice(1).trim(); } else if (/-$/.test(s)) { neg = !neg; s = s.slice(0, -1).trim(); }
  if (!/^(\d{1,3}(,\d{3})+|\d{1,8})(\.\d+)?$/.test(s) || /^0\d/.test(s)) return null;
  const dec = (s.split('.')[1] || '').length; let v = Number(s.replace(/,/g, '')); if (neg) v = -v; if (pct) v = Number((v / 100).toFixed(dec + 4));
  return { v, dec, pct, cur, sep: s.includes(',') };
}
export function tablesForExcel(pages, names) {
  const out = []; let prev = null;
  for (const pg of pages) {
    let k = 0; const last = pg.blocks.filter(b => b.type === 't').length;
    for (const b of pg.blocks) {
      if (b.type !== 't') continue; k++;
      const rows = Array.from({ length: b.nr }, () => Array(b.nc).fill(null)), merges = [];
      for (const c of b.cells) { const col = b.rtl ? b.nc - c.c - c.cs : c.c; rows[c.r][col] = { t: c.paras.map(p => p.text).join('\n'), doubt: c.paras.some(p => p.doubt?.length), bg: c.bg, bold: c.paras.some(p => p.bold), col: c.paras[0]?.col }; if (c.cs > 1 || c.rs > 1) merges.push([c.r, col, c.r + c.rs - 1, col + c.cs - 1]); }
      const key = r => (r || []).map(c => c?.t || '').join('|'), widths = b.xs.slice(1).map((x, i) => x - b.xs[i]); if (b.rtl) widths.reverse();
      if (prev && k === 1 && prev.page === pg.no - 1 && prev.nc === b.nc && key(prev.rows[0]) === key(rows[0]) && !merges.length) { prev.rows.push(...rows.slice(1)); prev.page = pg.no; prev = last === 1 ? prev : null; continue; }
      const t = { name: names(pg.no, k), rows, merges, widths, nc: b.nc, rtl: b.rtl, page: pg.no }; out.push(t); prev = k === last ? t : null;
    }
  }
  if (!out.length) { const rows = pages.flatMap(p => p.blocks.filter(b => b.type === 'p').map(b => b.text.split('\t').map(t => ({ t, doubt: !!b.doubt?.length })))); out.push({ name: names(0, 0), rows, merges: [], widths: [420], nc: Math.max(1, ...rows.map(r => r.length)), rtl: pages.some(p => p.rtl) }); }
  return out;
}
export function toXlsx(pages, { mark = true, names = (p, k) => `Page ${p} (${k})` } = {}) {
  const tabs = tablesForExcel(pages, names), files = {}, xfs = ['0|0|0|0'], fills = ['', ''], fmts = [], fonts = ['0|000000'];
  const idx = (a, v) => { let i = a.indexOf(v); if (i < 0) i = a.push(v) - 1; return i; };
  const style = (c, n) => { let f = 0; if (n) { const d = n.dec ? '.' + '0'.repeat(n.dec) : ''; const code = n.pct ? '0' + d + '%' : (n.sep || n.cur ? '#,##0' : '0') + d + (n.cur ? ` "${n.cur}"` : ''); if (code !== '0') f = 164 + idx(fmts, code); } const bg = mark && c.doubt ? 'FFE36E' : c.bg && lum(c.bg) < 251 ? c.bg : ''; let col = c.col && lum(c.col) > 45 ? c.col : '000000'; if (lum(col) > 200 && (!bg || lum(bg) > 200)) col = '000000'; return idx(xfs, [f, bg ? idx(fills, bg) : 0, idx(fonts, (c.bold ? 1 : 0) + '|' + col), 1].join('|')); };
  const used = new Set(); const nm = s => { s = s.replace(/[\\\/?*\[\]:]/g, ' ').slice(0, 28); let n = s, i = 2; while (used.has(n)) n = s + ' ' + i++; used.add(n); return n; };
  tabs.forEach((t, ti) => {
    const cw = t.widths.map(w => Math.max(7, Math.min(70, w / 5.4)));
    let o = `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"${t.rtl ? ' rightToLeft="1"' : ''}/></sheetViews><cols>${cw.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w.toFixed(1)}" customWidth="1"/>`).join('')}</cols><sheetData>`;
    t.rows.forEach((r, ri) => { o += `<row r="${ri + 1}">`; r.forEach((c, ci) => { if (!c) return; const ref = colName(ci) + (ri + 1), n = numberOf(c.t), s = style(c, n); o += n ? `<c r="${ref}" s="${s}"><v>${n.v}</v></c>` : c.t ? `<c r="${ref}" s="${s}" t="inlineStr"><is><t xml:space="preserve">${esc(c.t)}</t></is></c>` : `<c r="${ref}" s="${s}"/>`; }); o += '</row>'; });
    o += '</sheetData>' + (t.merges.length ? `<mergeCells count="${t.merges.length}">${t.merges.map(m => `<mergeCell ref="${colName(m[1])}${m[0] + 1}:${colName(m[3])}${m[2] + 1}"/>`).join('')}</mergeCells>` : '') + '</worksheet>';
    files[`xl/worksheets/sheet${ti + 1}.xml`] = strToU8(HEAD + o);
  });
  const N = tabs.map((_, i) => i + 1);
  files['[Content_Types].xml'] = strToU8(HEAD + `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>${N.map(i => `<Override PartName="/xl/worksheets/sheet${i}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join('')}</Types>`);
  files['_rels/.rels'] = strToU8(HEAD + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>');
  files['xl/workbook.xml'] = strToU8(HEAD + `<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${tabs.map((t, i) => `<sheet name="${esc(nm(t.name))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join('')}</sheets></workbook>`);
  files['xl/_rels/workbook.xml.rels'] = strToU8(HEAD + `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${N.map(i => `<Relationship Id="rId${i}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i}.xml"/>`).join('')}<Relationship Id="rSt" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>`);
  files['xl/styles.xml'] = strToU8(HEAD + `<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">${fmts.length ? `<numFmts count="${fmts.length}">${fmts.map((f, i) => `<numFmt numFmtId="${164 + i}" formatCode="${esc(f)}"/>`).join('')}</numFmts>` : ''}<fonts count="${fonts.length}">${fonts.map(f => { const [b, c] = f.split('|'); return `<font>${b === '1' ? '<b/>' : ''}<sz val="11"/><color rgb="FF${c}"/><name val="Arial"/></font>`; }).join('')}</fonts><fills count="${fills.length}"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>${fills.slice(2).map(c => `<fill><patternFill patternType="solid"><fgColor rgb="FF${c}"/></patternFill></fill>`).join('')}</fills><borders count="2"><border/><border>${['left', 'right', 'top', 'bottom'].map(s => `<${s} style="thin"><color rgb="FFBFBFBF"/></${s}>`).join('')}</border></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="${xfs.length}">${xfs.map(x => { const [n, f, t, b] = x.split('|'); return `<xf numFmtId="${n}" fontId="${t}" fillId="${f}" borderId="${b}" xfId="0" applyNumberFormat="1" applyFill="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>`; }).join('')}</cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>`);
  return zipSync(files, { level: 6 });
}
