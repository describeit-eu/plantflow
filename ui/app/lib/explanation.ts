export interface ExplanationEntry {
  input: string[]
  explain: string
  lineNumber?: number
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
