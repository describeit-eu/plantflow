// Shared helpers for the Vitest specs of the pure app/lib modules (ticket
// #86). Not a spec itself: vitest.config.ts only includes test/**/*.spec.ts,
// so this module is imported by the specs, never run directly.
//
// The fixtures under test/fixtures are REAL SVG rendered by PlantUML 1.2026.10
// (plantuml-mit, same SourceStringReader + FileFormatOption(SVG) path as the
// cli Render Server) for the Activity Diagrams in the sibling *.puml files.
import { expect } from 'vitest'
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
