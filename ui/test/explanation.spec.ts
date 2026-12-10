import { describe, expect, it } from 'vitest'
import { parseExplanation } from '../app/lib/explanation'

describe('parseExplanation', () => {
  it('parses located entries with input lines, explain text and lineNumber', () => {
    expect(
      parseExplanation([
        { input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 },
      ]),
    ).toEqual([{ input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 }])
  })

  it('omits lineNumber when the entry has no location', () => {
    expect(parseExplanation([{ input: [], explain: 'general note' }])).toEqual([
      { input: [], explain: 'general note' },
    ])
  })

  it('drops non-string input lines and non-string explain becomes empty', () => {
    expect(
      parseExplanation([{ input: ['a', 42, 'b'], explain: 7, lineNumber: 2 }]),
    ).toEqual([{ input: ['a', 'b'], explain: '', lineNumber: 2 }])
  })

  it('skips non-object items and returns [] for non-arrays', () => {
    expect(parseExplanation([null, 'x', 42, { input: [], explain: 'ok' }])).toEqual([
      { input: [], explain: 'ok' },
    ])
    expect(parseExplanation(null)).toEqual([])
    expect(parseExplanation('text')).toEqual([])
    expect(parseExplanation({})).toEqual([])
  })
})
