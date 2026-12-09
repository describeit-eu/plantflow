import type { ExplanationEntry } from './dualEnvelope'

export function buildLineExplanations(explanation: ExplanationEntry[]): Map<number, string> {
  const byLine = new Map<number, string>()
  for (const entry of explanation) {
    if (entry.lineNumber === undefined) continue
    const previous = byLine.get(entry.lineNumber)
    byLine.set(entry.lineNumber, previous === undefined ? entry.explain : `${previous}\n${entry.explain}`)
  }
  return byLine
}
