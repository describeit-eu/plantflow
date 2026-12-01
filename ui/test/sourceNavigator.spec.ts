// Vitest specs for the Source Navigator module (ticket #86; spec #81 section
// "Source Navigator (ui, pure TypeScript module, the test seam)"). The
// fixtures under test/fixtures are REAL SVG rendered by PlantUML 1.2026.10
// (plantuml-mit, same SourceStringReader + FileFormatOption(SVG) path as the
// cli Render Server) for the Activity Diagrams in the sibling *.puml files.
// Like the /editor page, the specs sanitise the SVG with DOMPurify's SVG
// profile before extracting Preview Labels.
import DOMPurify from 'dompurify'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  createSourceNavigator,
  extractFromDocument,
  extractPreviewLabels,
  findOccurrences,
  isAllowedHyperlinkScheme,
  type PreviewLabel,
} from '../app/lib/sourceNavigator'
// Fixtures imported as raw text via Vite's ?raw (typed through vite/client,
// see test/vite-env.d.ts).
import hyperlinksPuml from './fixtures/hyperlinks.puml?raw'
import hyperlinksSvg from './fixtures/hyperlinks.svg?raw'
import labelsPuml from './fixtures/labels.puml?raw'
import labelsSvg from './fixtures/labels.svg?raw'
import loopcasePuml from './fixtures/loopcase.puml?raw'
import loopcaseSvg from './fixtures/loopcase.svg?raw'
import samplePuml from './fixtures/sample.puml?raw'
import sampleSvg from './fixtures/sample.svg?raw'

/** One fixture: the PlantUML source and the real PlantUML 1.2026.10 SVG rendered from it. */
interface Fixture {
  readonly source: string
  readonly svg: string
}

// One record for all fixtures, so every accessor shares the same lookup.
const FIXTURES: Record<string, Fixture> = {
  sample: { source: samplePuml, svg: sampleSvg },
  hyperlinks: { source: hyperlinksPuml, svg: hyperlinksSvg },
  labels: { source: labelsPuml, svg: labelsSvg },
  loopcase: { source: loopcasePuml, svg: loopcaseSvg },
}

/** The fixture record (source + rendered SVG) of `name`, failing loudly when missing. */
function fixture(name: string): Fixture {
  const found = FIXTURES[name]
  expect(found, `fixture ${name} (.puml + .svg)`).toBeDefined()
  return found as Fixture
}

/** Preview Labels of a fixture, extracted from the DOMPurify-sanitised SVG (as the page does). */
function labelsOf(name: string): PreviewLabel[] {
  return extractPreviewLabels(sanitisedSvg(name))
}

/** The DOMPurify-sanitised SVG of a fixture (exactly what the page inserts via v-html). */
function sanitisedSvg(name: string): string {
  return DOMPurify.sanitize(fixture(name).svg, {
    USE_PROFILES: { svg: true, svgFilters: true },
  })
}

/** The first extracted Preview Label with the given (trimmed) text. */
function labelWithText(labels: PreviewLabel[], text: string): PreviewLabel {
  const found = labels.filter((l) => l.text === text)
  expect(found.length, `expected a Preview Label with text ${JSON.stringify(text)}`).toBeGreaterThan(0)
  return found[0]
}

const rangeOf = (doc: string, searchText: string) => ({
  from: doc.indexOf(searchText),
  to: doc.indexOf(searchText) + searchText.length,
})

