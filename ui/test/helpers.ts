// Shared helpers for the Vitest specs of the pure app/lib modules (tickets
// #86 and #87). Not a spec itself: vitest.config.ts only includes
// test/**/*.spec.ts, so this module is imported by the specs, never run
// directly.
//
// The fixtures under test/fixtures are REAL SVG rendered by PlantUML 1.2026.10
// (plantuml-mit, same SourceStringReader + FileFormatOption(SVG) path as the
// cli Render Server) for the Activity Diagrams in the sibling *.puml files.
import { expect, vi, type Mock, type MockInstance } from 'vitest'
import { routePreviewClick, type PreviewClickOutcome, type WindowOpen } from '../app/lib/previewClick'
import { sanitizeSvg } from '../app/lib/sanitizeSvg'
import {
  createSourceNavigator,
  extractFromDocument,
  extractPreviewLabels,
  findOccurrences,
  type LabeledTextElement,
  type PreviewLabel,
  type SelectionRange,
  type SourceNavigator,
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
export interface Fixture {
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
export function fixture(name: string): Fixture {
  const found = FIXTURES[name]
  expect(found, `fixture ${name} (.puml + .svg)`).toBeDefined()
  return found as Fixture
}

/** The fixture SVG sanitised exactly like the /editor page sanitises the Render Server's SVG (DOMPurify's SVG profile via sanitizeSvg). */
export function sanitisedSvg(name: string): string {
  return sanitizeSvg(fixture(name).svg)
}

/** Preview Labels of a fixture, extracted from the sanitised SVG (as the page does). */
export function labelsOf(name: string): PreviewLabel[] {
  return extractPreviewLabels(sanitisedSvg(name))
}

/** The sanitised fixture SVG inserted into a live DOM element, exactly like the preview surface's v-html. */
export function insertedDom(name: string): HTMLElement {
  const host = document.createElement('div')
  host.innerHTML = sanitisedSvg(name)
  return host
}

/**
 * The sanitised fixture SVG inserted into a live DOM host, together with its
 * Preview Labels each PAIRED with their live <text> element — exactly what the
 * /editor page derives from the preview surface after each render.
 */
export function pairsOf(name: string): { host: HTMLElement; pairs: LabeledTextElement[] } {
  const host = insertedDom(name)
  return { host, pairs: extractFromDocument(host) }
}

/**
 * Raw markup inserted into a live DOM host, together with its Preview Labels
 * each PAIRED with their live <text> element — same shape as pairsOf, but for
 * markup the real fixtures cannot carry (e.g. a javascript: href that
 * PlantUML blanks in its rendered SVG).
 */
export function rawPairs(markup: string): { host: HTMLElement; pairs: LabeledTextElement[] } {
  const host = document.createElement('div')
  host.innerHTML = markup
  return { host, pairs: extractFromDocument(host) }
}

/** The first extracted Preview Label with the given (trimmed) text. */
export function labelWithText(labels: PreviewLabel[], text: string): PreviewLabel {
  const found = labels.filter((l) => l.text === text)
  expect(found.length, `expected a Preview Label with text ${JSON.stringify(text)}`).toBeGreaterThan(0)
  return found[0]
}

/** The {from, to} range of the first occurrence of `searchText` in `doc`. */
export const rangeOf = (doc: string, searchText: string): SelectionRange => ({
  from: doc.indexOf(searchText),
  to: doc.indexOf(searchText) + searchText.length,
})

/** The {from, to} ranges of all raw, case-sensitive, non-overlapping occurrences of `searchText` in `doc`, in order. */
export function occurrenceRanges(doc: string, searchText: string): SelectionRange[] {
  return findOccurrences(doc, searchText).map((from): SelectionRange => ({ from, to: from + searchText.length }))
}

/** A fresh Source Navigator plus the Preview Labels and document of a fixture — the common setup of the navigation specs. */
export function navigatorFor(name: string): {
  sourceNavigator: SourceNavigator
  labels: PreviewLabel[]
  doc: string
} {
  return { sourceNavigator: createSourceNavigator(), labels: labelsOf(name), doc: fixture(name).source }
}

// ---------------------------------------------------------------------------
// Preview-click harness (ticket #87): the common bases of the routePreviewClick
// specs — a preview bundled with its document, a synthetic cancelable click,
// the window.open spy, the interception/open assertions, and the label-click
// routing itself.

/** The event shape routePreviewClick consumes (a DOM click's target + preventDefault). */
export type PreviewClickEvent = Parameters<typeof routePreviewClick>[0]

/** The common context of a preview click: the live preview surface with its paired Preview Labels, and the current document. */
export interface PreviewContext {
  readonly host: HTMLElement
  readonly pairs: LabeledTextElement[]
  readonly doc: string
}

/** The live preview of a fixture plus its source document — the common setup of the preview-click specs. */
export function previewOf(name: string): PreviewContext {
  const { host, pairs } = pairsOf(name)
  return { host, pairs, doc: fixture(name).source }
}

/** Raw markup in a live DOM host plus the document it is clicked against — for markup the real fixtures cannot carry (e.g. a javascript: href that PlantUML blanks in its rendered SVG). */
export function rawPreview(markup: string, doc: string): PreviewContext {
  const { host, pairs } = rawPairs(markup)
  return { host, pairs, doc }
}

/**
 * A synthetic click on `target`: a real cancelable MouseEvent plus the
 * routePreviewClick-shaped event wired to it, so `event.defaultPrevented`
 * observes the anchor interception exactly like the /editor page's delegated
 * click handler.
 */
export function clickOn(target: EventTarget | null): { event: MouseEvent; click: PreviewClickEvent } {
  const event = new MouseEvent('click', { bubbles: true, cancelable: true })
  return { event, click: { target, preventDefault: () => event.preventDefault() } }
}

/** A fresh window.open spy for the injectable WindowOpen seam: records every call. */
export function mockWindowOpen(): Mock<WindowOpen> {
  return vi.fn<WindowOpen>()
}

/**
 * Asserts the open side of the Hyperlink policy: `open` was called exactly
 * `times` times, always as window.open(href, '_blank', 'noopener,noreferrer')
 * — a new tab without opener access.
 */
export function expectOpenedInNewTab(open: MockInstance, href: string, times = 1): void {
  expect(open).toHaveBeenCalledTimes(times)
  for (const call of open.mock.calls) expect(call).toEqual([href, '_blank', 'noopener,noreferrer'])
}

/** Asserts the anchor interception of a routed click: preventDefault ran on the real event and in the outcome — the editor page never navigates. */
export function expectIntercepted(click: { event: MouseEvent; outcome: PreviewClickOutcome }): void {
  expect(click.event.defaultPrevented).toBe(true)
  expect(click.outcome.defaultPrevented).toBe(true)
}

/** Asserts that a routed click was NOT intercepted (a plain, non-anchor Preview Label). */
export function expectNotIntercepted(click: { event: MouseEvent; outcome: PreviewClickOutcome }): void {
  expect(click.event.defaultPrevented).toBe(false)
  expect(click.outcome.defaultPrevented).toBe(false)
}

/**
 * Routes a synthetic click on the <text> element paired with the Preview Label
 * `text`, exactly like the /editor page's delegated click handler: a real
 * cancelable MouseEvent (so defaultPrevented observes the interception) whose
 * target is the label's live element.
 */
export function clickPreviewLabel(
  preview: PreviewContext,
  text: string,
  windowOpen: WindowOpen = mockWindowOpen(),
  navigator: SourceNavigator = createSourceNavigator(),
): { outcome: PreviewClickOutcome; event: MouseEvent; windowOpen: WindowOpen; navigator: SourceNavigator } {
  const pair = preview.pairs.find((p) => p.label.text === text)
  expect(pair, `expected a Preview Label with text ${JSON.stringify(text)}`).toBeDefined()
  const { event, click } = clickOn(pair!.el)
  const outcome = routePreviewClick(click, navigator, {
    surface: preview.host,
    labels: preview.pairs,
    document: preview.doc,
    windowOpen,
  })
  return { outcome, event, windowOpen, navigator }
}
