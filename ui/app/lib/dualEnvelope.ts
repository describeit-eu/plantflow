export type PreviewTabId = 'plantuml' | 'petrinet' | 'explanation'

export interface ArtifactError {
  line: number | null
  message: string
}

export type ArtifactEnvelope =
  | { kind: 'svg'; svg: string }
  | { kind: 'error'; error: ArtifactError }

export interface ExplanationEntry {
  input: string[]
  explain: string
  lineNumber?: number
}

export interface DualRenderResponse {
  plantuml: ArtifactEnvelope
  petrinet: ArtifactEnvelope
  explanation: ExplanationEntry[]
}

export const PREVIEW_TABS: ReadonlyArray<{ id: PreviewTabId; label: string }> = [
  { id: 'plantuml', label: 'Diagram' },
  { id: 'petrinet', label: 'Petri Net' },
  { id: 'explanation', label: 'Explanation' },
]

export const DEFAULT_PREVIEW_TAB: PreviewTabId = 'plantuml'

export function normalizeError(
  error: unknown,
  fallbackMessage: string,
): ArtifactError {
  if (typeof error === 'object' && error !== null) {
    const record = error as Record<string, unknown>
    return {
      line: typeof record.line === 'number' ? record.line : null,
      message: typeof record.message === 'string' ? record.message : fallbackMessage,
    }
  }
  return { line: null, message: fallbackMessage }
}

function parseEnvelope(value: unknown, fallbackMessage: string): ArtifactEnvelope {
  if (typeof value === 'object' && value !== null) {
    const envelope = value as Record<string, unknown>
    if (typeof envelope.svg === 'string') {
      return { kind: 'svg', svg: envelope.svg }
    }
    if ('error' in envelope) {
      return { kind: 'error', error: normalizeError(envelope.error, fallbackMessage) }
    }
  }
  return { kind: 'error', error: { line: null, message: fallbackMessage } }
}

export function parseExplanation(value: unknown): ExplanationEntry[] {
  if (!Array.isArray(value)) return []
  const entries: ExplanationEntry[] = []
  for (const item of value) {
    if (typeof item !== 'object' || item === null) continue
    const record = item as Record<string, unknown>
    const input = Array.isArray(record.input)
      ? record.input.filter((line): line is string => typeof line === 'string')
      : []
    const explain = typeof record.explain === 'string' ? record.explain : ''
    const entry: ExplanationEntry = { input, explain }
    if (typeof record.lineNumber === 'number') entry.lineNumber = record.lineNumber
    entries.push(entry)
  }
  return entries
}

export function parseDualEnvelope(body: unknown): DualRenderResponse | null {
  if (typeof body !== 'object' || body === null) return null
  const record = body as Record<string, unknown>
  if (!('plantuml' in record) || !('petrinet' in record)) return null
  return {
    plantuml: parseEnvelope(record.plantuml, 'Malformed plantuml envelope'),
    petrinet: parseEnvelope(record.petrinet, 'Malformed petrinet envelope'),
    explanation: parseExplanation(record.explanation),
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
