import { parse, pdfToText, titleCase, daysBetween, weekday, todayIso, MONTHS, DAYS } from './parser.js';

const API = 'https://kiedywywoz.pl/API/harmo_img/';
const TOKEN = 'OkkxhC6b9etJBAq7WTHJ0LhIglO18sip';
const PDFJS = 'https://cdn.jsdelivr.net/npm/pdfjs-dist@6.5.438/';
const REFRESH_MS = 12 * 60 * 60 * 1000;
const RETRY_MS = 15 * 60 * 1000;
const SHORT_DAYS = ['pon.', 'wt.', 'śr.', 'czw.', 'pt.', 'sob.', 'niedz.'];
const COLORS = [
  [['zmiesz', 'resztk'], '#4A4F57'],
  [['papier', 'makulat'], '#1E6FD9'],
  [['szkł', 'szkl'], '#2E9E44'],
  [['tworzyw', 'metal', 'plastik', 'opakow'], '#F2C200'],
  [['bio', 'kuchen', 'beczk'], '#8B5A2B'],
  [['zielon', 'ogrod'], '#7CB342'],
  [['choink'], '#00897B'],
  [['gabaryt'], '#8E44AD'],
  [['elektr'], '#E65100'],
];

const $ = id => document.getElementById(id);
const collator = new Intl.Collator('pl');
const state = { loading: false, error: null, lastAttempt: 0, renderedDay: null, streets: new Map(), numbers: [], selectedStreet: null };

const storage = {
  get(key) {
    try {
      return JSON.parse(localStorage.getItem(key) || 'null');
    } catch {
      return null;
    }
  },
  set(key, value) {
    try {
      if (value == null) localStorage.removeItem(key);
      else localStorage.setItem(key, JSON.stringify(value));
    } catch {}
  },
};

const el = (tag, cls, text) => {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text != null) e.textContent = text;
  return e;
};

async function post(params) {
  const res = await fetch(API, { method: 'POST', body: new URLSearchParams({ ...params, token: TOKEN }) });
  if (!res.ok) throw new Error('HTTP ' + res.status);
  const text = (await res.text()).replace(/^﻿/, '').trim();
  const data = text.startsWith('[') ? JSON.parse(text) : null;
  if (!Array.isArray(data)) throw new Error('Nieoczekiwana odpowiedź serwera');
  return data
    .map(o => ({ id: String(o.id ?? '').trim(), name: String(o.name ?? '').trim() }))
    .filter(o => o.id && o.id !== '0' && o.name && o.name !== '-Brak-');
}

async function loadStreets() {
  const map = new Map();
  for (const s of await post({})) {
    const name = titleCase(s.name);
    map.set(name, [...(map.get(name) || []), s.id]);
  }
  return new Map([...map.entries()].sort((a, b) => collator.compare(a[0], b[0])));
}

async function loadNumbers(ids) {
  const all = (await Promise.all(ids.map(id => post({ ulica: id })))).flat();
  const seen = new Set();
  const lead = n => parseInt(n, 10) || Number.MAX_SAFE_INTEGER;
  return all
    .map(o => ({ id: o.id, name: o.name.toUpperCase() }))
    .filter(o => !seen.has(o.name) && seen.add(o.name))
    .sort((a, b) => lead(a.name) - lead(b.name) || collator.compare(a.name, b.name));
}

let pdfjsPromise = null;
function loadPdfjs() {
  pdfjsPromise ||= import(PDFJS + 'legacy/build/pdf.min.mjs').then(lib => {
    lib.GlobalWorkerOptions.workerSrc = PDFJS + 'legacy/build/pdf.worker.min.mjs';
    return lib;
  });
  return pdfjsPromise;
}

async function fetchSchedule(numberId) {
  const res = await fetch(`${API}pdf/?id_numeru=${encodeURIComponent(numberId)}&token=${TOKEN}`);
  if (!res.ok) throw new Error('HTTP ' + res.status);
  const bytes = new Uint8Array(await res.arrayBuffer());
  if (String.fromCharCode(...bytes.slice(0, 5)) !== '%PDF-') {
    throw new Error(new TextDecoder().decode(bytes).trim().slice(0, 200) || 'Pusta odpowiedź serwera');
  }
  const pdfjs = await loadPdfjs();
  const text = await pdfToText(pdfjs, bytes, { cMapUrl: PDFJS + 'cmaps/', cMapPacked: true, standardFontDataUrl: PDFJS + 'standard_fonts/' });
  return { text, pickups: parse(text) };
}

