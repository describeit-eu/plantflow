// https://nuxt.com/docs/api/configuration/nuxt-config
// Server-side rendering stays at its default (enabled); the /editor page's
// CodeMirror editor is mounted client-only via <ClientOnly>.
export default defineNuxtConfig({
  compatibilityDate: '2026-11-30',
  runtimeConfig: {
    // Base URL of the cli Render Server (`plantflow serve`, ADR-0013) that the
    // same-origin Nitro route POST /api/render forwards render requests to.
    // Overridable at runtime through the standard NUXT_ env var, e.g.
    // NUXT_PLANTFLOW_API_URL=http://127.0.0.1:9000
    plantflowApiUrl: 'http://localhost:8080',
  },
})
