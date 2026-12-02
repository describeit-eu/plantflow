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
import hyperlinksPuml from './fixtures/hyperlinks.puml?raw'
import hyperlinksSvg from './fixtures/hyperlinks.svg?raw'
import labelsPuml from './fixtures/labels.puml?raw'
import labelsSvg from './fixtures/labels.svg?raw'
import loopcasePuml from './fixtures/loopcase.puml?raw'
import loopcaseSvg from './fixtures/loopcase.svg?raw'
import samplePuml from './fixtures/sample.puml?raw'
import sampleSvg from './fixtures/sample.svg?raw'

export interface Fixture {
  readonly source: string
  readonly svg: string
}

const FIXTURES: Record<string, Fixture> = {
  sample: { source: samplePuml, svg: sampleSvg },
  hyperlinks: { source: hyperlinksPuml, svg: hyperlinksSvg },
  labels: { source: labelsPuml, svg: labelsSvg },
  loopcase: { source: loopcasePuml, svg: loopcaseSvg },
}

export function fixture(name: string): Fixture {
  const found = FIXTURES[name]
  expect(found, `fixture ${name} (.puml + .svg)`).toBeDefined()
  return found as Fixture
}

export function sanitisedSvg(name: string): string {
  return sanitizeSvg(fixture(name).svg)
}

export function labelsOf(name: string): PreviewLabel[] {
  return extractPreviewLabels(sanitisedSvg(name))
}

export function insertedDom(name: string): HTMLElement {
  const host = document.createElement('div')
  host.innerHTML = sanitisedSvg(name)
  return host
}

export function pairsOf(name: string): { host: HTMLElement; pairs: LabeledTextElement[] } {
  const host = insertedDom(name)
  return { host, pairs: extractFromDocument(host) }
}

export function rawPairs(markup: string): { host: HTMLElement; pairs: LabeledTextElement[] } {
  const host = document.createElement('div')
  host.innerHTML = markup
  return { host, pairs: extractFromDocument(host) }
}

export function labelWithText(labels: PreviewLabel[], text: string): PreviewLabel {
  const found = labels.filter((l) => l.text === text)
  expect(found.length, `expected a Preview Label with text ${JSON.stringify(text)}`).toBeGreaterThan(0)
  return found[0]
}

export const rangeOf = (doc: string, searchText: string): SelectionRange => ({
  from: doc.indexOf(searchText),
  to: doc.indexOf(searchText) + searchText.length,
})

export function occurrenceRanges(doc: string, searchText: string): SelectionRange[] {
  return findOccurrences(doc, searchText).map((from): SelectionRange => ({ from, to: from + searchText.length }))
}

export function navigatorFor(name: string): {
  sourceNavigator: SourceNavigator
  labels: PreviewLabel[]
  doc: string
} {
  return { sourceNavigator: createSourceNavigator(), labels: labelsOf(name), doc: fixture(name).source }
}

export type PreviewClickEvent = Parameters<typeof routePreviewClick>[0]

export interface PreviewContext {
  readonly host: HTMLElement
  readonly pairs: LabeledTextElement[]
  readonly doc: string
}

export function previewOf(name: string): PreviewContext {
  const { host, pairs } = pairsOf(name)
  return { host, pairs, doc: fixture(name).source }
}

export function rawPreview(markup: string, doc: string): PreviewContext {
  const { host, pairs } = rawPairs(markup)
  return { host, pairs, doc }
}

export function clickOn(target: EventTarget | null): { event: MouseEvent; click: PreviewClickEvent } {
  const event = new MouseEvent('click', { bubbles: true, cancelable: true })
  return { event, click: { target, preventDefault: () => event.preventDefault() } }
}

export function mockWindowOpen(): Mock<WindowOpen> {
  return vi.fn<WindowOpen>()
}

export function expectOpenedInNewTab(open: MockInstance, href: string, times = 1): void {
  expect(open).toHaveBeenCalledTimes(times)
  for (const call of open.mock.calls) expect(call).toEqual([href, '_blank', 'noopener,noreferrer'])
}

export function expectIntercepted(click: { event: MouseEvent; outcome: PreviewClickOutcome }): void {
  expect(click.event.defaultPrevented).toBe(true)
  expect(click.outcome.defaultPrevented).toBe(true)
}

export function expectNotIntercepted(click: { event: MouseEvent; outcome: PreviewClickOutcome }): void {
  expect(click.event.defaultPrevented).toBe(false)
  expect(click.outcome.defaultPrevented).toBe(false)
}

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