const color = type => (COLORS.find(([keys]) => keys.some(k => type.toLowerCase().includes(k))) || [, '#607D8B'])[1];
const textColor = hex => {
  const n = parseInt(hex.slice(1), 16);
  return 0.299 * (n >> 16) + 0.587 * ((n >> 8) & 255) + 0.114 * (n & 255) > 160 ? '#111' : '#fff';
};
const relative = days => (days === 0 ? 'Dziś' : days === 1 ? 'Jutro' : days === 2 ? 'Pojutrze' : `Za ${days} dni`);
const fullDate = d => `${DAYS[weekday(d) - 1]}, ${+d.slice(8, 10)} ${MONTHS[+d.slice(5, 7) - 1]}`;
const shortDate = d => `${SHORT_DAYS[weekday(d) - 1]} ${d.slice(8, 10)}.${d.slice(5, 7)}`;

function chip(type) {
  const c = el('span', 'chip', type);
  const bg = color(type);
  c.style.background = bg;
  c.style.color = textColor(bg);
  return c;
}

function chips(types) {
  const box = el('div', 'chips');
  types.forEach(t => box.append(chip(t)));
  return box;
}

function updateClock() {
  const now = new Date();
  $('clock').textContent = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
  const d = fullDate(todayIso());
  $('date').textContent = d.charAt(0).toUpperCase() + d.slice(1);
}

function updateStatus() {
  const schedule = storage.get('schedule');
  const time = schedule ? new Date(schedule.fetchedAt).toLocaleString('pl-PL', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }) : null;
  $('status').textContent = state.loading
    ? 'Pobieram harmonogram…'
    : state.error
      ? [`Błąd: ${state.error}`, time && `dane z ${time}`].filter(Boolean).join(' · ')
      : time
        ? `Zaktualizowano ${time}`
        : '';
}

function message(title, text) {
  const box = el('div', 'message');
  if (title) box.append(el('strong', null, title));
  if (text) box.append(text);
  return box;
}

function render() {
  const today = todayIso();
  state.renderedDay = today;
  updateClock();
  const address = storage.get('address');
  $('address').textContent = address ? `${address.street} ${address.number}` : '';
  const main = $('content');
  main.replaceChildren();
  main.className = '';
  const schedule = storage.get('schedule');
  const upcoming = (schedule?.pickups || []).filter(p => p.date >= today);
  if (upcoming.length) {
    main.className = 'schedule';
    const [first, ...rest] = upcoming;
    const days = daysBetween(today, first.date);
    const hero = el('section', 'hero');
    hero.append(el('div', 'label', 'Najbliższy odbiór'));
    hero.append(el('div', days <= 1 ? 'when soon' : 'when', relative(days)));
    hero.append(el('div', 'day', fullDate(first.date)));
    if (days === 1) hero.append(el('div', 'hint', 'Wystaw pojemniki dziś wieczorem'));
    hero.append(chips(first.types));
    const list = el('section', 'list');
    list.append(el('div', 'label', 'Kolejne odbiory'));
    for (const p of rest.slice(0, 12)) {
      const row = el('div', 'row');
      const left = el('div', 'left');
      left.append(el('div', 'short', shortDate(p.date)), el('div', 'rel', relative(daysBetween(today, p.date))));
      row.append(left, chips(p.types));
      list.append(row);
    }
    if (!rest.length) list.append(el('div', 'label', 'Brak kolejnych terminów w harmonogramie'));
    main.append(hero, list);
  } else if (state.loading) {
    main.append(message(null, 'Pobieram harmonogram…'));
  } else if (state.error) {
    main.append(message('Nie udało się pobrać harmonogramu', state.error));
  } else if (!schedule) {
    main.append(message(null, 'Pobieram harmonogram…'));
    refresh(true);
  } else {
    main.append(message(null, 'Brak zaplanowanych odbiorów w harmonogramie'));
  }
  updateStatus();
}

async function refresh(manual) {
  const address = storage.get('address');
  if (!address || state.loading) return;
  if (!manual && Date.now() - state.lastAttempt < RETRY_MS) return;
  state.loading = true;
  state.lastAttempt = Date.now();
  updateStatus();
  try {
    const { text, pickups } = await fetchSchedule(address.numberId);
    if (storage.get('address')?.numberId !== address.numberId) return;
    storage.set('pdfText', text);
    if (!pickups.length) throw new Error('Nie udało się odczytać dat z PDF');
    storage.set('schedule', { fetchedAt: Date.now(), pickups });
    state.error = null;
  } catch (e) {
    state.error = e?.message || String(e);
  } finally {
    state.loading = false;
    render();
  }
}

