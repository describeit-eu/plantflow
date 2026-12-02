import { EditorSelection, StateEffect, StateField } from '@codemirror/state'
import { Decoration, EditorView, type DecorationSet } from '@codemirror/view'
import type { SelectionRange } from './sourceNavigator'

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
