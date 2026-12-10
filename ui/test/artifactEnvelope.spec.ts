import { describe, expect, it } from 'vitest'
import {
  normalizeError,
  parseArtifactEnvelope,
} from '../app/lib/artifactEnvelope'

describe('parseArtifactEnvelope', () => {
  it('parses an SVG envelope', () => {
    expect(parseArtifactEnvelope({ svg: '<svg>raw</svg>' }, 'fallback')).toEqual({
      kind: 'svg',
      svg: '<svg>raw</svg>',
    })
  })

  it('parses an error envelope with a 1-based line or null', () => {
    expect(
      parseArtifactEnvelope({ error: { line: 3, message: 'Syntax Error?' } }, 'fallback'),
    ).toEqual({ kind: 'error', error: { line: 3, message: 'Syntax Error?' } })
    expect(
      parseArtifactEnvelope({ error: { line: null, message: 'parser message' } }, 'fallback'),
    ).toEqual({ kind: 'error', error: { line: null, message: 'parser message' } })
  })

  it('maps a malformed envelope to an error envelope with the fallback message', () => {
    for (const malformed of [null, 'oops', 42, [], { error: 'nope' }, {}]) {
      expect(parseArtifactEnvelope(malformed, 'fallback message')).toEqual({
        kind: 'error',
        error: { line: null, message: 'fallback message' },
      })
    }
  })
})

describe('normalizeError', () => {
  it('keeps a numeric line and a string message', () => {
    expect(normalizeError({ line: 7, message: 'boom' }, 'fallback')).toEqual({
      line: 7,
      message: 'boom',
    })
  })

  it('falls back on non-string message and non-number line', () => {
    expect(normalizeError({ line: 'x', message: 5 }, 'fallback')).toEqual({
      line: null,
      message: 'fallback',
    })
    expect(normalizeError('nope', 'fallback')).toEqual({ line: null, message: 'fallback' })
    expect(normalizeError(null, 'fallback')).toEqual({ line: null, message: 'fallback' })
  })
})