function tick() {
  if (todayIso() !== state.renderedDay) render();
  else updateClock();
  const schedule = storage.get('schedule');
  if (storage.get('address') && (!schedule || Date.now() - schedule.fetchedAt > REFRESH_MS)) refresh(false);
}

const normalize = s => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/ł/g, 'l');

function showMatches() {
  const q = normalize($('street').value.trim());
  const box = $('matches');
  box.replaceChildren();
  if (!q) return;
  const found = [...state.streets.keys()].filter(name => normalize(name).includes(q)).slice(0, 30);
  for (const name of found) {
    const b = el('button', null, name);
    b.type = 'button';
    b.addEventListener('click', () => selectStreet(name));
    box.append(b);
  }
}

async function selectStreet(name) {
  state.selectedStreet = name;
  state.numbers = [];
  $('street').value = name;
  $('street').blur();
  $('matches').replaceChildren();
  $('number').replaceChildren();
  $('number').disabled = true;
  $('save').disabled = true;
  $('setup-status').textContent = `Pobieram numery dla: ${name}…`;
  try {
    const numbers = await loadNumbers(state.streets.get(name) || []);
    if (state.selectedStreet !== name) return;
    state.numbers = numbers;
    if (!numbers.length) {
      $('setup-status').textContent = 'Brak numerów dla tej ulicy';
      return;
    }
    const current = storage.get('address');
    for (const n of numbers) {
      const o = el('option', null, n.name);
      o.value = n.id;
      if (current && current.street === name && current.numberId === n.id) o.selected = true;
      $('number').append(o);
    }
    $('number').disabled = false;
    $('save').disabled = false;
    $('setup-status').textContent = 'Wybierz numer i zapisz';
  } catch (e) {
    $('setup-status').textContent = `Nie udało się pobrać numerów: ${e?.message || e}`;
  }
}

async function openSetup() {
  $('setup').hidden = false;
  $('cancel').hidden = !storage.get('address');
  $('setup-status').textContent = 'Pobieram listę ulic…';
  try {
    if (!state.streets.size) state.streets = await loadStreets();
    $('street').disabled = false;
    $('setup-status').textContent = 'Wpisz początek nazwy ulicy i wybierz ją z listy';
    const current = storage.get('address');
    if (current && state.streets.has(current.street)) selectStreet(current.street);
  } catch (e) {
    $('setup-status').textContent = `Nie udało się pobrać listy ulic: ${e?.message || e}. Dotknij, aby spróbować ponownie.`;
    $('setup-status').onclick = () => {
      $('setup-status').onclick = null;
      openSetup();
    };
  }
}

function save() {
  const number = state.numbers.find(n => n.id === $('number').value);
  if (!state.selectedStreet || !number) return;
  storage.set('address', { street: state.selectedStreet, number: number.name, numberId: number.id });
  storage.set('schedule', null);
  storage.set('pdfText', null);
  state.error = null;
  state.lastAttempt = 0;
  $('setup').hidden = true;
  render();
  maybeInstallTip();
}

let wakeLock = null;
async function keepAwake() {
  try {
    if ('wakeLock' in navigator && document.visibilityState === 'visible' && !wakeLock) {
      wakeLock = await navigator.wakeLock.request('screen');
      wakeLock.addEventListener('release', () => (wakeLock = null));
    }
  } catch {}
}

$('street').addEventListener('input', showMatches);
$('save').addEventListener('click', save);
$('cancel').addEventListener('click', () => ($('setup').hidden = true));
$('change').addEventListener('click', openSetup);
$('refresh').addEventListener('click', () => refresh(true));
$('status').addEventListener('dblclick', () => {
  const text = storage.get('pdfText');
  if (text) alert(text.slice(0, 5000));
});
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState !== 'visible') return;
  keepAwake();
  tick();
});

const isIos = /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
const isStandalone = navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;

function maybeInstallTip() {
  if (!isIos || isStandalone || storage.get('installTipOff') || !$('setup').hidden) return;
  $('install').hidden = false;
}

$('install-ok').addEventListener('click', () => {
  if ($('install-off').checked) storage.set('installTipOff', true);
  $('install').hidden = true;
});

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
render();
keepAwake();
setInterval(tick, 30000);
if (!storage.get('address')) openSetup();
else maybeInstallTip();