describe('extractPreviewLabels', () => {
  it('extracts every non-empty <text> fragment of the sample diagram as a Preview Label', () => {
    expect(labelsOf('sample').map((l) => l.text)).toEqual([
      'Receive order',
      'Order valid?',
      'yes',
      'no',
      'Validate payment',
      'Reject order',
      'Pick items',
      'Pack items',
      'Ship order',
      'Ship order',
      'See the',
      'PlantUML documentation',
    ])
  })

  it('never merges fragments: a label split around a Hyperlink gives several Preview Labels', () => {
    const labels = labelsOf('sample')
    const before = labelWithText(labels, 'See the')
    const link = labelWithText(labels, 'PlantUML documentation')
    expect(before.href).toBeNull()
    expect(before.searchText).toBe('See the')
    expect(link.href).toBe('https://plantuml.com')
    expect(link.searchText).toBe('https://plantuml.com') // hyperlinks search the href, not the display text
  })

  it('never merges fragments: a multi-line action gives one Preview Label per line', () => {
    const texts = labelsOf('labels').map((l) => l.text)
    expect(texts).toContain('First line')
    expect(texts).toContain('Second line')
    expect(texts.filter((t) => t === 'First line')).toHaveLength(1)
    expect(texts).not.toContain('First line Second line')
  })

  it('ignores empty <text> fragments (PlantUML emits a whitespace-only fragment for a trailing \\n)', () => {
    const labels = labelsOf('labels')
    expect(labels.every((l) => l.text.length > 0)).toBe(true)
    expect(labels.map((l) => l.text)).toEqual([
      'First line',
      'Second line',
      'Say \\"hi\\" to the user',
      'Creole',
      'bold',
      'word',
      'Snowman ☃ here',
      'Trailing newline',
      'plain label',
    ])
  })

  it('reads the href from the closest ancestor <a> (href or xlink:href)', () => {
    const markup =
      '<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">' +
      '<a href="https://outer.example/"><text x="1" y="2">outer</text>' +
      '<a xlink:href="https://inner.example/xlink"><text x="1" y="3">inner</text></a></a>' +
      '<a xlink:href="https://only-xlink.example/"><text x="1" y="4">xlink only</text></a>' +
      '</svg>'
    const labels = extractPreviewLabels(markup)
    expect(labels.map((l) => [l.text, l.href, l.searchText])).toEqual([
      ['outer', 'https://outer.example/', 'https://outer.example/'],
      ['inner', 'https://inner.example/xlink', 'https://inner.example/xlink'], // closest ancestor wins
      ['xlink only', 'https://only-xlink.example/', 'https://only-xlink.example/'],
    ])
  })

  it('handles invalid SVG without throwing', () => {
    expect(extractPreviewLabels('')).toEqual([])
    expect(extractPreviewLabels('this is not svg at all <<<')).toEqual([])
    expect(extractPreviewLabels('<<<>>>')).toEqual([])
    expect(extractPreviewLabels('<html><body><p>no svg here</p></body></html>')).toEqual([])
    expect(extractPreviewLabels('<svg xmlns="http://www.w3.org/2000/svg"><rect/></svg>')).toEqual([])
    // even unterminated markup must not throw
    expect(Array.isArray(extractPreviewLabels('<svg><text>unclosed'))).toBe(true)
  })
})

describe('extractFromDocument (live preview DOM pairing)', () => {
  /** The sanitised fixture SVG inserted into a live DOM element, exactly like the preview surface's v-html. */
  function insertedDom(name: string): HTMLElement {
    const host = document.createElement('div')
    host.innerHTML = sanitisedSvg(name)
    return host
  }

  it('pairs each Preview Label with its own live <text> element: labels.svg has 10 <text> elements but only 9 labels (the whitespace-only fragment is skipped) and the pairing is NOT shifted', () => {
    const host = insertedDom('labels')
    const allText = Array.from(host.querySelectorAll('text'))
    expect(allText).toHaveLength(10) // real PlantUML output contains a whitespace-only <text> (trailing \n)
    const pairs = extractFromDocument(host)
    expect(pairs).toHaveLength(9)
    // 1:1 by construction: the paired elements are exactly the non-empty <text> elements, in document order
    const nonEmpty = allText.filter((el) => (el.textContent ?? '').trim().length > 0)
    expect(nonEmpty).toHaveLength(9)
    expect(pairs.map((p) => p.el)).toEqual(nonEmpty)
    for (const { el, label } of pairs) {
      expect(el.textContent?.trim()).toBe(label.text)
      expect(label.searchText.length).toBeGreaterThan(0)
    }
    // the label AFTER the empty fragment is paired with the LAST element, not shifted onto the empty one
    expect(allText[8].textContent?.trim()).toBe('') // the skipped whitespace-only fragment
    expect(pairs[8].label.text).toBe('plain label')
    expect(pairs[8].el).toBe(allText[9])
  })

  it('keeps the pairing when an empty <text> sits between two labelled ones', () => {
    const host = document.createElement('div')
    host.innerHTML =
      '<svg xmlns="http://www.w3.org/2000/svg">' +
      '<text x="1" y="1">alpha</text><text x="1" y="2">  </text><text x="1" y="3">beta</text></svg>'
    const pairs = extractFromDocument(host)
    expect(pairs.map((p) => [p.el.textContent, p.label.text])).toEqual([
      ['alpha', 'alpha'],
      ['beta', 'beta'],
    ])
  })

  it('pairs a Hyperlink fragment with its own element and still searches the ancestor <a> href', () => {
    const pairs = extractFromDocument(insertedDom('sample'))
    const link = pairs.find((p) => p.label.text === 'PlantUML documentation')
    expect(link).toBeDefined()
    expect(link!.el.closest('a')).not.toBeNull()
    expect(link!.label.href).toBe('https://plantuml.com')
    expect(link!.label.searchText).toBe('https://plantuml.com')
    // the fragment right before the hyperlink keeps its own element and text
    const before = pairs.find((p) => p.label.text === 'See the')
    expect(before).toBeDefined()
    expect(before!.el).not.toBe(link!.el)
    expect(before!.label.searchText).toBe('See the')
  })
})

