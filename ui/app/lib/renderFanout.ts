import {
  normalizeError,
  parseArtifactEnvelope,
  type ArtifactEnvelope,
  type ArtifactError,
} from './artifactEnvelope'
import { parseExplanation, type ExplanationEntry } from './explanation'

export const DIAGRAM_RENDER_PATH = '/api/diagram/render'
export const DIAGRAM_EXPLAIN_PATH = '/api/diagram/explain'
export const PETRINET_RENDER_PATH = '/api/petrinet/render'

export interface RenderArtifacts {
  diagram: ArtifactEnvelope
  petrinet: ArtifactEnvelope
  explanation: ExplanationEntry[]
}

export interface FanoutResult {
  artifacts: RenderArtifacts | null
  unavailable: boolean
  transportError: ArtifactError | null
}

export type FetchFn = (
  path: string,
  init: { method: string; headers: Record<string, string>; body: string },
) => Promise<Response>

interface EndpointResult {
  status: number
  body: unknown
}

async function postJson(
  fetchFn: FetchFn,
  path: string,
  source: string,
): Promise<EndpointResult | null> {
  try {
    const response = await fetchFn(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ source }),
    })
    const body: unknown = await response.json().catch(() => null)
    return { status: response.status, body }
  } catch {
    return null
  }
}

function isDown(result: EndpointResult | null): boolean {
  return result === null || result.status === 503
}

function isFlatError(result: EndpointResult | null, okStatuses: number[]): boolean {
  return result !== null && !okStatuses.includes(result.status)
}

function flatErrorOf(result: EndpointResult): ArtifactError {
  const body = result.body
  if (typeof body === 'object' && body !== null && 'error' in body) {
    return normalizeError(
      (body as Record<string, unknown>).error,
      `Render failed (HTTP ${result.status})`,
    )
  }
  return { line: null, message: `Render failed (HTTP ${result.status})` }
}

export async function fetchArtifacts(
  source: string,
  fetchFn: FetchFn,
): Promise<FanoutResult> {
  const [diagram, petrinet, explanation] = await Promise.all([
    postJson(fetchFn, DIAGRAM_RENDER_PATH, source),
    postJson(fetchFn, PETRINET_RENDER_PATH, source),
    postJson(fetchFn, DIAGRAM_EXPLAIN_PATH, source),
  ])

  if (isDown(diagram) && isDown(petrinet) && isDown(explanation)) {
    return { artifacts: null, unavailable: true, transportError: null }
  }

  const flat = [diagram, petrinet]
    .filter((r): r is EndpointResult => isFlatError(r, [200, 422, 500]))
    .concat(
      [explanation].filter((r): r is EndpointResult => isFlatError(r, [200])),
    )

  const artifacts: RenderArtifacts = {
    diagram: parseArtifactEnvelope(
      diagram?.body,
      `Render failed (HTTP ${diagram?.status ?? 'unavailable'})`,
    ),
    petrinet: parseArtifactEnvelope(
      petrinet?.body,
      `Render failed (HTTP ${petrinet?.status ?? 'unavailable'})`,
    ),
    explanation:
      explanation !== null && explanation.status === 200
        ? parseExplanation(explanation.body)
        : [],
  }
  return {
    artifacts,
    unavailable: false,
    transportError: flat.length > 0 ? flatErrorOf(flat[0]) : null,
  }
}
