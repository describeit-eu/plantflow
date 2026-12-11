import DOMPurify from 'dompurify'

export const PREVIEW_FOREGROUND = '#e8f5ee'
export const PREVIEW_SHAPE_BACKGROUND = '#1d4a31'

function setStyleProp(style: string, prop: string, value: string | null): string {
  const kept = style
    .split(';')
    .map((part) => part.trim())
    .filter((part) => part.length > 0 && !part.toLowerCase().startsWith(`${prop}:`))
  if (value !== null) kept.push(`${prop}:${value}`)
  return kept.join(';')
}

function restyleSvgNode(el: Element): void {
  const tag = el.tagName.toLowerCase()
  const isText = tag === 'text' || tag === 'tspan'
  let style = el.getAttribute('style') ?? ''
  if (tag === 'svg') {
    style = setStyleProp(style, 'background', null)
    style = setStyleProp(style, 'background-color', null)
  }
  style = setStyleProp(style, 'stroke', isText ? 'none' : PREVIEW_FOREGROUND)
  if (isText) {
    style = setStyleProp(style, 'fill', PREVIEW_FOREGROUND)
  } else {
    const fillAttr = (el.getAttribute('fill') ?? '').toLowerCase()
    if (fillAttr !== '' && fillAttr !== 'none') style = setStyleProp(style, 'fill', PREVIEW_SHAPE_BACKGROUND)
  }
  el.setAttribute('style', style)
  if (el.hasAttribute('stroke')) el.setAttribute('stroke', isText ? 'none' : PREVIEW_FOREGROUND)
  const fill = el.getAttribute('fill')
  if (fill !== null) {
    if (isText) el.setAttribute('fill', PREVIEW_FOREGROUND)
    else if (fill.toLowerCase() !== 'none') el.setAttribute('fill', PREVIEW_SHAPE_BACKGROUND)
  }
}

if (typeof DOMPurify.addHook === 'function') {
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    if (node.nodeType === 1) restyleSvgNode(node as Element)
  })
}

export function sanitizeSvg(svg: string): string {
  if (!DOMPurify.isSupported) {
    return ''
  }
  return DOMPurify.sanitize(svg, {
    USE_PROFILES: { svg: true, svgFilters: true },
  })
}
