// Vitest specs for the preview click routing (ticket #87, spec #81 sections
// "Source Navigator" and "Preview ↔ editor wiring"; Source Navigation itself
// is ticket #86). The fixtures under test/fixtures are REAL PlantUML 1.2026.10
// SVG (see test/helpers.ts). The window.open call sits behind the injectable
// `windowOpen` seam, so these specs assert open/no-open without a real browser;
// the click handler is exercised through routePreviewClick on the live fixture
// DOM. The editor page's URL never changes on a Hyperlink click because every
// anchor click is intercepted with preventDefault — asserted here through a
// real cancelable MouseEvent's defaultPrevented.
import { describe, expect, it, vi } from 'vitest'
import { openHyperlink, routePreviewClick, type WindowOpen } from '../app/lib/previewClick'
import { createSourceNavigator, extractFromDocument, type LabeledTextElement, type SourceNavigator } from '../app/lib/sourceNavigator'
import { fixture, occurrenceRanges, pairsOf, rangeOf } from './helpers'

/**
 * Routes a synthetic click on the <text> element paired with the Preview Label
 * `text`, exactly like the /editor page's delegated click handler: a real
 * cancelable MouseEvent (so defaultPrevented observes the interception) whose
 * target is the label's live element.
 */
function click(
  host: HTMLElement,
  pairs: LabeledTextElement[],
  text: string,
  doc: string,
  windowOpen: WindowOpen = vi.fn(),
  navigator: SourceNavigator = createSourceNavigator(),
): { outcome: ReturnType<typeof routePreviewClick>; event: MouseEvent; windowOpen: WindowOpen; navigator: SourceNavigator } {
  const pair = pairs.find((p) => p.label.text === text)
  expect(pair, `expected a Preview Label with text ${JSON.stringify(text)}`).toBeDefined()
  const event = new MouseEvent('click', { bubbles: true, cancelable: true })
  const outcome = routePreviewClick({ target: pair!.el, preventDefault: () => event.preventDefault() }, navigator, {
    surface: host,
    labels: pairs,
    document: doc,
    windowOpen,
  })
  return { outcome, event, windowOpen, navigator }
}

describe('openHyperlink (the Hyperlink policy behind the injectable window.open seam)', () => {
  it('opens an allowlisted http:, https: or mailto: href in a new tab with noopener,noreferrer', () => {
    for (const href of ['https://plantuml.com', 'http://example.com/insecure', 'mailto:someone@example.org', 'HTTPS://EXAMPLE.COM/X']) {
      const open = vi.fn()
      expect(openHyperlink(href, open)).toBe(true)
      expect(open).toHaveBeenCalledTimes(1)
      expect(open).toHaveBeenCalledWith(href, '_blank', 'noopener,noreferrer') // new tab without opener access
    }
  })

  it('never opens any other scheme, a relative target, or an absent href', () => {
    const blocked = [
      'javascript:alert(1)',
      ' file:///etc/passwd',
      'file:///etc/passwd',
      'data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==',
      'vbscript:msgbox(1)',
      'tel:+1234567890',
      'docs/guide.html', // relative
      '//evil.example/x', // protocol-relative
      '/absolute/path',
      '  javascript:alert(1)', // leading whitespace stripped like a browser would
      '',
    ]
    for (const href of blocked) {
      const open = vi.fn()
      expect(openHyperlink(href, open)).toBe(false)
      expect(open).not.toHaveBeenCalled()
    }
    for (const href of [null, undefined]) {
      const open = vi.fn()
      expect(openHyperlink(href, open)).toBe(false)
      expect(open).not.toHaveBeenCalled()
    }
  })
})

