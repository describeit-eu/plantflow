// Vitest specs for the Source Navigator module (ticket #86; spec #81 section
// "Source Navigator (ui, pure TypeScript module, the test seam)"). The
// fixtures under test/fixtures are REAL SVG rendered by PlantUML 1.2026.10
// (plantuml-mit, same SourceStringReader + FileFormatOption(SVG) path as the
// cli Render Server) for the Activity Diagrams in the sibling *.puml files.
// Like the /editor page, the specs sanitise the SVG with sanitizeSvg
// (DOMPurify's SVG profile) before extracting Preview Labels. Fixture loading,
// sanitising, live-DOM insertion and label lookup live in test/helpers.ts.
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  extractFromDocument,
  extractPreviewLabels,
  findOccurrences,
  isAllowedHyperlinkScheme,
} from '../app/lib/sourceNavigator'
import {
  fixture,
  insertedDom,
  labelWithText,
  labelsOf,
  navigatorFor,
  occurrenceRanges,
  rangeOf,
} from './helpers'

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
    const { sourceNavigator, labels, doc } = navigatorFor('loopcase')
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
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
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
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    const range = sourceNavigator.navigate(labelWithText(labels, 'Receive order'), doc)
    expect(range).toEqual(rangeOf(doc, 'Receive order'))
    expect(doc.slice(range!.from, range!.to)).toBe('Receive order')
  })

  it('cycles repeated clicks on a duplicate label through all occurrences and wraps', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = occurrenceRanges(doc, 'Ship order')
    expect(second).toBeDefined() // the duplicated action label has two occurrences
    expect(sourceNavigator.navigate(ship, doc)).toEqual(first)
    expect(sourceNavigator.navigate(ship, doc)).toEqual(second)
    expect(sourceNavigator.navigate(ship, doc)).toEqual(first) // wraps
  })

  it('resets the cycle when a different search text is clicked', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [first, second] = occurrenceRanges(doc, 'Ship order')
    expect(sourceNavigator.navigate(ship, doc)).toEqual(first)
    expect(sourceNavigator.navigate(ship, doc)).toEqual(second)
    sourceNavigator.navigate(labelWithText(labels, 'Pick items'), doc) // different text
    expect(sourceNavigator.navigate(ship, doc)).toEqual(first) // cycle restarted
  })

  it('resets the cycle on any document change (changed document or explicit reset)', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    const ship = labelWithText(labels, 'Ship order')
    const [, second] = occurrenceRanges(doc, 'Ship order')
    expect(sourceNavigator.navigate(ship, doc)).toEqual(occurrenceRanges(doc, 'Ship order')[0])
    expect(sourceNavigator.navigate(ship, doc)).toEqual(second)
    // a document change resets: the next click starts at the first occurrence again
    const changedDoc = `${doc}:extra action;\n@enduml\n`
    const changed = occurrenceRanges(changedDoc, 'Ship order') // same offsets: the edit appends at the end
    expect(sourceNavigator.navigate(ship, changedDoc)).toEqual(changed[0])
    expect(sourceNavigator.navigate(ship, changedDoc)).toEqual(changed[1])
    sourceNavigator.reset()
    expect(sourceNavigator.navigate(ship, changedDoc)).toEqual(changed[0])
  })

  it('searches the current document, so the range always lands on valid positions', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    // an edit that prepends text shifts every occurrence; the navigator must use the new document
    const edited = `# note\n${doc}`
    const range = sourceNavigator.navigate(labelWithText(labels, 'Validate payment'), edited)
    expect(range).toEqual(rangeOf(edited, 'Validate payment'))
  })

  it('resolves an unmatched (creole/escaped) label to no range', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('labels')
    const snowman = labelWithText(labels, 'Snowman ☃ here')
    expect(sourceNavigator.navigate(snowman, doc)).toBeNull()
  })
})

describe('hyperlinks', () => {
  it('navigates a Hyperlink to its href inside the [[…]] in the source, not to its display text', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('sample')
    const link = labelWithText(labels, 'PlantUML documentation')
    expect(link.href).toBe('https://plantuml.com')
    const range = sourceNavigator.navigate(link, doc)
    expect(range).toEqual(rangeOf(doc, 'https://plantuml.com'))
    expect(doc.slice(range!.from, range!.to)).toBe('https://plantuml.com')
  })

  it('navigates an aliased Hyperlink ([[url Alias]]) to the url, not to the alias', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('hyperlinks')
    const aliased = labelWithText(labels, 'Aliased label')
    expect(aliased.searchText).toBe('https://example.com/aliased')
    expect(sourceNavigator.navigate(aliased, doc)).toEqual(rangeOf(doc, 'https://example.com/aliased'))
  })

  it('cycles hyperlink href occurrences like any other search text', () => {
    const { sourceNavigator, labels, doc } = navigatorFor('hyperlinks')
    const docs = labelWithText(labels, 'PlantUML docs') // [[https://plantuml.com PlantUML docs]]
    const [first, second] = occurrenceRanges(doc, 'https://plantuml.com')
    expect(first.from).toBeGreaterThanOrEqual(0)
    expect(second.from).toBeGreaterThan(first.from) // two [[https://plantuml.com …]] links in the fixture
    expect(sourceNavigator.navigate(docs, doc)).toEqual(first)
    expect(sourceNavigator.navigate(docs, doc)).toEqual(second)
    expect(sourceNavigator.navigate(docs, doc)).toEqual(first) // wraps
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
