import { describe, expect, it } from 'vitest'
import { buildLineExplanations } from '../app/lib/lineExplanations'
import type { ExplanationEntry } from '../app/lib/dualEnvelope'

describe('buildLineExplanations', () => {
  it('maps each located entry to its 1-based line number', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 },
      { input: ['start'], explain: 'starts the workflow', lineNumber: 2 },
      { input: [':Hello world;'], explain: 'an action', lineNumber: 3 },
    ]
    expect(buildLineExplanations(explanation)).toEqual(
      new Map([
        [1, 'starts the diagram'],
        [2, 'starts the workflow'],
        [3, 'an action'],
      ]),
    )
  })

  it('skips error entries without a lineNumber', () => {
    const explanation: ExplanationEntry[] = [
      { input: [], explain: 'The input must start with a @start... directive' },
    ]
    expect(buildLineExplanations(explanation).size).toBe(0)
  })

  it('joins multiple entries on the same line in order, newline-separated', () => {
    const explanation: ExplanationEntry[] = [
      { input: ['start'], explain: 'first note', lineNumber: 2 },
      { input: ['start'], explain: 'second note', lineNumber: 2 },
    ]
    expect(buildLineExplanations(explanation).get(2)).toBe('first note\nsecond note')
  })

  it('returns an empty map for an empty or absent explanation array', () => {
    expect(buildLineExplanations([]).size).toBe(0)
  })
})
