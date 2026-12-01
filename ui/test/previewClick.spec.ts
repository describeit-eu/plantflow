// Vitest specs for the preview click routing (ticket #87, spec #81 sections
// "Source Navigator" and "Preview ↔ editor wiring"; Source Navigation itself
// is ticket #86). The fixtures under test/fixtures are REAL PlantUML 1.2026.10
// SVG (see test/helpers.ts). The window.open call sits behind the injectable
// `windowOpen` seam, so these specs assert open/no-open without a real browser;
// the click handler is exercised through routePreviewClick on the live fixture
// DOM. The editor page's URL never changes on a Hyperlink click because every
// anchor click is intercepted with preventDefault — asserted here through a
// real cancelable MouseEvent's defaultPrevented. The shared click harness
// (preview + document, synthetic click, window.open spy, interception/open
// assertions, label click) lives in test/helpers.ts.
import { describe, expect, it, vi } from 'vitest'
import { openHyperlinkIfAllowlisted, routePreviewClick } from '../app/lib/previewClick'
import { createSourceNavigator } from '../app/lib/sourceNavigator'
import {
  clickOn,
  clickPreviewLabel,
  expectIntercepted,
  expectNotIntercepted,
  expectOpenedInNewTab,
  mockWindowOpen,
  occurrenceRanges,
  previewOf,
  rangeOf,
  rawPreview,
} from './helpers'

describe('openHyperlinkIfAllowlisted (the allowlist-gated Hyperlink policy behind the injectable window.open seam)', () => {
  it('opens an allowlisted http:, https: or mailto: href in a new tab with noopener,noreferrer', () => {
    for (const href of ['https://plantuml.com', 'http://example.com/insecure', 'mailto:someone@example.org', 'HTTPS://EXAMPLE.COM/X']) {
      const open = mockWindowOpen()
      expect(openHyperlinkIfAllowlisted(href, open)).toBe(true)
      expectOpenedInNewTab(open, href) // new tab without opener access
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
      const open = mockWindowOpen()
      expect(openHyperlinkIfAllowlisted(href, open)).toBe(false)
      expect(open).not.toHaveBeenCalled()
    }
    for (const href of [null, undefined]) {
      const open = mockWindowOpen()
      expect(openHyperlinkIfAllowlisted(href, open)).toBe(false)
      expect(open).not.toHaveBeenCalled()
    }
  })
})

