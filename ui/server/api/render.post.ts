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

  const responseBody = await response.text()
  setResponseStatus(event, response.status)
  setResponseHeader(event, 'Content-Type', response.headers.get('Content-Type') ?? 'application/json')
  return responseBody
})
