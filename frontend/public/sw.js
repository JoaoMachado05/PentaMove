/*
 * Service worker do PentaMove (PWA).
 * Guarda a aplicação no dispositivo para ela abrir mesmo sem rede.
 * Os bilhetes em si ficam guardados pela página (ver src/services/ticketService.js).
 *
 * Ao mudar este ficheiro, aumentar a versão para os telemóveis descarregarem a nova.
 */
const VERSION = 'pentamove-v2'
const APP_SHELL = ['/', '/index.html', '/manifest.webmanifest', '/icons/icon-192.png', '/icons/icon-512.png']

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(VERSION).then((cache) => cache.addAll(APP_SHELL)))
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== VERSION).map((key) => caches.delete(key))))
      .then(() => self.clients.claim()),
  )
})

self.addEventListener('fetch', (event) => {
  const { request } = event
  const url = new URL(request.url)

  // Só trata pedidos GET do próprio site. A API (backend) passa sempre direto.
  if (request.method !== 'GET' || url.origin !== self.location.origin || url.pathname === '/api/vehicles') {
    return
  }

  // Páginas (/, /bilhetes, ...): tenta a rede; sem rede, abre a aplicação guardada.
  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request)
        .then((response) => {
          const copy = response.clone()
          caches.open(VERSION).then((cache) => cache.put('/index.html', copy))
          return response
        })
        .catch(() => caches.match('/index.html')),
    )
    return
  }

  // Ficheiros da aplicação (JS, CSS, ícones): usa a cópia guardada e atualiza-a em segundo plano.
  event.respondWith(
    caches.match(request).then((cached) => {
      const fromNetwork = fetch(request)
        .then((response) => {
          if (response.ok) {
            const copy = response.clone()
            caches.open(VERSION).then((cache) => cache.put(request, copy))
          }
          return response
        })
        .catch(() => cached)
      return cached || fromNetwork
    }),
  )
})
