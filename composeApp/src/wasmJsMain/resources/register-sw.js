// Service workers need https (or localhost); elsewhere the app just runs online. A file, not an inline script, so the
// Content-Security-Policy (deploy/web/Caddyfile) can forbid inline scripts.
if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost")) {
  navigator.serviceWorker.register("sw.js").catch(() => {});
}
