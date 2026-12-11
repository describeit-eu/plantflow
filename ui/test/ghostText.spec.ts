import { describe, expect, it } from 'vitest'
import {
  buildGhostTexts,
  fitGhostText,
  GHOST_ELLIPSIS,
  GHOST_JOIN,
  GHOST_PREFIX,
} from '../app/lib/ghostText'
import type { ExplanationEntry } from '../app/lib/explanation'

describe('buildGhostTexts', () => {
  it('maps each located entry to ghost text with the // prefix and tooltip text without prefix', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 },
      { input: ['start'], explain: 'starts the workflow', lineNumber: 2 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)).toEqual({ ghost: '// starts the diagram', tooltip: 'starts the diagram', truncated: false })
    expect(result.get(2)).toEqual({ ghost: '// starts the workflow', tooltip: 'starts the workflow', truncated: false })
  })

  it('joins several entries on one line with " · " in the ghost and newline in the tooltip, preserving order', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['start'], explain: 'first note', lineNumber: 2 },
      { input: ['start'], explain: 'second note', lineNumber: 2 },
      { input: ['start'], explain: 'third note', lineNumber: 2 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(2)).toEqual({
      ghost: `// first note${GHOST_JOIN}second note${GHOST_JOIN}third note`,
      tooltip: 'first note\nsecond note\nthird note',
      truncated: false,
    })
  })

  it('does not cap the ghost text: even very long explanations render in full, marked untruncated', () => {
    const longText = 'x'.repeat(200)
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: longText, lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)!.ghost).toBe(`${GHOST_PREFIX}${longText}`)
    expect(result.get(1)!.tooltip).toBe(longText)
    expect(result.get(1)!.truncated).toBe(false)
  })

  it('skips entries without a lineNumber (error entries)', () => {
    const explanation: ExplanationEntry[] = [
      { input: [], explain: 'The input must start with a @start... directive' },
      { input: ['start'], explain: 'valid', lineNumber: 2 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.size).toBe(1)
    expect(result.has(1)).toBe(false)
    expect(result.get(2)).toBeDefined()
  })

  it('skips entries with an empty explain text', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: '', lineNumber: 1 },
      { input: ['y'], explain: 'real', lineNumber: 2 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.has(1)).toBe(false)
    expect(result.get(2)!.ghost).toBe('// real')
  })

  it('returns an empty map for an empty explanation array', () => {
    expect(buildGhostTexts([]).size).toBe(0)
  })

  it('preserves entry order when several entries share a line', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: 'alpha', lineNumber: 1 },
      { input: ['x'], explain: 'beta', lineNumber: 1 },
      { input: ['x'], explain: 'gamma', lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)!.tooltip).toBe('alpha\nbeta\ngamma')
    expect(result.get(1)!.ghost).toBe(`// alpha${GHOST_JOIN}beta${GHOST_JOIN}gamma`)
  })
})

describe('fitGhostText', () => {
  const entry = { ghost: '// abcdefghij', tooltip: 'abcdefghij', truncated: false }

  it('returns the entry unchanged when it fits within the available width', () => {
    expect(fitGhostText(entry, 13)).toEqual(entry)
    expect(fitGhostText(entry, 100)).toEqual(entry)
    expect(fitGhostText(entry, Number.POSITIVE_INFINITY)).toEqual(entry)
  })

  it('cuts the ghost to the available width with a single ellipsis and marks it truncated', () => {
    const fitted = fitGhostText(entry, 8)!
    expect(fitted.ghost).toBe(`// abcd${GHOST_ELLIPSIS}`)
    expect(fitted.ghost.length).toBe(8)
    expect(fitted.tooltip).toBe('abcdefghij')
    expect(fitted.truncated).toBe(true)
  })

  it('keeps the tooltip and forces truncated when the entry was already truncated', () => {
    const capped = { ghost: `${GHOST_PREFIX}${'x'.repeat(60)}${GHOST_ELLIPSIS}`, tooltip: 'full', truncated: true }
    const fitted = fitGhostText(capped, 10)!
    expect(fitted.ghost.length).toBe(10)
    expect(fitted.ghost.endsWith(GHOST_ELLIPSIS)).toBe(true)
    expect(fitted.tooltip).toBe('full')
    expect(fitted.truncated).toBe(true)
  })

  it('returns null when there is no room at all, so no widget adds scroll width', () => {
    expect(fitGhostText(entry, 0)).toBeNull()
    expect(fitGhostText(entry, -5)).toBeNull()
  })
})
