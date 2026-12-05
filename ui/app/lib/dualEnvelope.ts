export type PreviewTabId = 'plantuml' | 'petrinet'

export interface ArtifactError {
  line: number | null
  message: string
}

export type ArtifactEnvelope =
  | { kind: 'svg'; svg: string }
  | { kind: 'error'; error: ArtifactError }

export interface DualRenderResponse {
  plantuml: ArtifactEnvelope
  petrinet: ArtifactEnvelope
}

export const PREVIEW_TABS: ReadonlyArray<{ id: PreviewTabId; label: string }> = [
  { id: 'plantuml', label: 'Diagram' },
  { id: 'petrinet', label: 'Petri Net' },
]

export const DEFAULT_PREVIEW_TAB: PreviewTabId = 'plantuml'

function parseEnvelope(value: unknown, fallbackMessage: string): ArtifactEnvelope {
  if (typeof value === 'object' && value !== null) {
    const envelope = value as Record<string, unknown>
    if (typeof envelope.svg === 'string') {
      return { kind: 'svg', svg: envelope.svg }
    }
    if (typeof envelope.error === 'object' && envelope.error !== null) {
      const error = envelope.error as Record<string, unknown>
      return {
        kind: 'error',
        error: {
          line: typeof error.line === 'number' ? error.line : null,
          message: typeof error.message === 'string' ? error.message : fallbackMessage,
        },
      }
    }
  }
  return { kind: 'error', error: { line: null, message: fallbackMessage } }
}

export function parseDualEnvelope(body: unknown): DualRenderResponse | null {
  if (typeof body !== 'object' || body === null) return null
  const record = body as Record<string, unknown>
  if (!('plantuml' in record) || !('petrinet' in record)) return null
  return {
    plantuml: parseEnvelope(record.plantuml, 'Malformed plantuml envelope'),
    petrinet: parseEnvelope(record.petrinet, 'Malformed petrinet envelope'),
  }
}

export interface PreviewTabState {
  readonly active: PreviewTabId
  activate: (tab: PreviewTabId) => void
}

export function createPreviewTabState(initial: PreviewTabId = DEFAULT_PREVIEW_TAB): PreviewTabState {
  let active = initial
  return {
    get active() {
      return active
    },
    activate(tab: PreviewTabId) {
      active = tab
    },
  }
}
