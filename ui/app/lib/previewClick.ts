import {
  isAllowedHyperlinkScheme,
  type LabeledTextElement,
  type SelectionRange,
  type SourceNavigator,
} from './sourceNavigator'

export type WindowOpen = (url: string, target: string, windowFeatures: string) => unknown

export const browserWindowOpen: WindowOpen = (url, target, windowFeatures) => {
  window.open(url, target, windowFeatures)
}

export function openHyperlinkIfAllowlisted(href: string | null | undefined, open: WindowOpen = browserWindowOpen): boolean {
  if (href == null || !isAllowedHyperlinkScheme(href)) return false
  open(href, '_blank', 'noopener,noreferrer')
  return true
}

export interface PreviewClickOptions {
  surface: Node | null
  labels: readonly LabeledTextElement[]
  document: string
  windowOpen?: WindowOpen
}

export interface PreviewClickOutcome {
  readonly defaultPrevented: boolean
  readonly opened: boolean
  readonly range: SelectionRange | null
}

const inert = (defaultPrevented: boolean): PreviewClickOutcome => ({ defaultPrevented, opened: false, range: null })

export function routePreviewClick(
  event: { target: EventTarget | null; preventDefault: () => void },
  navigator: SourceNavigator,
  options: PreviewClickOptions,
): PreviewClickOutcome {
  const target = event.target
  if (!(target instanceof Element)) return inert(false)
  let defaultPrevented = false
  if (target.closest('a')) {
    event.preventDefault()
    defaultPrevented = true
  }
  const textEl = target.closest('text')
  const surface = options.surface
  if (!textEl || !surface || !surface.contains(textEl)) {
    return inert(defaultPrevented)
  }
  const pair = options.labels.find(({ el }) => el === textEl)
  if (!pair || !navigator.isClickable(pair.label, options.document)) {
    return inert(defaultPrevented)
  }
  const opened = openHyperlinkIfAllowlisted(pair.label.href, options.windowOpen)
  const range = navigator.navigate(pair.label, options.document)
  return { defaultPrevented, opened, range }
}
