import { afterEach, describe, expect, it } from 'vitest'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'
import { applyGhostTexts, applySourceNavigation, ghostTextField, navigationHighlightField } from '../app/lib/editorNavigation'
import type { LineGhostText } from '../app/lib/ghostText'
import { rangeOf } from './helpers'

const DOC = '@startuml\nstart\n:Receive order;\n:Ship order;\n:Ship order;\n:See the [[https://plantuml.com PlantUML documentation]];\nend\n@enduml\n'

function createEditor(doc: string = DOC): EditorView {
  const host = document.createElement('div')
  document.body.appendChild(host)
  return new EditorView({
    parent: host,
    state: EditorState.create({ doc, extensions: [navigationHighlightField, ghostTextField] }),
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

function ghostElements(): HTMLElement[] {
  return Array.from(view!.dom.querySelectorAll('.cm-explanation-ghost'))
}

function ghostsFor(map: Record<number, LineGhostText>): Map<number, LineGhostText> {
  return new Map(Object.entries(map).map(([k, v]) => [Number(k), v]))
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

describe('ghostTextField', () => {
  it('renders a ghost widget at the end of each explained line only', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// starts the workflow', tooltip: 'starts the workflow', truncated: false },
      3: { ghost: '// explains receive', tooltip: 'explains receive', truncated: false },
    }))
    const ghosts = ghostElements()
    expect(ghosts).toHaveLength(2)
    expect(ghosts.map((el) => el.textContent)).toEqual(['// starts the workflow', '// explains receive'])
    const line2 = view.state.doc.line(2)
    const line3 = view.state.doc.line(3)
    const ghost2 = ghosts.find((el) => el.textContent === '// starts the workflow')!
    const ghost3 = ghosts.find((el) => el.textContent === '// explains receive')!
    expect(ghost2.compareDocumentPosition(ghost3)).toBe(Node.DOCUMENT_POSITION_FOLLOWING)
    expect(view.state.doc.lineAt(line2.to).number).toBe(2)
    expect(view.state.doc.lineAt(line3.to).number).toBe(3)
  })

  it('sets the title attribute to the full untruncated tooltip text only when the ghost is truncated', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// starts the workflow', tooltip: 'starts the workflow', truncated: false },
      3: { ghost: `// ${'x'.repeat(60)}…`, tooltip: 'x'.repeat(200), truncated: true },
    }))
    const ghosts = ghostElements()
    expect(ghosts).toHaveLength(2)
    const untruncated = ghosts.find((el) => el.title === '')!
    expect(untruncated.textContent).toBe('// starts the workflow')
    const truncated = ghosts.find((el) => el.title !== '')!
    expect(truncated.title).toBe('x'.repeat(200))
  })

  it('shows no ghost for unexplained lines', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// only line 2', tooltip: 'only line 2', truncated: false },
    }))
    const line1 = view.state.doc.line(1)
    const line1Text = view.dom.querySelector('.cm-line')!
    expect(line1Text.querySelector('.cm-explanation-ghost')).toBeNull()
    expect(view.dom.querySelectorAll('.cm-explanation-ghost')).toHaveLength(1)
    expect(view.state.doc.lineAt(line1.to).number).toBe(1)
  })

  it('clears all ghost decorations on any document change', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// starts', tooltip: 'starts', truncated: false },
      3: { ghost: '// receive', tooltip: 'receive', truncated: false },
    }))
    expect(ghostElements()).toHaveLength(2)
    view.dispatch({ changes: { from: 0, insert: ' ' } })
    expect(ghostElements()).toHaveLength(0)
  })

  it('rebuilds ghost decorations when a new map arrives via the effect', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// old', tooltip: 'old text', truncated: false },
    }))
    expect(ghostElements().map((el) => el.textContent)).toEqual(['// old'])
    view.dispatch({ changes: { from: 0, insert: ' ' } })
    expect(ghostElements()).toHaveLength(0)
    applyGhostTexts(view, ghostsFor({
      3: { ghost: '// fresh', tooltip: 'fresh text', truncated: false },
    }))
    const ghosts = ghostElements()
    expect(ghosts).toHaveLength(1)
    expect(ghosts[0].textContent).toBe('// fresh')
  })

  it('leaves the document content unaffected (ghost is non-editable widget, not text)', () => {
    view = createEditor()
    applyGhostTexts(view, ghostsFor({
      2: { ghost: '// ghost text', tooltip: 'tooltip', truncated: false },
    }))
    expect(view.state.doc.toString()).toBe(DOC)
    expect(view.state.sliceDoc()).toBe(DOC)
  })

  it('does not add horizontal scroll width beyond the capped ghost', () => {
    view = createEditor()
    const longExplanation = 'x'.repeat(200)
    applyGhostTexts(view, ghostsFor({
      2: { ghost: `// ${'x'.repeat(60)}…`, tooltip: longExplanation, truncated: true },
    }))
    const scroller = view.dom.querySelector('.cm-scroller') as HTMLElement
    const content = view.dom.querySelector('.cm-content') as HTMLElement
    expect(scroller.scrollWidth).toBeLessThanOrEqual(content.clientWidth + 1)
  })
})
