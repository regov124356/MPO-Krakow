export const MONTHS = ['stycznia', 'lutego', 'marca', 'kwietnia', 'maja', 'czerwca', 'lipca', 'sierpnia', 'września', 'października', 'listopada', 'grudnia'];
export const DAYS = ['poniedziałek', 'wtorek', 'środa', 'czwartek', 'piątek', 'sobota', 'niedziela'];

const FAMILIES = [
  ['zmiesz', 'resztkow'],
  ['papier', 'makulatur'],
  ['szkło', 'szklo', 'szkła'],
  ['tworzyw', 'metal', 'opakowa', 'plastik'],
  ['bio', 'kuchen', 'beczk'],
  ['zielon', 'ogrod'],
  ['choink'],
  ['gabaryt', 'wielkogabaryt'],
  ['elektr'],
  ['popiół', 'popiol'],
  ['tekstyl', 'odzież', 'odziez'],
];

const NOT_LETTER = '(^|[^\\p{L}])';
const GENERIC = new RegExp(NOT_LETTER + 'odpady(?!\\p{L})', 'u');
const STOP = new RegExp(NOT_LETTER + '(harmonogram|wywoz|wywóz|odbior|odbiór|strona|mpo|www|data|ulica|adres)', 'u');
const DATE = new RegExp('(^|\\D)(\\d{1,2})\\s+(' + MONTHS.join('|') + ')(?!\\p{L})(?:\\s+(\\d{4})(?!\\d))?', 'gu');
const GENERATED = /data\s+generowania:?\s*(\d{4})-(\d{2})-(\d{2})/;
const GENERATED_ALL = /data\s+generowania:?\s*(\d{4})-(\d{2})-(\d{2})/g;
const DAY = new RegExp(NOT_LETTER + '(' + DAYS.join('|') + ')(?!\\p{L})', 'gu');
const TYPE = /^\p{L}[\p{L} ()–-]*$/u;
const LETTER = /\p{L}/u;

const escape = s => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const FAMILY_PATTERNS = FAMILIES.map(keys => keys.map(k => new RegExp(NOT_LETTER + escape(k), 'gu')));

export function titleCase(s) {
  let out = '';
  let previousLetter = false;
  for (const ch of s.trim().toLowerCase()) {
    const letter = LETTER.test(ch);
    out += !previousLetter && letter ? ch.toUpperCase() : ch;
    previousLetter = letter;
  }
  return out;
}

const pad = n => String(n).padStart(2, '0');
const iso = (y, m, d) => `${y}-${pad(m)}-${pad(d)}`;
const utc = s => Date.UTC(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10));
export const daysBetween = (from, to) => Math.round((utc(to) - utc(from)) / 86400000);
export const weekday = s => ((new Date(utc(s)).getUTCDay() + 6) % 7) + 1;
export const todayIso = () => {
  const d = new Date();
  return iso(d.getFullYear(), d.getMonth() + 1, d.getDate());
};

function validDate(y, m, d) {
  const t = new Date(Date.UTC(y, m - 1, d));
  return t.getUTCFullYear() === y && t.getUTCMonth() === m - 1 && t.getUTCDate() === d ? iso(y, m, d) : null;
}

const isUpperLetters = line => {
  const letters = [...line].filter(ch => LETTER.test(ch));
  return letters.length >= 4 && letters.every(ch => ch === ch.toUpperCase() && ch !== ch.toLowerCase());
};

function cutFooter(text) {
  const lines = text.split('\n');
  const firstDate = lines.findIndex(l => new RegExp(DATE.source, 'u').test(l.toLowerCase()));
  if (firstDate < 0) return text;
  for (let i = firstDate + 1; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!isUpperLetters(line)) continue;
    const next = (lines.slice(i + 1).map(l => l.trim()).find(l => l) || '');
    if (line.endsWith(':') || next.startsWith('-') || next.startsWith('–') || next.length > 80) {
      return lines.slice(0, i).join('\n');
    }
  }
  return text;
}

function splitTypes(line) {
  const hits = [];
  FAMILY_PATTERNS.forEach((patterns, family) => {
    for (const p of patterns) {
      p.lastIndex = 0;
      let m;
      while ((m = p.exec(line))) {
        hits.push([m.index + m[1].length, family]);
        if (m[0].length === 0) p.lastIndex++;
      }
    }
  });
  hits.sort((a, b) => a[0] - b[0]);
  if (!hits.length) return GENERIC.test(line) ? [line] : [];
  const cuts = [0];
  let family = hits[0][1];
  for (const [position, f] of hits) {
    if (f !== family) {
      cuts.push(position);
      family = f;
    }
  }
  cuts.push(line.length);
  const parts = [];
  for (let i = 0; i < cuts.length - 1; i++) {
    const part = line.slice(cuts[i], cuts[i + 1]).replace(/^[\s\-–]+|[\s\-–]+$/g, '');
    if (part) parts.push(part);
  }
  return parts;
}

