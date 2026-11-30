// Vitest specs for the Source Navigator module (ticket #86; spec #81 section
// "Source Navigator (ui, pure TypeScript module, the test seam)"). The
// fixtures under test/fixtures are REAL SVG rendered by PlantUML 1.2026.10
// (plantuml-mit, same SourceStringReader + FileFormatOption(SVG) path as the
// cli Render Server) for the Activity Diagrams in the sibling *.puml files.
// Like the /editor page, the specs sanitise the SVG with DOMPurify's SVG
// profile before extracting Preview Labels.
import DOMPurify from 'dompurify'
import { describe, expect, it } from 'vitest'
import {
  createSourceNavigator,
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
import samplePuml from './fixtures/sample.puml?raw'
import sampleSvg from './fixtures/sample.svg?raw'

const FIXTURE_SVG: Record<string, string> = {
  sample: sampleSvg,
  hyperlinks: hyperlinksSvg,
  labels: labelsSvg,
}
const FIXTURE_SOURCE: Record<string, string> = {
  sample: samplePuml,
  hyperlinks: hyperlinksPuml,
  labels: labelsPuml,
}

function fixtureSvg(name: string): string {
  const svg = FIXTURE_SVG[name]
  expect(svg, `fixture ${name}.svg`).toBeDefined()
  return svg
}

function fixtureSource(name: string): string {
  const source = FIXTURE_SOURCE[name]
  expect(source, `fixture ${name}.puml`).toBeDefined()
  return source
}

/** Preview Labels of a fixture, extracted from the DOMPurify-sanitised SVG (as the page does). */
function labelsOf(name: string): PreviewLabel[] {
  const sanitised = DOMPurify.sanitize(fixtureSvg(name), {
    USE_PROFILES: { svg: true, svgFilters: true },
  })
  return extractPreviewLabels(sanitised)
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
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    expect(navigator.isClickable(labelWithText(labels, 'Receive order'), doc)).toBe(true)
    expect(navigator.isClickable(labelWithText(labels, 'Order valid?'), doc)).toBe(true)
    expect(navigator.isClickable(labelWithText(labels, 'yes'), doc)).toBe(true)
    // "Snowman ☃ here" is rendered from the escaped source ":Snowman <U+2603> here;"
    // and does not occur in it (creole/escaped text stays inert).
    const transformed = labelWithText(labelsOf('labels'), 'Snowman ☃ here')
    expect(navigator.isClickable(transformed, fixtureSource('labels'))).toBe(false)
  })
})

describe('navigate (Source Navigation ranges and cycling)', () => {
  it('resolves the first click on a text to its first occurrence {from, to}', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    const range = navigator.navigate(labelWithText(labels, 'Receive order'), doc)
    expect(range).toEqual(rangeOf(doc, 'Receive order'))
    expect(doc.slice(range!.from, range!.to)).toBe('Receive order')
  })

  it('cycles repeated clicks on a duplicate label through all occurrences and wraps', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(navigator.navigate(ship, doc)).toEqual({ from: first, to: first + 'Ship order'.length })
    expect(navigator.navigate(ship, doc)).toEqual({ from: second, to: second + 'Ship order'.length })
    expect(navigator.navigate(ship, doc)).toEqual({ from: first, to: first + 'Ship order'.length }) // wraps
  })

  it('resets the cycle when a different search text is clicked', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(navigator.navigate(ship, doc)!.from).toBe(first)
    expect(navigator.navigate(ship, doc)!.from).toBe(second)
    navigator.navigate(labelWithText(labels, 'Pick items'), doc) // different text
    expect(navigator.navigate(ship, doc)!.from).toBe(first) // cycle restarted
  })

  it('resets the cycle on any document change (changed document or explicit reset)', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = findOccurrences(doc, 'Ship order')
    expect(navigator.navigate(ship, doc)!.from).toBe(first)
    expect(navigator.navigate(ship, doc)!.from).toBe(second)
    // a document change resets: the next click starts at the first occurrence again
    const changedDoc = `${doc}:extra action;\n@enduml\n`
    expect(navigator.navigate(ship, changedDoc)!.from).toBe(changedDoc.indexOf('Ship order'))
    expect(navigator.navigate(ship, changedDoc)!.from).toBe(second)
    navigator.reset()
    expect(navigator.navigate(ship, changedDoc)!.from).toBe(changedDoc.indexOf('Ship order'))
  })

  it('searches the current document, so the range always lands on valid positions', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    // an edit that prepends text shifts every occurrence; the navigator must use the new document
    const edited = `# note\n${doc}`
    const range = navigator.navigate(labelWithText(labels, 'Validate payment'), edited)
    expect(range).toEqual(rangeOf(edited, 'Validate payment'))
  })

  it('resolves an unmatched (creole/escaped) label to no range', () => {
    const navigator = createSourceNavigator()
    const snowman = labelWithText(labelsOf('labels'), 'Snowman ☃ here')
    expect(navigator.navigate(snowman, fixtureSource('labels'))).toBeNull()
  })
})

describe('hyperlinks', () => {
  it('navigates a Hyperlink to its href inside the [[…]] in the source, not to its display text', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('sample')
    const doc = fixtureSource('sample')
    const link = labelWithText(labels, 'PlantUML documentation')
    expect(link.href).toBe('https://plantuml.com')
    const range = navigator.navigate(link, doc)
    expect(range).toEqual(rangeOf(doc, 'https://plantuml.com'))
    expect(doc.slice(range!.from, range!.to)).toBe('https://plantuml.com')
  })

  it('navigates an aliased Hyperlink ([[url Alias]]) to the url, not to the alias', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('hyperlinks')
    const doc = fixtureSource('hyperlinks')
    const aliased = labelWithText(labels, 'Aliased label')
    expect(aliased.searchText).toBe('https://example.com/aliased')
    expect(navigator.navigate(aliased, doc)).toEqual(rangeOf(doc, 'https://example.com/aliased'))
  })

  it('cycles hyperlink href occurrences like any other search text', () => {
    const navigator = createSourceNavigator()
    const labels = labelsOf('hyperlinks')
    const doc = fixtureSource('hyperlinks')
    const docs = labelWithText(labels, 'PlantUML docs') // [[https://plantuml.com PlantUML docs]]
    const [first, second] = findOccurrences(doc, 'https://plantuml.com')
    expect(first).toBeGreaterThanOrEqual(0)
    expect(second).toBeGreaterThan(first) // also used by the sample-like first hyperlink? no — same fixture only
    expect(navigator.navigate(docs, doc)!.from).toBe(first)
    expect(navigator.navigate(docs, doc)!.from).toBe(second)
    expect(navigator.navigate(docs, doc)!.from).toBe(first) // wraps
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
