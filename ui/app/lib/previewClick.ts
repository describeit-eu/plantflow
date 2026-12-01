// The preview click routing (spec #81 section "Preview ↔ editor wiring";
// Source Navigation is ticket #86, Hyperlink clicks are ticket #87): the
// framework-free seam for the /editor page's delegated click handler on the
// Diagram Preview. No Vue and no CodeMirror imports — DOM types only (jsdom
// in the specs). Given a click on the live preview surface it
//   - intercepts every anchor click (preventDefault), so the editor page
//     itself never navigates away;
//   - applies the Hyperlink policy: an allowlisted href (http:, https:,
//     mailto: — isAllowedHyperlinkScheme in sourceNavigator.ts) opens in a new
//     tab with noopener,noreferrer, while every other scheme or a relative
//     target NEVER opens (the window.open call sits behind the injectable
//     `windowOpen` seam, so the specs assert open/no-open without a real
//     browser);
//   - runs Source Navigation on the clicked label's search text (the href for
//     a Hyperlink) in BOTH cases, resolving the {from, to} range against the
//     CURRENT editor document.
import {
  isAllowedHyperlinkScheme,
  type LabeledTextElement,
  type SelectionRange,
  type SourceNavigator,
} from './sourceNavigator'

/**
 * The window.open seam (ticket #87): injectable so the Vitest specs can assert
 * open/no-open without a real browser. Same signature as window.open.
 */
export type WindowOpen = (url: string, target: string, windowFeatures: string) => unknown

/** The browser default — only ever called from a client-side click handler. */
export const browserWindowOpen: WindowOpen = (url, target, windowFeatures) => {
  window.open(url, target, windowFeatures)
}

/**
 * The Hyperlink policy of a preview click (ticket #87, spec #81): an
 * allowlisted href (http:, https:, mailto:) is opened in a new tab with
 * noopener,noreferrer (no opener access); every other scheme or a relative
 * target is NEVER opened — the allowlist gate is in the name. Returns whether
 * anything was opened. The `open` seam defaults to the browser's window.open.
 */
export function openHyperlinkIfAllowlisted(href: string | null | undefined, open: WindowOpen = browserWindowOpen): boolean {
  if (href == null || !isAllowedHyperlinkScheme(href)) return false
  open(href, '_blank', 'noopener,noreferrer')
  return true
}

/** What the /editor page hands to routePreviewClick for one preview click. */
export interface PreviewClickOptions {
  /** The live preview surface holding the inserted SVG. */
  surface: Node | null
  /** The Preview Labels of the current preview, each paired with its live <text> element. */
  labels: readonly LabeledTextElement[]
  /** The CURRENT editor document — all matching happens against it. */
  document: string
  /** The window.open seam; defaults to the browser's window.open. */
  windowOpen?: WindowOpen
}

/** The observable outcome of one preview click. */
export interface PreviewClickOutcome {
  /** True when preventDefault ran (the click was inside an anchor): the editor page never navigates. */
  readonly defaultPrevented: boolean
  /** True when the clicked Hyperlink's href was opened in a new tab (allowlisted scheme only). */
  readonly opened: boolean
  /** The Source Navigation range for the clicked label (its href for a Hyperlink), or null. */
  readonly range: SelectionRange | null
}

/** The inert outcome of a click that routes nowhere: intercepted or not, but neither opened nor navigated. */
const inert = (defaultPrevented: boolean): PreviewClickOutcome => ({ defaultPrevented, opened: false, range: null })

/**
 * Routes one click on the Diagram Preview (tickets #86 + #87). The clicked
 * element is mapped to its Preview Label through the stored live-DOM pairing;
 * only labels whose search text occurs in the current document are actionable
 * (unmatched labels stay inert), but every anchor click is intercepted
 * regardless. An allowlisted Hyperlink href opens in a new tab; in both cases
 * Source Navigation runs on the label's search text (the href for a
 * Hyperlink), with the usual occurrence cycling.
 */
export function routePreviewClick(
  event: { target: EventTarget | null; preventDefault: () => void },
  navigator: SourceNavigator,
  options: PreviewClickOptions,
): PreviewClickOutcome {
  const target = event.target
  if (!(target instanceof Element)) return inert(false)
  let defaultPrevented = false
  if (target.closest('a')) {
    // Every anchor click is intercepted: the editor page never navigates away.
    event.preventDefault()
    defaultPrevented = true
  }
  const textEl = target.closest('text')
  const surface = options.surface
  if (!textEl || !surface || !surface.contains(textEl)) {
    return inert(defaultPrevented)
  }
  const pair = options.labels.find(({ el }) => el === textEl)
  if (!pair || !navigator.isClickable(pair.label, options.document)) {
    return inert(defaultPrevented)
  }
  // Hyperlink policy (#87): open an allowlisted href in a new tab; never any
  // other scheme or a relative target. The windowOpen default is applied by
  // openHyperlinkIfAllowlisted's default parameter (undefined falls through).
  const opened = openHyperlinkIfAllowlisted(pair.label.href, options.windowOpen)
  // Source Navigation (#86) runs on the href in BOTH cases (opened or not).
  const range = navigator.navigate(pair.label, options.document)
  return { defaultPrevented, opened, range }
}
