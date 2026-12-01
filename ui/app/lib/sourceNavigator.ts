// The Source Navigator (ticket #86; spec #81 section "Source Navigator"): the
// framework-free, testable seam between the Diagram Preview and the editor.
// No Vue and no CodeMirror imports — given sanitised SVG markup (or the live
// inserted preview DOM) and the current editor document it extracts Preview
// Labels, decides which are clickable, and resolves a click to a selection
// range {from, to} with occurrence cycling. Labels extracted from the live DOM
// are paired with their <text> elements (extractFromDocument), so the
// element↔label pairing stays 1:1 even when empty <text> fragments are present.
//
// Matching is raw, case-sensitive, non-overlapping substring search over the
// CURRENT document (never over the source snapshot the SVG was rendered from).
// Fragments are never merged: every non-empty SVG <text> element is its own
// Preview Label, so a label split around a Hyperlink or across lines yields
// several labels.

/** One visible text fragment in the Diagram Preview (a single SVG <text>). */
export interface PreviewLabel {
  /** The trimmed fragment text. */
  readonly text: string
  /** The href of the closest ancestor <a>, when the fragment is a Hyperlink. */
  readonly href: string | null
  /** What a click searches for: the href for Hyperlinks, otherwise the text. */
  readonly searchText: string
}

/**
 * A Preview Label paired with the LIVE SVG <text> element it was extracted
 * from in the inserted preview DOM. Pairing element and label in one object
 * (instead of zipping two separately parsed lists by index) keeps the 1:1
 * correspondence by construction, even when the markup contains empty
 * <text> fragments that carry no label.
 */
export interface LabeledTextElement {
  /** The live <text> element of the preview DOM. */
  readonly el: Element
  /** The Preview Label extracted from that element. */
  readonly label: PreviewLabel
}

/** A 0-based character-offset selection range in the editor document. */
export interface SelectionRange {
  readonly from: number
  readonly to: number
}

/** The stateful Source Navigator: clickability plus click resolution with cycling. */
export interface SourceNavigator {
  /** Extracts every non-empty <text> fragment of sanitised SVG markup as a Preview Label. */
  extractLabels: (svgMarkup: string) => PreviewLabel[]
  /**
   * Extracts every non-empty <text> fragment of a live DOM root (a Document,
   * or the preview surface holding the inserted SVG) as a Preview Label
   * PAIRED with its <text> element, in document order.
   */
  extractFromDocument: (root: ParentNode) => LabeledTextElement[]
  /** A Preview Label is clickable iff its search text occurs at least once in the document. */
  isClickable: (label: PreviewLabel, document: string) => boolean
  /**
   * Resolves a click on `label` against the current document to a selection
   * range, or null when the search text does not occur. The first click on a
   * search text selects its first occurrence; repeated clicks on the same
   * search text advance through the occurrences and wrap. Clicking a different
   * search text, or any document change, resets the cycle.
   */
  navigate: (label: PreviewLabel, document: string) => SelectionRange | null
  /** Resets the occurrence cycle (called on any document change). */
  reset: () => void
}

/** The Hyperlink scheme allowlist (ticket #87 consumes this predicate). */
const ALLOWED_HYPERLINK_SCHEMES = new Set(['http:', 'https:', 'mailto:'])

/**
 * The Hyperlink policy: only `http:`, `https:` and `mailto:` targets are ever
 * opened (in a new tab, by #87); every other scheme and every relative target
 * never opens. The scheme is matched case-insensitively after stripping
 * leading whitespace/C0 controls, which a browser would also strip before
 * resolving the scheme — so `" javascript:…"` can never slip through.
 */
export function isAllowedHyperlinkScheme(href: string | null | undefined): boolean {
  if (!href) return false
  const withoutLeadingControls = href.replace(/^[\u0000-\u0020]+/, '')
  const scheme = /^([a-zA-Z][a-zA-Z0-9+.-]*):/.exec(withoutLeadingControls)?.[1]
  if (!scheme) return false // no scheme: a relative target never opens
  return ALLOWED_HYPERLINK_SCHEMES.has(`${scheme.toLowerCase()}:`)
}

/**
 * All 0-based start offsets of raw, case-sensitive, NON-OVERLAPPING occurrences
 * of `searchText` in `document`. An empty search text matches nothing.
 */
export function findOccurrences(document: string, searchText: string): number[] {
  const occurrences: number[] = []
  if (searchText.length === 0) return occurrences
  let index = document.indexOf(searchText)
  while (index !== -1) {
    occurrences.push(index)
    index = document.indexOf(searchText, index + searchText.length)
  }
  return occurrences
}

