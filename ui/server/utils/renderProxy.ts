import type { H3Event } from 'h3'

export async function proxyRenderEndpoint(event: H3Event, upstreamPath: string): Promise<string> {
  const config = useRuntimeConfig(event)
  const base = String(config.plantflowApiUrl).replace(/\/+$/, '')
  const body = await readRawBody(event, 'utf8')

  let response: Response
  try {
    response = await fetch(`${base}${upstreamPath}`, {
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
          message: `The Render Server at ${config.plantflowApiUrl} is unreachable for ${upstreamPath} — run \`plantflow serve\`.`,
        },
      },
    })
  }

  const responseBody = await response.text()
  setResponseStatus(event, response.status)
  setResponseHeader(event, 'Content-Type', response.headers.get('Content-Type') ?? 'application/json')
  return responseBody
}