describe('loop conditions and case labels (loopcase fixture)', () => {
  it('extracts a while-loop condition and switch/case labels as ordinary Preview Labels', () => {
    const texts = labelsOf('loopcase').map((l) => l.text)
    expect(texts).toContain('More items?') // while (More items?) …
    expect(texts).toContain('Which mode?') // switch (Which mode?)
    expect(texts).toContain('Fast mode') // case (Fast mode)
    expect(texts).toContain('Safe mode') // case (Safe mode)
  })

  it('navigates a loop condition and a case label like any action label', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('loopcase')
    const doc = fixture('loopcase').source
    for (const text of ['More items?', 'Which mode?', 'Fast mode', 'Safe mode']) {
      const label = labelWithText(labels, text)
      expect(sourceNavigator.isClickable(label, doc)).toBe(true)
      const range = sourceNavigator.navigate(label, doc)
      expect(range).toEqual(rangeOf(doc, text))
      expect(doc.slice(range!.from, range!.to)).toBe(text)
    }
  })
})

describe('findOccurrences', () => {
  it('finds raw, case-sensitive, non-overlapping occurrences', () => {
    expect(findOccurrences('aaaa', 'aa')).toEqual([0, 2]) // non-overlapping
    expect(findOccurrences('Ship ship SHIP', 'Ship')).toEqual([0]) // case-sensitive
    expect(findOccurrences('nothing here', 'Ship')).toEqual([])
    expect(findOccurrences('anything', '')).toEqual([]) // empty search text never matches
  })
})

describe('clickability', () => {
  it('a Preview Label is clickable iff its search text occurs in the current document', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    expect(sourceNavigator.isClickable(labelWithText(labels, 'Receive order'), doc)).toBe(true)
    expect(sourceNavigator.isClickable(labelWithText(labels, 'Order valid?'), doc)).toBe(true)
    expect(sourceNavigator.isClickable(labelWithText(labels, 'yes'), doc)).toBe(true)
    // "Snowman ☃ here" is rendered from the escaped source ":Snowman <U+2603> here;"
    // and does not occur in it (creole/escaped text stays inert).
    const transformed = labelWithText(labelsOf('labels'), 'Snowman ☃ here')
    expect(sourceNavigator.isClickable(transformed, fixture('labels').source)).toBe(false)
  })
})