describe('routePreviewClick (Hyperlink clicks in the Diagram Preview, ticket #87)', () => {
  it('clicking an https Hyperlink opens it in a new tab with noopener,noreferrer AND selects the href inside [[…]]', () => {
    const preview = previewOf('hyperlinks')
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'PlantUML docs', open)
    expectIntercepted(result) // the anchor click is intercepted: the page never navigates
    expect(result.outcome.opened).toBe(true)
    expectOpenedInNewTab(open, 'https://plantuml.com')
    expect(result.outcome.range).toEqual(rangeOf(preview.doc, 'https://plantuml.com')) // the href, not the display text
    expect(preview.doc.slice(result.outcome.range!.from, result.outcome.range!.to)).toBe('https://plantuml.com')
  })

  it('clicking http: and mailto: Hyperlinks opens them in a new tab too and selects their hrefs', () => {
    const preview = previewOf('hyperlinks')
    for (const [text, href] of [
      ['plain http', 'http://example.com/insecure'],
      ['mail us', 'mailto:someone@example.org'],
    ] as const) {
      const open = mockWindowOpen()
      const result = clickPreviewLabel(preview, text, open)
      expectIntercepted(result)
      expect(result.outcome.opened).toBe(true)
      expectOpenedInNewTab(open, href)
      expect(result.outcome.range).toEqual(rangeOf(preview.doc, href))
    }
  })

  it('clicking a relative-target Hyperlink opens NOTHING and still selects the href', () => {
    const preview = previewOf('hyperlinks')
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'relative target', open)
    expectIntercepted(result) // still intercepted
    expect(result.outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(result.outcome.range).toEqual(rangeOf(preview.doc, 'docs/guide.html'))
  })

  it('clicking a javascript: Hyperlink opens NOTHING (even with the href present in the DOM) and still selects the href', () => {
    // PlantUML itself blanks javascript: hrefs in the rendered SVG, so exercise
    // the policy on raw markup carrying the dangerous href as well.
    const preview = rawPreview(
      '<svg xmlns="http://www.w3.org/2000/svg"><a href="javascript:alert(1)"><text x="1" y="2">evil</text></a></svg>',
      ':[[javascript:alert(1) evil]];',
    )
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'evil', open)
    expectIntercepted(result)
    expect(result.outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(result.outcome.range).toEqual(rangeOf(preview.doc, 'javascript:alert(1)'))
  })

  it('clicking file: or data: Hyperlinks opens NOTHING and still selects the href', () => {
    for (const href of ['file:///etc/passwd', 'data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==']) {
      const preview = rawPreview(
        `<svg xmlns="http://www.w3.org/2000/svg"><a href="${href}"><text x="1" y="2">target</text></a></svg>`,
        `:[[${href} target]];`,
      )
      const open = mockWindowOpen()
      const result = clickPreviewLabel(preview, 'target', open)
      expectIntercepted(result)
      expect(result.outcome.opened).toBe(false)
      expect(open).not.toHaveBeenCalled()
      expect(result.outcome.range).toEqual(rangeOf(preview.doc, href))
    }
  })

  it("the real fixture's javascript: Hyperlink (PlantUML blanks its href) opens nothing and still navigates inside [[…]]", () => {
    const preview = previewOf('hyperlinks')
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'dangerous', open)
    expectIntercepted(result)
    expect(result.outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    // with no href the label searches its display text, which occurs inside the [[…]]
    expect(result.outcome.range).toEqual(rangeOf(preview.doc, 'dangerous'))
  })

  it('an aliased Hyperlink ([[url Alias]]) opens and navigates to the url, not to occurrences of the alias', () => {
    const preview = previewOf('hyperlinks')
    const open = mockWindowOpen()
    const { outcome } = clickPreviewLabel(preview, 'Aliased label', open)
    expect(outcome.opened).toBe(true)
    expectOpenedInNewTab(open, 'https://example.com/aliased')
    expect(outcome.range).toEqual(rangeOf(preview.doc, 'https://example.com/aliased'))
    expect(preview.doc.slice(outcome.range!.from, outcome.range!.to)).toBe('https://example.com/aliased')
    expect(outcome.range).not.toEqual(rangeOf(preview.doc, 'Aliased label'))
  })

  it('repeated clicks on Hyperlinks cycle through the href occurrences (and keep opening), wrapping around', () => {
    const preview = previewOf('hyperlinks')
    const open = mockWindowOpen()
    const navigator = createSourceNavigator()
    const [first, second] = occurrenceRanges(preview.doc, 'https://plantuml.com') // two [[https://plantuml.com …]] Hyperlinks
    expect(second).toBeDefined()
    expect(clickPreviewLabel(preview, 'PlantUML docs', open, navigator).outcome.range).toEqual(first)
    // the other label of the same href has the same search text: the cycle advances
    expect(clickPreviewLabel(preview, 'same url again', open, navigator).outcome.range).toEqual(second)
    expect(clickPreviewLabel(preview, 'PlantUML docs', open, navigator).outcome.range).toEqual(first) // wraps
    expectOpenedInNewTab(open, 'https://plantuml.com', 3)
  })

  it('clicking a plain (non-Hyperlink) Preview Label opens nothing, is not intercepted, and selects the text', () => {
    const preview = previewOf('sample')
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'Ship order', open)
    expectNotIntercepted(result)
    expect(result.outcome.opened).toBe(false)
    expect(open).not.toHaveBeenCalled()
    expect(result.outcome.range).toEqual(rangeOf(preview.doc, 'Ship order'))
  })

  it('clicks outside any Preview Label (or with a non-element target) do nothing', () => {
    const preview = previewOf('hyperlinks')
    const navigator = createSourceNavigator()
    const open = mockWindowOpen()
    const base = { labels: preview.pairs, document: preview.doc }
    const outside = clickOn(preview.host.querySelector('ellipse')!)
    expect(routePreviewClick(outside.click, navigator, { surface: preview.host, ...base, windowOpen: open })).toEqual({
      defaultPrevented: false,
      opened: false,
      range: null,
    })
    expect(outside.event.defaultPrevented).toBe(false)
    expect(open).not.toHaveBeenCalled()
    // a non-element target is ignored without throwing
    expect(routePreviewClick(clickOn(null).click, navigator, { surface: preview.host, ...base })).toEqual({
      defaultPrevented: false,
      opened: false,
      range: null,
    })
    // a missing surface, or a <text> outside the surface, is ignored too — but
    // the anchor interception still ran (pairs[0] is a Hyperlink label)
    const pair = preview.pairs[0]!
    expect(routePreviewClick(clickOn(pair.el).click, navigator, { surface: null, ...base })).toEqual({
      defaultPrevented: true,
      opened: false,
      range: null,
    })
    expect(routePreviewClick(clickOn(pair.el).click, navigator, { surface: document.createElement('div'), ...base })).toEqual({
      defaultPrevented: true,
      opened: false,
      range: null,
    })
  })

  it('defaults to the browser window.open when no seam is injected (the /editor page passes none)', () => {
    const preview = previewOf('hyperlinks')
    const openSpy = vi.spyOn(window, 'open').mockImplementation(() => null)
    try {
      const pair = preview.pairs.find((p) => p.label.text === 'PlantUML docs')!
      const { click } = clickOn(pair.el)
      const outcome = routePreviewClick(click, createSourceNavigator(), {
        surface: preview.host,
        labels: preview.pairs,
        document: preview.doc,
      })
      expect(outcome.opened).toBe(true)
      expectOpenedInNewTab(openSpy, 'https://plantuml.com')
    } finally {
      openSpy.mockRestore()
    }
  })

  it('an anchor whose href does not occur in the current document is still intercepted but opens nothing and navigates nowhere', () => {
    const preview = rawPreview(
      '<svg xmlns="http://www.w3.org/2000/svg"><a href="https://not-in-doc.example/"><text x="1" y="2">ghost</text></a></svg>',
      ':some action;',
    )
    const open = mockWindowOpen()
    const result = clickPreviewLabel(preview, 'ghost', open)
    expectIntercepted(result) // interception does not depend on clickability
    expect(result.outcome.opened).toBe(false) // unmatched labels stay inert
    expect(open).not.toHaveBeenCalled()
    expect(result.outcome.range).toBeNull()
  })
})
