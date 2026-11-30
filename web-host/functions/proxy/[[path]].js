// Посередник сайту мережі на тому ж адресі, що й веб ЧудоСкан (Cloudflare Pages):
// /proxy/<хост>/<шлях> → https://<хост>/<шлях>. Той самий білий список, що в proxy/src/index.js.
import worker from "../../../proxy/src/index.js";

export async function onRequest({ request }) {
  const url = new URL(request.url);
  // Запит зі своєї сторінки браузер може надіслати без Origin — тоді це той самий сайт.
  const origin = request.headers.get("Origin") || (request.headers.get("Sec-Fetch-Site") === "same-origin" ? url.origin : "");
  const inner = new URL(request.url);
  inner.pathname = url.pathname.replace(/^\/proxy/, "");
  const headers = new Headers(request.headers);
  if (origin) headers.set("Origin", origin);
  const forwarded = new Request(inner.toString(), { method: request.method, headers, body: request.method === "POST" ? await request.arrayBuffer() : undefined });
  return worker.fetch(forwarded, { ALLOWED_ORIGINS: url.origin });
}