describe('navigate (Source Navigation ranges and cycling)', () => {
  it('resolves the first click on a text to its first occurrence {from, to}', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    const range = sourceNavigator.navigate(labelWithText(labels, 'Receive order'), doc)
    expect(range).toEqual(rangeOf(doc, 'Receive order'))
    expect(doc.slice(range!.from, range!.to)).toBe('Receive order')
  })

  it('cycles repeated clicks on a duplicate label through all occurrences and wraps', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(sourceNavigator.navigate(ship, doc)).toEqual({ from: first, to: first + 'Ship order'.length })
    expect(sourceNavigator.navigate(ship, doc)).toEqual({ from: second, to: second + 'Ship order'.length })
    expect(sourceNavigator.navigate(ship, doc)).toEqual({ from: first, to: first + 'Ship order'.length }) // wraps
  })

  it('resets the cycle when a different search text is clicked', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(sourceNavigator.navigate(ship, doc)!.from).toBe(first)
    expect(sourceNavigator.navigate(ship, doc)!.from).toBe(second)
    sourceNavigator.navigate(labelWithText(labels, 'Pick items'), doc) // different text
    expect(sourceNavigator.navigate(ship, doc)!.from).toBe(first) // cycle restarted
  })

  it('resets the cycle on any document change (changed document or explicit reset)', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(sourceNavigator.navigate(ship, doc)!.from).toBe(first)
    expect(sourceNavigator.navigate(ship, doc)!.from).toBe(second)
    // a document change resets: the next click starts at the first occurrence again
    const changedDoc = `${doc}:extra action;\n@enduml\n`
    expect(sourceNavigator.navigate(ship, changedDoc)!.from).toBe(changedDoc.indexOf('Ship order'))
    expect(sourceNavigator.navigate(ship, changedDoc)!.from).toBe(second)
    sourceNavigator.reset()
    expect(sourceNavigator.navigate(ship, changedDoc)!.from).toBe(changedDoc.indexOf('Ship order'))
  })

  it('searches the current document, so the range always lands on valid positions', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    // an edit that prepends text shifts every occurrence; the navigator must use the new document
    const edited = `# note\n${doc}`
    const range = sourceNavigator.navigate(labelWithText(labels, 'Validate payment'), edited)
    expect(range).toEqual(rangeOf(edited, 'Validate payment'))
  })

  it('resolves an unmatched (creole/escaped) label to no range', () => {
    const sourceNavigator = createSourceNavigator()
    const snowman = labelWithText(labelsOf('labels'), 'Snowman ☃ here')
    expect(sourceNavigator.navigate(snowman, fixture('labels').source)).toBeNull()
  })
})

describe('hyperlinks', () => {
  it('navigates a Hyperlink to its href inside the [[…]] in the source, not to its display text', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixture('sample').source
    const link = labelWithText(labels, 'PlantUML documentation')
    expect(link.href).toBe('https://plantuml.com')
    const range = sourceNavigator.navigate(link, doc)
    expect(range).toEqual(rangeOf(doc, 'https://plantuml.com'))
    expect(doc.slice(range!.from, range!.to)).toBe('https://plantuml.com')
  })

  it('navigates an aliased Hyperlink ([[url Alias]]) to the url, not to the alias', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const aliased = labelWithText(labels, 'Aliased label')
    expect(aliased.searchText).toBe('https://example.com/aliased')
    expect(sourceNavigator.navigate(aliased, doc)).toEqual(rangeOf(doc, 'https://example.com/aliased'))
  })

  it('cycles hyperlink href occurrences like any other search text', () => {
    const sourceNavigator = createSourceNavigator()
    const labels = labelsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const docs = labelWithText(labels, 'PlantUML docs') // [[https://plantuml.com PlantUML docs]]
    const [first, second] = findOccurrences(doc, 'https://plantuml.com')
    expect(first).toBeGreaterThanOrEqual(0)
    expect(second).toBeGreaterThan(first) // also used by the sample-like first hyperlink? no — same fixture only
    expect(sourceNavigator.navigate(docs, doc)!.from).toBe(first)
    expect(sourceNavigator.navigate(docs, doc)!.from).toBe(second)
    expect(sourceNavigator.navigate(docs, doc)!.from).toBe(first) // wraps
  })

  it('extracts hyperlinks of every scheme from the real fixture (PlantUML blanks javascript: hrefs)', () => {
    const labels = labelsOf('hyperlinks')
    expect(labelWithText(labels, 'mail us').searchText).toBe('mailto:someone@example.org')
    expect(labelWithText(labels, 'plain http').searchText).toBe('http://example.com/insecure')
    expect(labelWithText(labels, 'relative target').searchText).toBe('docs/guide.html')
    // PlantUML itself renders [[javascript:…]] with an empty href; the label then
    // falls back to its display text and the scheme predicate still blocks it.
    const dangerous = labelWithText(labels, 'dangerous')
    expect(isAllowedHyperlinkScheme(dangerous.href)).toBe(false)
  })
})

