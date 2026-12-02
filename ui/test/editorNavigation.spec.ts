// Vitest specs for the CodeMirror half of Source Navigation (ticket #86; spec
// #81 section "Preview ↔ editor wiring"): app/lib/editorNavigation.ts,
// exercised against a REAL EditorView in the jsdom environment. This is the
// one app/lib module that imports CodeMirror (the bridge between the pure
// Source Navigator and the SourceEditor component), and the regression net for
// the selectRange crash: passing `selection.main` (undefined on a
// SelectionRange) to EditorView.scrollIntoView made every Preview Label click
// throw "Cannot read properties of undefined (reading 'to')" inside dispatch.
import { afterEach, describe, expect, it } from 'vitest'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'
import { applySourceNavigation, navigationHighlightField } from '../app/lib/editorNavigation'
import { rangeOf } from './helpers'

const DOC = '@startuml\nstart\n:Receive order;\n:Ship order;\n:Ship order;\n:See the [[https://plantuml.com PlantUML documentation]];\nend\n@enduml\n'

/** A real CodeMirror editor on a live DOM host, with the navigation highlight field installed. */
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

/** The text covered by the Source Navigation highlight marks currently rendered in the editor DOM. */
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
