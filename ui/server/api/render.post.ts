// Same-origin proxy for the cli Render Server (`plantflow serve`, ADR-0013).
// The browser only ever talks to the UI's own origin (no CORS): POST /api/render
// forwards the request body to runtimeConfig.plantflowApiUrl (default
// http://localhost:8080, overridable via NUXT_PLANTFLOW_API_URL) and relays the
// Render Server's status and body unchanged (200 svg, 422 error, 400, 413, 405).
// If the Render Server is unreachable, answer 503 with a distinguishable error.
export default defineEventHandler(async (event) => {
  const config = useRuntimeConfig(event)
  const upstreamUrl = `${String(config.plantflowApiUrl).replace(/\/+$/, '')}/api/render`
  const body = await readRawBody(event, 'utf8')

  let response: Response
  try {
    response = await fetch(upstreamUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body,
      signal: AbortSignal.timeout(30_000),
    })
  } catch {
    throw createError({
      statusCode: 503,
      statusMessage: 'Render Server unavailable',
      data: {
        error: {
          code: 'render-server-unavailable',
          message: `The Render Server at ${config.plantflowApiUrl} is unreachable — run \`plantflow serve\`.`,
        },
      },
    })
  }

  // Relay status and body unchanged.
  const responseBody = await response.text()
  setResponseStatus(event, response.status)
  setResponseHeader(event, 'Content-Type', response.headers.get('Content-Type') ?? 'application/json')
  return responseBody
})