function extractTypes(segment) {
  const out = [];
  for (const raw of segment.split(/[\n,;]/)) {
    const line = raw.replace(DAY, '$1 ').replace(/\s+/g, ' ').replace(/^[\s\-–•*]+|[\s\-–•*]+$/g, '');
    if (!line || line.length > 60 || !TYPE.test(line) || STOP.test(line)) continue;
    for (const t of splitTypes(line)) {
      const name = t.charAt(0).toUpperCase() + t.slice(1);
      if (!out.includes(name)) out.push(name);
    }
  }
  return out;
}

function datesFor(entries, startYear) {
  let year = startYear;
  let previousMonth = null;
  return entries.map(e => {
    if (e.year != null) year = e.year;
    else if (previousMonth != null && e.month < previousMonth) year++;
    previousMonth = e.month;
    return validDate(year, e.month, e.day);
  });
}

function score(entries, dates, startYear, reference) {
  const weekdayHits = entries.filter((e, i) => e.weekday != null && dates[i] && weekday(dates[i]) === e.weekday).length;
  const valid = dates.filter(Boolean).sort();
  const inSpan = valid.length > 0 && daysBetween(valid[0], reference) >= -31 && daysBetween(reference, valid[valid.length - 1]) >= -31;
  return weekdayHits * 10 + (inSpan ? 5 : 0) + (startYear === +reference.slice(0, 4) ? 1 : 0) + valid.length * 100;
}

export function parse(text, today = todayIso()) {
  const clean = cutFooter(text.replace(/ /g, ' ').replace(/\r/g, '')).toLowerCase();
  const g = clean.match(GENERATED);
  const reference = (g && validDate(+g[1], +g[2], +g[3])) || today;
  const body = clean.replace(GENERATED_ALL, '\n');
  const matches = [];
  DATE.lastIndex = 0;
  let m;
  while ((m = DATE.exec(body))) {
    const start = m.index + m[1].length;
    matches.push({ start, end: m.index + m[0].length, day: +m[2], month: MONTHS.indexOf(m[3]) + 1, year: m[4] ? +m[4] : null });
  }
  if (!matches.length) return [];
  const entries = matches.map((x, i) => {
    const windowStart = Math.max(i > 0 ? matches[i - 1].end : 0, x.start - 30);
    const before = body.slice(windowStart, x.start);
    let wd = null;
    DAY.lastIndex = 0;
    let d;
    while ((d = DAY.exec(before))) wd = DAYS.indexOf(d[2]) + 1;
    const end = i + 1 < matches.length ? matches[i + 1].start : body.length;
    return { day: x.day, month: x.month, year: x.year, weekday: wd, types: extractTypes(body.slice(x.end, end)) };
  });
  const refYear = +reference.slice(0, 4);
  let best = null;
  let bestScore = -Infinity;
  for (const y of [refYear - 1, refYear, refYear + 1]) {
    const dates = datesFor(entries, y);
    const s = score(entries, dates, y, reference);
    if (s > bestScore) {
      bestScore = s;
      best = dates;
    }
  }
  const result = new Map();
  entries.forEach((e, i) => {
    const date = best[i];
    if (!date || !e.types.length) return;
    const set = result.get(date) || [];
    for (const t of e.types) if (!set.includes(t)) set.push(t);
    result.set(date, set);
  });
  return [...result.keys()].sort().map(date => ({ date, types: result.get(date) }));
}

export async function pdfToText(pdfjs, data, options = {}) {
  const task = pdfjs.getDocument({ data, ...options });
  const doc = await task.promise;
  const lines = [];
  for (let p = 1; p <= doc.numPages; p++) {
    const page = await doc.getPage(p);
    const content = await page.getTextContent();
    let line = '';
    let lastY = null;
    let lastEnd = null;
    for (const item of content.items) {
      if (typeof item.str !== 'string') continue;
      const x = item.transform[4];
      const y = item.transform[5];
      if (lastY !== null && Math.abs(y - lastY) > 2) {
        lines.push(line);
        line = '';
        lastEnd = null;
      }
      if (line && lastEnd !== null && x - lastEnd > 1.5 && !line.endsWith(' ')) line += ' ';
      line += item.str;
      lastY = y;
      lastEnd = x + (item.width || 0);
      if (item.hasEOL) {
        lines.push(line);
        line = '';
        lastY = null;
        lastEnd = null;
      }
    }
    if (line) lines.push(line);
  }
  await task.destroy();
  return lines.join('\n');
}
