// The Render Server's SVG is untrusted input: sanitise it with DOMPurify's SVG
// profile before it is inserted inline into the /editor page (script elements
// and event-handler attributes are removed). Runs client-side only — it is
// called from the page's fetch handler, never during SSR.
import DOMPurify from 'dompurify'

export function sanitizeSvg(svg: string): string {
  if (!DOMPurify.isSupported) {
    // Never insert markup that could not be sanitised.
    return ''
  }
  return DOMPurify.sanitize(svg, {
    USE_PROFILES: { svg: true, svgFilters: true },
  })
}