/**
 * Parses SVG markup; returns null for anything no parser accepts (never throws).
 * Strict `image/svg+xml` is tried first, but DOMPurify-serialised markup can
 * contain HTML entities (e.g. `&nbsp;`) that are undefined in XML yet perfectly
 * valid in the HTML parsing the page itself uses for inline insertion — so
 * `text/html` is the fallback, mirroring how the preview is actually consumed.
 */
function parseSvg(svgMarkup: string): Document | null {
  for (const mimeType of ['image/svg+xml', 'text/html'] as const) {
    try {
      const doc = new DOMParser().parseFromString(svgMarkup, mimeType)
      if (!doc?.documentElement) continue
      if (doc.documentElement.localName === 'parsererror') continue
      if (doc.getElementsByTagName('parsererror').length > 0) continue
      return doc
    } catch {
      // try the next parser
    }
  }
  return null
}

/** The closest ancestor <a> element of `el`, or null (walks up manually: robust in any DOM). */
function closestAnchor(el: Element): Element | null {
  let node: Element | null = el
  while (node) {
    if (node.localName === 'a') return node
    node = node.parentElement
  }
  return null
}

/** The href of an anchor element: `href` if present, otherwise `xlink:href`; '' counts as absent. */
function anchorHref(anchor: Element): string | null {
  const href = anchor.getAttribute('href') ?? anchor.getAttributeNS('http://www.w3.org/1999/xlink', 'href') ?? anchor.getAttribute('xlink:href')
  return href && href.trim().length > 0 ? href : null
}

/**
 * The Preview Label of one SVG <text> element, or null when the element
 * carries no label. The rules — trimmed text, the closest ancestor <a>'s
 * href (`href` or `xlink:href`) as the Hyperlink search text, empty <text>
 * elements and empty search texts ignored — are identical for string-parsed
 * and live-DOM elements, so both extraction paths share this implementation.
 */
function labelOfElement(el: Element): PreviewLabel | null {
  const text = (el.textContent ?? '').trim()
  const anchor = closestAnchor(el)
  const href = anchor ? anchorHref(anchor) : null
  if (text.length === 0 && href === null) return null // empty <text> ignored
  const searchText = href ?? text
  if (searchText.length === 0) return null
  return { text, href, searchText }
}

/**
 * Extracts every non-empty SVG <text> fragment of `root` (a Document or any
 * element, e.g. the preview surface holding the inserted SVG) as a Preview
 * Label PAIRED with its live DOM element, in document order. Deriving the
 * labels from the live inserted DOM — and skipping the empty fragments on
 * the same pass — keeps the element↔label pairing 1:1 by construction.
 */
export function extractFromDocument(root: ParentNode): LabeledTextElement[] {
  const pairs: LabeledTextElement[] = []
  for (const el of Array.from(root.querySelectorAll('text'))) {
    const label = labelOfElement(el)
    if (label) pairs.push({ el, label })
  }
  return pairs
}

/**
 * Extracts every non-empty SVG <text> fragment as a Preview Label (trimmed
 * text). For a fragment inside an <a> (a Hyperlink) the search text is the
 * anchor's href (`href` or `xlink:href`); empty <text> elements are ignored.
 * Invalid markup yields an empty list — this never throws.
 */
export function extractPreviewLabels(svgMarkup: string): PreviewLabel[] {
  const doc = parseSvg(svgMarkup)
  if (!doc) return []
  return extractFromDocument(doc).map((pair) => pair.label)
}

/** Creates a Source Navigator with its own occurrence-cycling state. */
export function createSourceNavigator(): SourceNavigator {
  let cycleSearchText: string | null = null
  let cycleIndex = 0
  let lastDocument: string | null = null

  const resetCycle = () => {
    cycleSearchText = null
    cycleIndex = 0
  }

  return {
    extractLabels: extractPreviewLabels,
    extractFromDocument,

    isClickable(label, document) {
      return findOccurrences(document, label.searchText).length > 0
    },

    navigate(label, document) {
      if (document !== lastDocument) {
        // any document change resets the cycle
        lastDocument = document
        resetCycle()
      }
      const occurrences = findOccurrences(document, label.searchText)
      if (occurrences.length === 0) return null
      if (label.searchText !== cycleSearchText) {
        cycleSearchText = label.searchText
        cycleIndex = 0 // first click selects the first occurrence
      } else {
        cycleIndex = (cycleIndex + 1) % occurrences.length // advance and wrap
      }
      // occurrences is non-empty and cycleIndex was taken modulo its length above
      const from = occurrences[cycleIndex]!
      return { from, to: from + label.searchText.length }
    },

    reset() {
      resetCycle()
      lastDocument = null
    },
  }
}