describe('routePreviewClick (Hyperlink clicks in the Diagram Preview, ticket #87)', () => {
  it('clicking an https Hyperlink opens it in a new tab with noopener,noreferrer AND selects the href inside [[…]]', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'PlantUML docs', doc, open)
    expect(event.defaultPrevented).toBe(true) // the anchor click is intercepted: the page never navigates
    expect(outcome.defaultPrevented).toBe(true)
    expect(outcome.opened).toBe(true)
    expect(open).toHaveBeenCalledTimes(1)
    expect(open).toHaveBeenCalledWith('https://plantuml.com', '_blank', 'noopener,noreferrer')
    expect(outcome.range).toEqual(rangeOf(doc, 'https://plantuml.com')) // the href, not the display text
    expect(doc.slice(outcome.range!.from, outcome.range!.to)).toBe('https://plantuml.com')
  })

  it('clicking http: and mailto: Hyperlinks opens them in a new tab too and selects their hrefs', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    for (const [text, href] of [
      ['plain http', 'http://example.com/insecure'],
      ['mail us', 'mailto:someone@example.org'],
    ] as const) {
      const open = vi.fn()
      const { outcome, event } = click(host, pairs, text, doc, open)
      expect(event.defaultPrevented).toBe(true)
      expect(outcome.opened).toBe(true)
      expect(open).toHaveBeenCalledTimes(1)
      expect(open).toHaveBeenCalledWith(href, '_blank', 'noopener,noreferrer')
      expect(outcome.range).toEqual(rangeOf(doc, href))
    }
  })

  it('clicking a relative-target Hyperlink opens NOTHING and still selects the href', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'relative target', doc, open)
    expect(event.defaultPrevented).toBe(true) // still intercepted
    expect(outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(outcome.range).toEqual(rangeOf(doc, 'docs/guide.html'))
  })

  it('clicking a javascript: Hyperlink opens NOTHING (even with the href present in the DOM) and still selects the href', () => {
    // PlantUML itself blanks javascript: hrefs in the rendered SVG, so exercise
    // the policy on raw markup carrying the dangerous href as well.
    const host = document.createElement('div')
    host.innerHTML =
      '<svg xmlns="http://www.w3.org/2000/svg"><a href="javascript:alert(1)"><text x="1" y="2">evil</text></a></svg>'
    const pairs = extractFromDocument(host)
    const doc = ':[[javascript:alert(1) evil]];'
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'evil', doc, open)
    expect(event.defaultPrevented).toBe(true)
    expect(outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(outcome.range).toEqual(rangeOf(doc, 'javascript:alert(1)'))
  })

  it('clicking file: or data: Hyperlinks opens NOTHING and still selects the href', () => {
    for (const href of ['file:///etc/passwd', 'data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==']) {
      const host = document.createElement('div')
      host.innerHTML = `<svg xmlns="http://www.w3.org/2000/svg"><a href="${href}"><text x="1" y="2">target</text></a></svg>`
      const pairs = extractFromDocument(host)
      const doc = `:[[${href} target]];`
      const open = vi.fn()
      const { outcome, event } = click(host, pairs, 'target', doc, open)
      expect(event.defaultPrevented).toBe(true)
      expect(outcome.opened).toBe(false)
      expect(open).not.toHaveBeenCalled()
      expect(outcome.range).toEqual(rangeOf(doc, href))
    }
  })

  it("the real fixture's javascript: Hyperlink (PlantUML blanks its href) opens nothing and still navigates inside [[…]]", () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'dangerous', doc, open)
    expect(event.defaultPrevented).toBe(true)
    expect(outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    // with no href the label searches its display text, which occurs inside the [[…]]
    expect(outcome.range).toEqual(rangeOf(doc, 'dangerous'))
  })

  it('an aliased Hyperlink ([[url Alias]]) opens and navigates to the url, not to occurrences of the alias', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const open = vi.fn()
    const { outcome } = click(host, pairs, 'Aliased label', doc, open)
    expect(outcome.opened).toBe(true)
    expect(open).toHaveBeenCalledTimes(1)
    expect(open).toHaveBeenCalledWith('https://example.com/aliased', '_blank', 'noopener,noreferrer')
    expect(outcome.range).toEqual(rangeOf(doc, 'https://example.com/aliased'))
    expect(doc.slice(outcome.range!.from, outcome.range!.to)).toBe('https://example.com/aliased')
    expect(outcome.range).not.toEqual(rangeOf(doc, 'Aliased label'))
  })

  it('repeated clicks on Hyperlinks cycle through the href occurrences (and keep opening), wrapping around', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const open = vi.fn()
    const navigator = createSourceNavigator()
    const [first, second] = occurrenceRanges(doc, 'https://plantuml.com') // two [[https://plantuml.com …]] links
    expect(second).toBeDefined()
    expect(click(host, pairs, 'PlantUML docs', doc, open, navigator).outcome.range).toEqual(first)
    // the other label of the same href has the same search text: the cycle advances
    expect(click(host, pairs, 'same url again', doc, open, navigator).outcome.range).toEqual(second)
    expect(click(host, pairs, 'PlantUML docs', doc, open, navigator).outcome.range).toEqual(first) // wraps
    expect(open).toHaveBeenCalledTimes(3)
    for (const call of open.mock.calls) expect(call).toEqual(['https://plantuml.com', '_blank', 'noopener,noreferrer'])
  })

  it('clicking a plain (non-Hyperlink) Preview Label opens nothing, is not intercepted, and selects the text', () => {
    const { host, pairs } = pairsOf('sample')
    const doc = fixture('sample').source
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'Ship order', doc, open)
    expect(event.defaultPrevented).toBe(false)
    expect(outcome.defaultPrevented).toBe(false)
    expect(outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(outcome.range).toEqual(rangeOf(doc, 'Ship order'))
  })

  it('clicks outside any Preview Label (or with a non-element target) do nothing', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const navigator = createSourceNavigator()
    const open = vi.fn()
    const event = new MouseEvent('click', { bubbles: true, cancelable: true })
    const outcome = routePreviewClick(
      { target: host.querySelector('ellipse')!, preventDefault: () => event.preventDefault() },
      navigator,
      { surface: host, labels: pairs, document: doc, windowOpen: open },
    )
    expect(outcome).toEqual({ defaultPrevented: false, opened: false, range: null })
    expect(event.defaultPrevented).toBe(false)
    expect(open).not.toHaveBeenCalled()
    // a non-element target is ignored without throwing
    expect(
      routePreviewClick({ target: null, preventDefault: () => {} }, navigator, { surface: host, labels: pairs, document: doc }),
    ).toEqual({ defaultPrevented: false, opened: false, range: null })
    // a missing surface, or a <text> outside the surface, is ignored too — but
    // the anchor interception still ran (pairs[0] is a Hyperlink label)
    const pair = pairs[0]!
    expect(
      routePreviewClick({ target: pair.el, preventDefault: () => {} }, navigator, { surface: null, labels: pairs, document: doc }),
    ).toEqual({ defaultPrevented: true, opened: false, range: null })
    expect(
      routePreviewClick(
        { target: pair.el, preventDefault: () => {} },
        navigator,
        { surface: document.createElement('div'), labels: pairs, document: doc },
      ),
    ).toEqual({ defaultPrevented: true, opened: false, range: null })
  })

  it('defaults to the browser window.open when no seam is injected (the /editor page passes none)', () => {
    const { host, pairs } = pairsOf('hyperlinks')
    const doc = fixture('hyperlinks').source
    const openSpy = vi.spyOn(window, 'open').mockImplementation(() => null)
    try {
      const pair = pairs.find((p) => p.label.text === 'PlantUML docs')!
      const event = new MouseEvent('click', { bubbles: true, cancelable: true })
      const outcome = routePreviewClick({ target: pair.el, preventDefault: () => event.preventDefault() }, createSourceNavigator(), {
        surface: host,
        labels: pairs,
        document: doc,
      })
      expect(outcome.opened).toBe(true)
      expect(openSpy).toHaveBeenCalledTimes(1)
      expect(openSpy).toHaveBeenCalledWith('https://plantuml.com', '_blank', 'noopener,noreferrer')
    } finally {
      openSpy.mockRestore()
    }
  })

  it('an anchor whose href does not occur in the current document is still intercepted but opens nothing and navigates nowhere', () => {
    const host = document.createElement('div')
    host.innerHTML =
      '<svg xmlns="http://www.w3.org/2000/svg"><a href="https://not-in-doc.example/"><text x="1" y="2">ghost</text></a></svg>'
    const pairs = extractFromDocument(host)
    const doc = ':some action;'
    const open = vi.fn()
    const { outcome, event } = click(host, pairs, 'ghost', doc, open)
    expect(event.defaultPrevented).toBe(true) // interception does not depend on clickability
    expect(outcome.defaultPrevented).toBe(true)
    expect(outcome.opened).toBe(false) // unmatched labels stay inert
    expect(open).not.toHaveBeenCalled()
    expect(outcome.range).toBeNull()
  })
})
