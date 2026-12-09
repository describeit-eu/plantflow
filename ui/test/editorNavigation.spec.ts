import { afterEach, describe, expect, it } from 'vitest'
import { EditorState } from '@codemirror/state'
import { EditorView, type Tooltip } from '@codemirror/view'
import { applySourceNavigation, explanationTooltipSource, navigationHighlightField } from '../app/lib/editorNavigation'
import { rangeOf } from './helpers'

const DOC = '@startuml\nstart\n:Receive order;\n:Ship order;\n:Ship order;\n:See the [[https://plantuml.com PlantUML documentation]];\nend\n@enduml\n'

function createEditor(doc: string = DOC): EditorView {
  const host = document.createElement('div')
  document.body.appendChild(host)
  return new EditorView({
    parent: host,
    state: EditorState.create({ doc, extensions: [navigationHighlightField] }),
  })
}

let view: EditorView | null = null

afterEach(() => {
  view?.destroy()
  view = null
  document.body.innerHTML = ''
})

function highlightedTexts(): string[] {
  return Array.from(view!.dom.querySelectorAll('.cm-source-navigation-highlight')).map((el) => el.textContent ?? '')
}

describe('applySourceNavigation', () => {
  it('regression: dispatching the navigation selection does not throw (scrollIntoView received the range itself, not the undefined `selection.main`)', () => {
    view = createEditor()
    const range = rangeOf(DOC, 'Receive order')
    expect(() => applySourceNavigation(view!, range)).not.toThrow()
  })

  it('selects exactly the resolved range in the editor', () => {
    view = createEditor()
    const range = rangeOf(DOC, 'Receive order')
    applySourceNavigation(view, range)
    const main = view.state.selection.main
    expect({ from: main.from, to: main.to }).toEqual(range)
    expect(view.state.sliceDoc(main.from, main.to)).toBe('Receive order')
  })

  it('selects a range that is not at the start of a line (e.g. a Hyperlink href)', () => {
    view = createEditor()
    const range = rangeOf(DOC, 'https://plantuml.com')
    applySourceNavigation(view, range)
    const main = view.state.selection.main
    expect({ from: main.from, to: main.to }).toEqual(range)
    expect(view.state.sliceDoc(main.from, main.to)).toBe('https://plantuml.com')
  })

  it('renders the highlight mark over the selected range', () => {
    view = createEditor()
    applySourceNavigation(view, rangeOf(DOC, 'Ship order'))
    expect(highlightedTexts()).toEqual(['Ship order'])
  })

  it('replaces the previous highlight mark on the next Source Navigation', () => {
    view = createEditor()
    applySourceNavigation(view, rangeOf(DOC, 'Receive order'))
    applySourceNavigation(view, rangeOf(DOC, 'Ship order'))
    expect(highlightedTexts()).toEqual(['Ship order'])
  })

  it('clears the highlight mark on any document change, so it never points at stale text', () => {
    view = createEditor()
    applySourceNavigation(view, rangeOf(DOC, 'Receive order'))
    expect(highlightedTexts()).toEqual(['Receive order'])
    view.dispatch({ changes: { from: 0, insert: ' ' } })
    expect(highlightedTexts()).toEqual([])
  })
})

describe('explanationTooltipSource', () => {
  const lineOf = (text: string): number => DOC.split('\n').findIndex((l) => l.includes(text)) + 1
  const posInLine = (text: string): number => DOC.indexOf(text)

  it('returns a tooltip spanning the hovered line with the explanation text when the line has an entry', () => {
    view = createEditor()
    const source = explanationTooltipSource(() => new Map([[3, 'explains :Receive order;']]))
    const tooltip = source(view, posInLine(':Receive order;'), 1) as Tooltip
    expect(tooltip).not.toBeNull()
    const line3 = view!.state.doc.line(3)
    expect(tooltip.pos).toBe(line3.from)
    expect(tooltip.end).toBe(line3.to)
    expect(tooltip.above).toBe(true)
    const tooltipView = tooltip.create(view!)
    expect(tooltipView.dom.textContent).toBe('explains :Receive order;')
    expect(tooltipView.dom.className).toBe('cm-explanation-tooltip')
  })

  it('returns null for a line without an explanation entry', () => {
    view = createEditor()
    const source = explanationTooltipSource(() => new Map([[3, 'explains :Receive order;']]))
    expect(source(view, posInLine('start'), 1)).toBeNull()
  })

  it('reads the map through the getter at hover time, so a new render response replaces the tooltips', () => {
    view = createEditor()
    let current = new Map([[lineOf('start'), 'starts the workflow']])
    const source = explanationTooltipSource(() => current)
    const first = source(view!, posInLine('start'), 1) as Tooltip
    expect(first.create(view!).dom.textContent).toBe('starts the workflow')
    current = new Map([[lineOf(':Ship order;'), 'ships the order']])
    expect((source(view!, posInLine('start'), 1) as Tooltip | null)).toBeNull()
    const second = source(view!, posInLine(':Ship order;'), 1) as Tooltip
    expect(second.create(view!).dom.textContent).toBe('ships the order')
  })
})
