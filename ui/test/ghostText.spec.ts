import { describe, expect, it } from 'vitest'
import {
  buildGhostTexts,
  GHOST_CAP,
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
    expect(result.get(1)).toEqual({ ghost: '// starts the diagram', tooltip: 'starts the diagram' })
    expect(result.get(2)).toEqual({ ghost: '// starts the workflow', tooltip: 'starts the workflow' })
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
    })
  })

  it('caps the joined explanation text at 60 characters: exactly 60 is unchanged', () => {
    const text60 = 'a'.repeat(60)
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: text60, lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)!.ghost).toBe(`${GHOST_PREFIX}${text60}`)
    expect(result.get(1)!.tooltip).toBe(text60)
  })

  it('truncates 61 characters to 60 plus a single ellipsis in the ghost; the tooltip stays full', () => {
    const text61 = 'b'.repeat(61)
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: text61, lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)!.ghost).toBe(`${GHOST_PREFIX}${'b'.repeat(60)}${GHOST_ELLIPSIS}`)
    expect(result.get(1)!.tooltip).toBe(text61)
  })

  it('counts the cap on explanation text only, not the // prefix', () => {
    expect(GHOST_CAP).toBe(60)
    const text60 = 'c'.repeat(60)
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: text60, lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    expect(result.get(1)!.ghost.length).toBe(GHOST_PREFIX.length + 60)
  })

  it('applies the cap to the joined multi-entry text, not per entry', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['x'], explain: 'd'.repeat(40), lineNumber: 1 },
      { input: ['x'], explain: 'e'.repeat(40), lineNumber: 1 },
    ]
    const result = buildGhostTexts(explanation)
    const joined = `${'d'.repeat(40)}${GHOST_JOIN}${'e'.repeat(40)}`
    expect(joined.length).toBeGreaterThan(60)
    expect(result.get(1)!.ghost).toBe(`${GHOST_PREFIX}${joined.slice(0, 60)}${GHOST_ELLIPSIS}`)
    expect(result.get(1)!.tooltip).toBe(`${'d'.repeat(40)}\n${'e'.repeat(40)}`)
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
