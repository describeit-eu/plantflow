import { describe, expect, it } from 'vitest'
import {
  createPreviewTabState,
  DEFAULT_PREVIEW_TAB,
  parseDualEnvelope,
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

  it('exposes the Diagram and Petri Net tabs in order', () => {
    expect(PREVIEW_TABS).toEqual([
      { id: 'plantuml', label: 'Diagram' },
      { id: 'petrinet', label: 'Petri Net' },
    ])
  })
})
