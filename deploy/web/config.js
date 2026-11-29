// Served as /config.js by Caddy, which fills in the values from the web container's environment (deploy/.env).
// Empty apiUrl: the web app talks to the server on its own origin.
window.TUMPLANNER_CONFIG = {
  supabaseUrl: "{{env "SUPABASE_URL" | js}}",
  supabasePublishableKey: "{{env "SUPABASE_PUBLISHABLE_KEY" | js}}",
  apiUrl: "{{env "APP_API_URL" | js}}",
};
