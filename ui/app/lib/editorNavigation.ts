import { EditorSelection, StateEffect, StateField, type Extension } from '@codemirror/state'
import { Decoration, EditorView, ViewPlugin, WidgetType, type DecorationSet, type ViewUpdate } from '@codemirror/view'
import type { SelectionRange } from './sourceNavigator'
import { fitGhostText, type LineGhostText } from './ghostText'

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
  constructor(private readonly text: string, private readonly tooltip: string, private readonly truncated: boolean) {
    super()
  }

  override eq(other: GhostTextWidget): boolean {
    return other.text === this.text && other.tooltip === this.tooltip && other.truncated === this.truncated
  }

  override toDOM(): HTMLElement {
    const span = document.createElement('span')
    span.className = 'cm-explanation-ghost'
    span.textContent = this.text
    if (this.truncated) span.title = this.tooltip
    return span
  }
}

const ghostTextsStateField = StateField.define<ReadonlyMap<number, LineGhostText>>({
  create: () => new Map(),
  update: (value, tr) => {
    let next = value
    for (const effect of tr.effects) {
      if (effect.is(setGhostTexts)) next = effect.value
    }
    if (tr.docChanged) next = new Map()
    return next
  },
})

const GHOST_MARGIN_CH = 1
const GHOST_WIDTH_BUFFER_CH = 1

class GhostTextPlugin {
  decorations: DecorationSet
  private availableCh = Number.POSITIVE_INFINITY
  private observer: ResizeObserver | null = null

  constructor(private readonly view: EditorView) {
    this.measureAvailable()
    this.decorations = this.buildDecorations()
    if (typeof ResizeObserver !== 'undefined') {
      this.observer = new ResizeObserver(() => {
        this.measureAvailable()
        this.decorations = this.buildDecorations()
        this.view.dispatch({})
      })
      this.observer.observe(view.contentDOM)
    }
  }

  update(update: ViewUpdate): void {
    if (update.docChanged || update.transactions.some((tr) => tr.effects.some((e) => e.is(setGhostTexts)))) {
      this.decorations = this.buildDecorations()
    }
  }

  destroy(): void {
    this.observer?.disconnect()
  }

  private measureAvailable(): void {
    const content = this.view.contentDOM
    const width = content.clientWidth
    if (!(width > 0)) return
    let charWidth = 0
    try {
      const ctx = document.createElement('canvas').getContext('2d')
      if (ctx) {
        const font = getComputedStyle(content).font
        if (font) ctx.font = font
        charWidth = ctx.measureText('0').width
      }
    } catch {
      charWidth = 0
    }
    if (charWidth > 0) this.availableCh = width / charWidth
  }

  private buildDecorations(): DecorationSet {
    const ghosts = this.view.state.field(ghostTextsStateField)
    const doc = this.view.state.doc
    const ranges = []
    for (const [lineNumber, entry] of ghosts) {
      if (lineNumber < 1 || lineNumber > doc.lines) continue
      const line = doc.line(lineNumber)
      const available = Math.floor(this.availableCh) - line.length - GHOST_MARGIN_CH - GHOST_WIDTH_BUFFER_CH
      const fitted = fitGhostText(entry, available)
      if (fitted === null) continue
      ranges.push(
        Decoration.widget({
          widget: new GhostTextWidget(fitted.ghost, fitted.tooltip, fitted.truncated),
          side: 1,
        }).range(line.to),
      )
    }
    return Decoration.set(ranges, true)
  }
}

export const ghostTextField: Extension = [
  ghostTextsStateField,
  ViewPlugin.fromClass(GhostTextPlugin, { decorations: (plugin) => plugin.decorations }),
]

export function applyGhostTexts(view: EditorView, ghosts: ReadonlyMap<number, LineGhostText>): void {
  view.dispatch({ effects: setGhostTexts.of(ghosts) })
}
