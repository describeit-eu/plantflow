import DOMPurify from 'dompurify'

export function sanitizeSvg(svg: string): string {
  if (!DOMPurify.isSupported) {
    return ''
  }
  return DOMPurify.sanitize(svg, {
    USE_PROFILES: { svg: true, svgFilters: true },
  })
}
