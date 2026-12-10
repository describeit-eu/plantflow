export interface ArtifactError {
  line: number | null
  message: string
}

export type ArtifactEnvelope =
  | { kind: 'svg'; svg: string }
  | { kind: 'error'; error: ArtifactError }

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

export function parseArtifactEnvelope(
  value: unknown,
  fallbackMessage: string,
): ArtifactEnvelope {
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
