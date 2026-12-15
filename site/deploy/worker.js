/**
 * Keepsake's site is a static Vite build: every route is either a file in the
 * build or the single index.html the app renders into. Nothing here runs on the
 * server, so the worker only hands requests to the assets binding.
 */
export default {
  async fetch(request, env) {
    return env.ASSETS.fetch(request);
  },
};
