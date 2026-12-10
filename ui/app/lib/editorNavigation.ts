import { EditorSelection, StateEffect, StateField, type Extension } from '@codemirror/state'
import { Decoration, EditorView, WidgetType, type DecorationSet } from '@codemirror/view'
import type { SelectionRange } from './sourceNavigator'
import type { LineGhostText } from './ghostText'

export const setNavigationHighlight = StateEffect.define<DecorationSet>()

export const navigationHighlightField = StateField.define<DecorationSet>({
  create: () => Decoration.none,
  update: (value, tr) => {
    let next = value.map(tr.changes)
    for (const effect of tr.effects) {
      if (effect.is(setNavigationHighlight)) next = effect.value
    }
    if (tr.docChanged) next = Decoration.none
    return next
  },
  provide: (field) => EditorView.decorations.from(field),
})

const navigationHighlightMark = Decoration.mark({ class: 'cm-source-navigation-highlight' })

export function applySourceNavigation(view: EditorView, range: SelectionRange): void {
  const selection = EditorSelection.range(range.from, range.to)
  view.dispatch({
    selection,
    effects: [
      EditorView.scrollIntoView(selection, { y: 'center' }),
      setNavigationHighlight.of(Decoration.set([navigationHighlightMark.range(range.from, range.to)])),
    ],
  })
  view.focus()
}

export const setGhostTexts = StateEffect.define<ReadonlyMap<number, LineGhostText>>()

class GhostTextWidget extends WidgetType {
  constructor(private readonly text: string, private readonly tooltip: string) {
    super()
  }

  override eq(other: GhostTextWidget): boolean {
    return other.text === this.text && other.tooltip === this.tooltip
  }

  override toDOM(): HTMLElement {
    const span = document.createElement('span')
    span.className = 'cm-explanation-ghost'
    span.textContent = this.text
    span.title = this.tooltip
    return span
  }
}

function buildGhostDecorations(doc: { lines: number; line: (n: number) => { from: number; to: number; number: number } }, ghosts: ReadonlyMap<number, LineGhostText>): DecorationSet {
  const ranges = []
  for (const [lineNumber, { ghost, tooltip }] of ghosts) {
    if (lineNumber < 1 || lineNumber > doc.lines) continue
    const line = doc.line(lineNumber)
    ranges.push(
      Decoration.widget({
        widget: new GhostTextWidget(ghost, tooltip),
        side: 1,
      }).range(line.to),
    )
  }
  return Decoration.set(ranges, true)
}

export const ghostTextField = StateField.define<DecorationSet>({
  create: () => Decoration.none,
  update: (value, tr) => {
    let next = value.map(tr.changes)
    for (const effect of tr.effects) {
      if (effect.is(setGhostTexts)) next = buildGhostDecorations(tr.state.doc, effect.value)
    }
    if (tr.docChanged) next = Decoration.none
    return next
  },
  provide: (field) => EditorView.decorations.from(field),
})

export function applyGhostTexts(view: EditorView, ghosts: ReadonlyMap<number, LineGhostText>): void {
  view.dispatch({ effects: setGhostTexts.of(ghosts) })
}
