import { describe, expect, it } from 'vitest'
import {
  DIAGRAM_EXPLAIN_PATH,
  DIAGRAM_RENDER_PATH,
  fetchArtifacts,
  PETRINET_RENDER_PATH,
  type FetchFn,
} from '../app/lib/renderFanout'

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function stubFetch(
  handler: (path: string, body: unknown) => Response | Promise<Response>,
): FetchFn & { calls: Array<{ path: string; body: unknown }> } {
  const calls: Array<{ path: string; body: unknown }> = []
  const fetchFn = (async (path: string, init: { body: string }) => {
    const body = JSON.parse(init.body) as unknown
    calls.push({ path, body })
    return handler(path, body)
  }) as FetchFn & { calls: Array<{ path: string; body: unknown }> }
  fetchFn.calls = calls
  return fetchFn
}

describe('fetchArtifacts', () => {
  it('fires all three per-artifact endpoints in parallel with the same source', async () => {
    const fetchFn = stubFetch((path) => {
      if (path === DIAGRAM_EXPLAIN_PATH) return jsonResponse(200, [])
      return jsonResponse(200, { svg: `<svg>${path}</svg>` })
    })
    const result = await fetchArtifacts('@startuml\n@enduml', fetchFn)
    expect(fetchFn.calls.map((c) => c.path).sort()).toEqual(
      [DIAGRAM_EXPLAIN_PATH, DIAGRAM_RENDER_PATH, PETRINET_RENDER_PATH].sort(),
    )
    for (const call of fetchFn.calls) {
      expect(call.body).toEqual({ source: '@startuml\n@enduml' })
    }
    expect(result.unavailable).toBe(false)
    expect(result.transportError).toBeNull()
    expect(result.artifacts?.diagram).toEqual({
      kind: 'svg',
      svg: `<svg>${DIAGRAM_RENDER_PATH}</svg>`,
    })
    expect(result.artifacts?.petrinet).toEqual({
      kind: 'svg',
      svg: `<svg>${PETRINET_RENDER_PATH}</svg>`,
    })
    expect(result.artifacts?.explanation).toEqual([])
  })

  it('combines the explanation array with the two envelopes', async () => {
    const fetchFn = stubFetch((path) => {
      if (path === DIAGRAM_EXPLAIN_PATH) {
        return jsonResponse(200, [{ input: ['@startuml'], explain: 'starts', lineNumber: 1 }])
      }
      return jsonResponse(422, { error: { line: null, message: 'parse failed' } })
    })
    const result = await fetchArtifacts('src', fetchFn)
    expect(result.artifacts?.diagram).toEqual({
      kind: 'error',
      error: { line: null, message: 'parse failed' },
    })
    expect(result.artifacts?.petrinet.kind).toBe('error')
    expect(result.artifacts?.explanation).toEqual([
      { input: ['@startuml'], explain: 'starts', lineNumber: 1 },
    ])
  })

  it('reports unavailable when every endpoint is down (network error or 503)', async () => {
    const networkDown = stubFetch(() => {
      throw new Error('connection refused')
    })
    expect(await fetchArtifacts('src', networkDown)).toEqual({
      artifacts: null,
      unavailable: true,
      transportError: null,
    })

    const all503 = stubFetch(() => jsonResponse(503, { error: { message: 'unavailable' } }))
    expect(await fetchArtifacts('src', all503)).toEqual({
      artifacts: null,
      unavailable: true,
      transportError: null,
    })
  })

  it('maps a flat transport error (e.g. 400) to transportError and still parses the other endpoints', async () => {
    const fetchFn = stubFetch((path) => {
      if (path === DIAGRAM_RENDER_PATH) {
        return jsonResponse(400, { error: { message: 'Missing or non-string "source"' } })
      }
      if (path === DIAGRAM_EXPLAIN_PATH) return jsonResponse(200, [])
      return jsonResponse(200, { svg: '<svg>net</svg>' })
    })
    const result = await fetchArtifacts('src', fetchFn)
    expect(result.unavailable).toBe(false)
    expect(result.transportError).toEqual({
      line: null,
      message: 'Missing or non-string "source"',
    })
    expect(result.artifacts?.diagram).toEqual({
      kind: 'error',
      error: { line: null, message: 'Missing or non-string "source"' },
    })
    expect(result.artifacts?.petrinet).toEqual({ kind: 'svg', svg: '<svg>net</svg>' })
  })

  it('treats a single 503 endpoint as a failed artifact while the others still render', async () => {
    const fetchFn = stubFetch((path) => {
      if (path === PETRINET_RENDER_PATH) return jsonResponse(503, { error: { message: 'x' } })
      if (path === DIAGRAM_EXPLAIN_PATH) return jsonResponse(200, [])
      return jsonResponse(200, { svg: '<svg>diagram</svg>' })
    })
    const result = await fetchArtifacts('src', fetchFn)
    expect(result.unavailable).toBe(false)
    expect(result.artifacts?.diagram).toEqual({ kind: 'svg', svg: '<svg>diagram</svg>' })
    expect(result.artifacts?.petrinet.kind).toBe('error')
  })
})
