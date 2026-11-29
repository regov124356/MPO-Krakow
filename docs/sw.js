const CACHE = 'wywoz-v1';
const SHELL = ['./', './index.html', './style.css', './app.js', './parser.js', './manifest.webmanifest', './icon.svg'];

self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys()
      .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

const store = (request, response) => {
  if (response.ok) {
    const copy = response.clone();
    caches.open(CACHE).then(cache => cache.put(request, copy));
  }
  return response;
};

self.addEventListener('fetch', event => {
  const request = event.request;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  if (url.origin === self.location.origin) {
    event.respondWith(fetch(request).then(r => store(request, r)).catch(() => caches.match(request, { ignoreSearch: true })));
  } else if (url.hostname === 'cdn.jsdelivr.net') {
    event.respondWith(caches.match(request).then(hit => hit || fetch(request).then(r => store(request, r))));
  }
});
