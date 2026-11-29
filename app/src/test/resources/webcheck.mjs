import { parse, pdfToText, titleCase } from './parser.mjs';

const API = 'https://kiedywywoz.pl/API/harmo_img/';
const TOKEN = 'OkkxhC6b9etJBAq7WTHJ0LhIglO18sip';
const ORIGIN = 'https://regov124356.github.io';
const pdfjs = await import('./node_modules/pdfjs-dist/legacy/build/pdf.mjs');

async function post(params) {
  const res = await fetch(API, { method: 'POST', body: new URLSearchParams({ ...params, token: TOKEN }) });
  return JSON.parse((await res.text()).replace(/^﻿/, '').trim());
}

const streets = await post({});
const ids = streets.filter(s => titleCase(String(s.name)) === 'Romanowicza').map(s => String(s.id));
const numbers = (await Promise.all(ids.map(id => post({ ulica: id })))).flat();
const number = numbers.find(n => String(n.name).trim().toUpperCase() === '1 DM');
const res = await fetch(`${API}pdf/?id_numeru=${number.id}&token=${TOKEN}`, { headers: { Origin: ORIGIN } });
console.log(`PDF HTTP ${res.status}, content-type: ${res.headers.get('content-type')}, access-control-allow-origin: ${res.headers.get('access-control-allow-origin')}`);
const data = new Uint8Array(await res.arrayBuffer());
const root = new URL('./node_modules/pdfjs-dist/', import.meta.url).pathname;
const text = await pdfToText(pdfjs, data, { cMapUrl: root + 'cmaps/', cMapPacked: true, standardFontDataUrl: root + 'standard_fonts/' });
console.log('--- pdf.js, pierwsze 25 linii ---');
console.log(text.split('\n').slice(0, 25).join('\n'));
console.log('--- odczytane terminy ---');
const pickups = parse(text);
for (const p of pickups) console.log(`${p.date}  ${p.types.join(', ')}`);
console.log(pickups.length ? `OK: ${pickups.length} terminów` : 'BŁĄD: brak terminów');
