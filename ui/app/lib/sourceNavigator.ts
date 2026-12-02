export interface PreviewLabel {
  readonly text: string
  readonly href: string | null
  readonly searchText: string
}

export interface LabeledTextElement {
  readonly el: Element
  readonly label: PreviewLabel
}

export interface SelectionRange {
  readonly from: number
  readonly to: number
}

export interface SourceNavigator {
  extractLabels: (svgMarkup: string) => PreviewLabel[]
  extractFromDocument: (root: ParentNode) => LabeledTextElement[]
  isClickable: (label: PreviewLabel, document: string) => boolean
  navigate: (label: PreviewLabel, document: string) => SelectionRange | null
  reset: () => void
}

const ALLOWED_HYPERLINK_SCHEMES = new Set(['http:', 'https:', 'mailto:'])

export function isAllowedHyperlinkScheme(href: string | null | undefined): boolean {
  if (!href) return false
  const withoutLeadingControls = href.replace(/^[\u0000-\u0020]+/, '')
  const scheme = /^([a-zA-Z][a-zA-Z0-9+.-]*):/.exec(withoutLeadingControls)?.[1]
  if (!scheme) return false
  return ALLOWED_HYPERLINK_SCHEMES.has(`${scheme.toLowerCase()}:`)
}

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

function parseSvg(svgMarkup: string): Document | null {
  for (const mimeType of ['image/svg+xml', 'text/html'] as const) {
    try {
      const doc = new DOMParser().parseFromString(svgMarkup, mimeType)
      if (!doc?.documentElement) continue
      if (doc.documentElement.localName === 'parsererror') continue
      if (doc.getElementsByTagName('parsererror').length > 0) continue
      return doc
    } catch {
    }
  }
  return null
}

function closestAnchor(el: Element): Element | null {
  let node: Element | null = el
  while (node) {
    if (node.localName === 'a') return node
    node = node.parentElement
  }
  return null
}

function anchorHref(anchor: Element): string | null {
  const href = anchor.getAttribute('href') ?? anchor.getAttributeNS('http://www.w3.org/1999/xlink', 'href') ?? anchor.getAttribute('xlink:href')
  return href && href.trim().length > 0 ? href : null
}

function labelOfElement(el: Element): PreviewLabel | null {
  const text = (el.textContent ?? '').trim()
  const anchor = closestAnchor(el)
  const href = anchor ? anchorHref(anchor) : null
  if (text.length === 0 && href === null) return null
  const searchText = href ?? text
  if (searchText.length === 0) return null
  return { text, href, searchText }
}

export function extractFromDocument(root: ParentNode): LabeledTextElement[] {
  const pairs: LabeledTextElement[] = []
  for (const el of Array.from(root.querySelectorAll('text'))) {
    const label = labelOfElement(el)
    if (label) pairs.push({ el, label })
  }
  return pairs
}

export function extractPreviewLabels(svgMarkup: string): PreviewLabel[] {
  const doc = parseSvg(svgMarkup)
  if (!doc) return []
  return extractFromDocument(doc).map((pair) => pair.label)
}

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
        lastDocument = document
        resetCycle()
      }
      const occurrences = findOccurrences(document, label.searchText)
      if (occurrences.length === 0) return null
      if (label.searchText !== cycleSearchText) {
        cycleSearchText = label.searchText
        cycleIndex = 0
      } else {
        cycleIndex = (cycleIndex + 1) % occurrences.length
      }
      const from = occurrences[cycleIndex]!
      return { from, to: from + label.searchText.length }
    },

    reset() {
      resetCycle()
      lastDocument = null
    },
  }
}
