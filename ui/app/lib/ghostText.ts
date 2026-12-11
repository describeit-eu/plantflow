import type { ExplanationEntry } from './explanation'

export const GHOST_PREFIX = '// '
export const GHOST_JOIN = ' · '
export const GHOST_ELLIPSIS = '…'

export interface LineGhostText {
  ghost: string
  tooltip: string
  truncated: boolean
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
    result.set(line, {
      ghost: GHOST_PREFIX + texts.join(GHOST_JOIN),
      tooltip: texts.join('\n'),
      truncated: false,
    })
  }
  return result
}

export function fitGhostText(entry: LineGhostText, availableCh: number): LineGhostText | null {
  if (availableCh <= 0) return null
  if (entry.ghost.length <= availableCh) return entry
  const keep = availableCh - 1
  return {
    ghost: entry.ghost.slice(0, keep) + GHOST_ELLIPSIS,
    tooltip: entry.tooltip,
    truncated: true,
  }
}
