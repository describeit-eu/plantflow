import type { ExplanationEntry } from './explanation'

export const GHOST_PREFIX = '// '
export const GHOST_JOIN = ' · '
export const GHOST_CAP = 60
export const GHOST_ELLIPSIS = '…'

export interface LineGhostText {
  ghost: string
  tooltip: string
}

export function buildGhostTexts(explanation: ExplanationEntry[]): Map<number, LineGhostText> {
  const byLine = new Map<number, string[]>()
  for (const entry of explanation) {
    if (entry.lineNumber === undefined) continue
    if (entry.explain === '') continue
    const list = byLine.get(entry.lineNumber)
    if (list === undefined) byLine.set(entry.lineNumber, [entry.explain])
    else list.push(entry.explain)
  }
  const result = new Map<number, LineGhostText>()
  for (const [line, texts] of byLine) {
    const joined = texts.join(GHOST_JOIN)
    const capped = joined.length > GHOST_CAP ? joined.slice(0, GHOST_CAP) + GHOST_ELLIPSIS : joined
    result.set(line, {
      ghost: GHOST_PREFIX + capped,
      tooltip: texts.join('\n'),
    })
  }
  return result
}
