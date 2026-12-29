const SCOPE=self.registration.scope;
const CACHE='rathik-demo-v2:'+SCOPE;
const ASSETS=
["", "index.html", "style.css", "app.js", "connected.js", "icon.svg", "assets/brand.svg", "assets/hero.svg", "assets/launch.css", "assets/launch.js", "driver/", "driver/index.html", "driver/manifest.json", "driver/icon-192.png", "driver/icon-512.png", "mechanic/", "mechanic/index.html", "mechanic/manifest.json", "mechanic/icon-192.png", "mechanic/icon-512.png", "owner/", "owner/index.html", "owner/manifest.json", "owner/icon-192.png", "owner/icon-512.png"].map(p=>new URL(p,SCOPE).href);
self.addEventListener('install',e=>e.waitUntil(caches.open(CACHE).then(c=>c.addAll(ASSETS)).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k.startsWith('rathik-demo-')&&k.endsWith(':'+SCOPE)&&k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',e=>{const u=new URL(e.request.url);if(e.request.method!=='GET'||!u.href.startsWith(SCOPE)||u.origin!==self.location.origin)return;e.respondWith(fetch(e.request).catch(()=>caches.match(e.request).then(r=>r||Response.error())))});
