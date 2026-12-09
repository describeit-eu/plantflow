import { describe, expect, it } from 'vitest'
import {
  createPreviewTabState,
  DEFAULT_PREVIEW_TAB,
  parseDualEnvelope,
  parseExplanation,
  PREVIEW_TABS,
} from '../app/lib/dualEnvelope'

describe('parseDualEnvelope', () => {
  it('parses a 200 body with both SVGs', () => {
    const parsed = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { svg: '<svg>net</svg>' },
    })
    expect(parsed).toEqual({
      plantuml: { kind: 'svg', svg: '<svg>raw</svg>' },
      petrinet: { kind: 'svg', svg: '<svg>net</svg>' },
      explanation: [],
    })
  })

  it('parses per-artifact errors independently: a 1-based line on one side, null on the other', () => {
    const parsed = parseDualEnvelope({
      plantuml: { error: { line: 3, message: 'Syntax Error?' } },
      petrinet: { error: { line: null, message: "Diagram must contain 'end' or 'stop'" } },
    })
    expect(parsed?.plantuml).toEqual({
      kind: 'error',
      error: { line: 3, message: 'Syntax Error?' },
    })
    expect(parsed?.petrinet).toEqual({
      kind: 'error',
      error: { line: null, message: "Diagram must contain 'end' or 'stop'" },
    })
  })

  it('keeps a succeeded artifact as an SVG under a 422 body', () => {
    const parsed = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { error: { line: null, message: 'parser message' } },
    })
    expect(parsed?.plantuml.kind).toBe('svg')
    expect(parsed?.petrinet.kind).toBe('error')
  })

  it('returns null for malformed bodies: non-objects and bodies without both keys', () => {
    expect(parseDualEnvelope(null)).toBeNull()
    expect(parseDualEnvelope('text')).toBeNull()
    expect(parseDualEnvelope(42)).toBeNull()
    expect(parseDualEnvelope([])).toBeNull()
    expect(parseDualEnvelope({})).toBeNull()
    expect(parseDualEnvelope({ plantuml: { svg: '<svg/>' } })).toBeNull()
    expect(parseDualEnvelope({ svg: '<svg/>' })).toBeNull()
  })

  it('maps a malformed artifact envelope to an error envelope with a fallback message', () => {
    const parsed = parseDualEnvelope({ plantuml: 'oops', petrinet: { error: 'nope' } })
    expect(parsed?.plantuml).toEqual({
      kind: 'error',
      error: { line: null, message: 'Malformed plantuml envelope' },
    })
    expect(parsed?.petrinet).toEqual({
      kind: 'error',
      error: { line: null, message: 'Malformed petrinet envelope' },
    })
  })

  it('normalizes a non-string svg, a non-number line and a non-string message', () => {
    const parsed = parseDualEnvelope({
      plantuml: { svg: 42 },
      petrinet: { error: { line: '3', message: 7 } },
    })
    expect(parsed?.plantuml).toEqual({
      kind: 'error',
      error: { line: null, message: 'Malformed plantuml envelope' },
    })
    expect(parsed?.petrinet).toEqual({
      kind: 'error',
      error: { line: null, message: 'Malformed petrinet envelope' },
    })
  })

  it('parses the explanation array: entries with and without lineNumber', () => {
    const parsed = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { svg: '<svg>net</svg>' },
      explanation: [
        { input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 },
        { input: ['start'], explain: 'starts the workflow', lineNumber: 2 },
      ],
    })
    expect(parsed?.explanation).toEqual([
      { input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1 },
      { input: ['start'], explain: 'starts the workflow', lineNumber: 2 },
    ])
  })

  it('keeps PlantUML error entries (empty input, no lineNumber key) as data', () => {
    const parsed = parseDualEnvelope({
      plantuml: { error: { line: null, message: 'No @startuml found in the source' } },
      petrinet: { error: { line: null, message: 'parser message' } },
      explanation: [{ input: [], explain: 'The input must start with a @start... directive' }],
    })
    expect(parsed?.explanation).toEqual([
      { input: [], explain: 'The input must start with a @start... directive' },
    ])
    expect('lineNumber' in (parsed?.explanation[0] ?? {})).toBe(false)
  })

  it('maps an absent or malformed explanation key to an empty array (older servers keep working)', () => {
    const without = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { svg: '<svg>net</svg>' },
    })
    expect(without?.explanation).toEqual([])
    const malformed = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { svg: '<svg>net</svg>' },
      explanation: 'oops',
    })
    expect(malformed?.explanation).toEqual([])
    const nullKey = parseDualEnvelope({
      plantuml: { svg: '<svg>raw</svg>' },
      petrinet: { svg: '<svg>net</svg>' },
      explanation: null,
    })
    expect(nullKey?.explanation).toEqual([])
  })
})

describe('parseExplanation', () => {
  it('returns [] for non-array input', () => {
    expect(parseExplanation(undefined)).toEqual([])
    expect(parseExplanation(null)).toEqual([])
    expect(parseExplanation({})).toEqual([])
    expect(parseExplanation('text')).toEqual([])
  })

  it('normalizes entry fields: non-string input lines dropped, non-string explain to empty, non-number lineNumber omitted', () => {
    expect(
      parseExplanation([
        { input: ['start', 42, null], explain: 7, lineNumber: '2' },
        'not an object',
        { input: 'start', explain: 'no input array' },
      ]),
    ).toEqual([
      { input: ['start'], explain: '', },
      { input: [], explain: 'no input array' },
    ])
  })

  it('keeps a numeric lineNumber on the entry', () => {
    expect(parseExplanation([{ input: ['end'], explain: 'ends the diagram', lineNumber: 5 }])).toEqual([
      { input: ['end'], explain: 'ends the diagram', lineNumber: 5 },
    ])
  })
})

describe('createPreviewTabState', () => {
  it('defaults to the plantuml Diagram tab', () => {
    expect(DEFAULT_PREVIEW_TAB).toBe('plantuml')
    expect(createPreviewTabState().active).toBe('plantuml')
  })

  it('switches the active tab and keeps it', () => {
    const tabs = createPreviewTabState()
    tabs.activate('petrinet')
    expect(tabs.active).toBe('petrinet')
    tabs.activate('plantuml')
    expect(tabs.active).toBe('plantuml')
  })

  it('switches to the Explanation tab and back', () => {
    const tabs = createPreviewTabState()
    tabs.activate('explanation')
    expect(tabs.active).toBe('explanation')
    tabs.activate('plantuml')
    expect(tabs.active).toBe('plantuml')
  })

  it('exposes the Diagram, Petri Net and Explanation tabs in order', () => {
    expect(PREVIEW_TABS).toEqual([
      { id: 'plantuml', label: 'Diagram' },
      { id: 'petrinet', label: 'Petri Net' },
      { id: 'explanation', label: 'Explanation' },
    ])
  })
})