describe('isAllowedHyperlinkScheme (the Hyperlink policy consumed by ticket #87)', () => {
  it('allows exactly http:, https: and mailto:', () => {
    expect(isAllowedHyperlinkScheme('https://plantuml.com')).toBe(true)
    expect(isAllowedHyperlinkScheme('http://example.com/insecure')).toBe(true)
    expect(isAllowedHyperlinkScheme('mailto:someone@example.org')).toBe(true)
    expect(isAllowedHyperlinkScheme('HTTPS://EXAMPLE.COM/X')).toBe(true) // scheme is case-insensitive
    expect(isAllowedHyperlinkScheme('MailTo:a@b.c')).toBe(true)
  })

  it('never allows any other scheme, relative or empty targets', () => {
    expect(isAllowedHyperlinkScheme('javascript:alert(1)')).toBe(false)
    expect(isAllowedHyperlinkScheme(' file:///etc/passwd')).toBe(false)
    expect(isAllowedHyperlinkScheme('file:///etc/passwd')).toBe(false)
    expect(isAllowedHyperlinkScheme('data:text/html;base64,PHNjcmlwdD4=')).toBe(false)
    expect(isAllowedHyperlinkScheme('vbscript:msgbox(1)')).toBe(false)
    expect(isAllowedHyperlinkScheme('tel:+1234567890')).toBe(false)
    expect(isAllowedHyperlinkScheme('docs/guide.html')).toBe(false) // relative
    expect(isAllowedHyperlinkScheme('//evil.example/x')).toBe(false) // protocol-relative
    expect(isAllowedHyperlinkScheme('/absolute/path')).toBe(false)
    expect(isAllowedHyperlinkScheme('')).toBe(false)
    expect(isAllowedHyperlinkScheme(null)).toBe(false)
    expect(isAllowedHyperlinkScheme(undefined)).toBe(false)
    // leading whitespace/control chars are stripped like a browser would before scheme resolution
    expect(isAllowedHyperlinkScheme('  javascript:alert(1)')).toBe(false)
    expect(isAllowedHyperlinkScheme('\thttps://ok.example/')).toBe(true)
  })
})

describe('parser robustness (no DOMParser outcome may throw)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('returns [] when every available parser throws', () => {
    class ThrowingDOMParser {
      parseFromString(): Document {
        throw new Error('no parser available')
      }
    }
    vi.stubGlobal('DOMParser', ThrowingDOMParser)
    expect(extractPreviewLabels('<svg xmlns="http://www.w3.org/2000/svg"><text>hi</text></svg>')).toEqual([])
  })

  it('skips a parsed document that has no document element', () => {
    class NoRootDOMParser {
      parseFromString(): Document {
        return { documentElement: null } as unknown as Document
      }
    }
    vi.stubGlobal('DOMParser', NoRootDOMParser)
    expect(extractPreviewLabels('<svg xmlns="http://www.w3.org/2000/svg"><text>hi</text></svg>')).toEqual([])
  })

  it('skips a parsed document that still contains a parsererror', () => {
    class ParserErrorDOMParser {
      parseFromString(): Document {
        return {
          documentElement: { localName: 'html' },
          getElementsByTagName: (tag: string) => (tag === 'parsererror' ? [{}] : []),
        } as unknown as Document
      }
    }
    vi.stubGlobal('DOMParser', ParserErrorDOMParser)
    expect(extractPreviewLabels('<svg xmlns="http://www.w3.org/2000/svg"><text>hi</text></svg>')).toEqual([])
  })

  it('ignores a <text> element whose textContent is null', () => {
    const fakeRoot = {
      querySelectorAll: () => [{ textContent: null }],
    } as unknown as ParentNode
    expect(extractFromDocument(fakeRoot)).toEqual([])
  })
})
