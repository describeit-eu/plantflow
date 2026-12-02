// The CodeMirror half of Source Navigation (ticket #86; spec #81 section
// "Preview ↔ editor wiring"): applying a resolved selection range to a live
// EditorView. Unlike the other app/lib modules this one imports CodeMirror —
// it is the thin bridge between the pure Source Navigator (sourceNavigator.ts)
// and the SourceEditor component — and it is covered by
// test/editorNavigation.spec.ts against a real EditorView in the jsdom
// environment.
//
// The highlight mark (kept visible after the editor loses focus) is a
// decoration supplied by navigationHighlightField: the next Source Navigation
// replaces it (via the setNavigationHighlight effect) and any document change
// clears it, so the mark never points at stale text.
import { EditorSelection, StateEffect, StateField } from '@codemirror/state'
import { Decoration, EditorView, type DecorationSet } from '@codemirror/view'
import type { SelectionRange } from './sourceNavigator'

/** Replaces the Source Navigation highlight mark (see navigationHighlightField). */
export const setNavigationHighlight = StateEffect.define<DecorationSet>()

/** The decoration field carrying the Source Navigation highlight mark. */
export const navigationHighlightField = StateField.define<DecorationSet>({
  create: () => Decoration.none,
  update: (value, tr) => {
    let next = value.map(tr.changes)
    for (const effect of tr.effects) {
      if (effect.is(setNavigationHighlight)) next = effect.value
    }
    if (tr.docChanged) next = Decoration.none // any edit clears the mark
    return next
  },
  provide: (field) => EditorView.decorations.from(field),
})

const navigationHighlightMark = Decoration.mark({ class: 'cm-source-navigation-highlight' })

/**
 * Source Navigation on a live editor: selects `range`, scrolls it into view,
 * adds the highlight mark over the same range and focuses the editor, so the
 * user can start typing at the selected text immediately.
 *
 * EditorSelection.range returns a SelectionRange — it has from/to but no
 * `.main` (that getter lives on EditorSelection, the range SET) — so the range
 * itself is passed to scrollIntoView, which accepts a SelectionRange directly.
 * Passing `selection.main` here yielded undefined and made dispatch throw
 * "Cannot read properties of undefined (reading 'to')" on every Preview Label
 * click (regression spec in test/editorNavigation.spec.ts).
 */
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
