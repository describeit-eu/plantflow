import { EditorSelection, StateEffect, StateField, type Extension } from '@codemirror/state'
import { Decoration, EditorView, hoverTooltip, type DecorationSet, type HoverTooltipSource } from '@codemirror/view'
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

export function explanationTooltipSource(getLineExplanations: () => ReadonlyMap<number, string>): HoverTooltipSource {
  return (view, pos) => {
    const line = view.state.doc.lineAt(pos)
    const text = getLineExplanations().get(line.number)
    if (text === undefined) return null
    return {
      pos: line.from,
      end: line.to,
      above: true,
      create: () => {
        const dom = document.createElement('div')
        dom.className = 'cm-explanation-tooltip'
        dom.textContent = text
        return { dom }
      },
    }
  }
}

export function explanationHoverTooltip(getLineExplanations: () => ReadonlyMap<number, string>): Extension {
  return hoverTooltip(explanationTooltipSource(getLineExplanations))
}
