# Веб ЧудоСкан на Cloudflare Pages

Веб-версія (iPhone у Safari) і посередник сайту мережі — на одному адресі: `/` — застосунок, `/proxy/…` — сайт мережі.
Браузер не впирається в CORS, сторінка й посередник — один сайт.

Викласти (після `npx wrangler login`):

```
./gradlew :shared:wasmJsBrowserDistribution
cp -r shared/build/dist/wasmJs/productionExecutable/* web-host/public/
cd web-host && npx wrangler pages deploy public --project-name chudoskan
```

`functions/proxy/[[path]].js` бере білий список хостів і шляхів з `proxy/src/index.js`.
