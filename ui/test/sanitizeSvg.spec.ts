import DOMPurify from 'dompurify'
import { describe, expect, it } from 'vitest'
import { PREVIEW_FOREGROUND, PREVIEW_SHAPE_BACKGROUND, sanitizeSvg } from '../app/lib/sanitizeSvg'
import { sanitisedSvg } from './helpers'

describe('sanitizeSvg', () => {
  it('keeps the SVG structure, text labels and allowlisted hyperlinks but strips scripts and event handlers', () => {
    const dirty =
      '<svg xmlns="http://www.w3.org/2000/svg">' +
      '<script>alert(1)</script>' +
      '<text x="1" y="2" onclick="alert(2)">Receive order</text>' +
      '<a href="https://plantuml.com"><text x="1" y="3">PlantUML documentation</text></a>' +
      '</svg>'
    const clean = sanitizeSvg(dirty)
    expect(clean).toContain('Receive order')
    expect(clean).toContain('PlantUML documentation')
    expect(clean).toContain('https://plantuml.com')
    expect(clean).not.toContain('script')
    expect(clean).not.toContain('onclick')
    expect(clean).not.toContain('alert')
  })

  it('strips the background declaration from the root svg style so the rendered diagram is transparent', () => {
    const clean = sanitizeSvg(
      '<svg xmlns="http://www.w3.org/2000/svg" style="width:276px;height:534px;background:#FFFFFF;" width="276px">' +
        '<text x="1" y="2">Receive order</text></svg>',
    )
    expect(clean).not.toMatch(/background/i)
    expect(clean).toContain('width:276px')
    expect(clean).toContain('height:534px')
    expect(clean).toContain('Receive order')
  })

  it('strips background-color as well and keeps inner elements untouched', () => {
    const clean = sanitizeSvg(
      '<svg xmlns="http://www.w3.org/2000/svg" style="background-color:#fff;width:10px">' +
        '<rect style="background:#123456" width="5" height="5"/></svg>',
    )
    expect(clean).toContain('width:10px')
    expect(clean).not.toContain('background-color')
    expect(clean).toContain('background:#123456')
  })

  it('removes the PlantUML white background from the bundled sample fixture', () => {
    expect(sanitisedSvg('sample')).not.toMatch(/background/i)
  })

  it('colors lines and strokes with the source text color', () => {
    const clean = sanitizeSvg(
      '<svg xmlns="http://www.w3.org/2000/svg">' +
        '<line x1="0" y1="0" x2="9" y2="9" style="stroke:#181818;stroke-width:1;"/>' +
        '<rect width="5" height="5" fill="#F1F1F1" style="stroke:#181818"/>' +
        '</svg>',
    )
    expect(clean).toContain(`stroke:${PREVIEW_FOREGROUND}`)
    expect(clean).not.toContain('#181818')
  })

  it('colors text with the source text color and no stroke', () => {
    const clean = sanitizeSvg(
      '<svg xmlns="http://www.w3.org/2000/svg"><text x="1" y="2" fill="#181818">Receive order</text></svg>',
    )
    expect(clean).toContain(`fill:${PREVIEW_FOREGROUND}`)
    expect(clean).toContain('stroke:none')
    expect(clean).not.toContain('#181818')
  })

  it('colors shape backgrounds with the selected-tab color and keeps fill="none"', () => {
    const clean = sanitizeSvg(
      '<svg xmlns="http://www.w3.org/2000/svg">' +
        '<rect width="5" height="5" fill="#F1F1F1"/>' +
        '<line x1="0" y1="0" x2="9" y2="9" fill="none" style="stroke:#181818"/>' +
        '</svg>',
    )
    expect(clean).toContain(`fill:${PREVIEW_SHAPE_BACKGROUND}`)
    expect(clean).toContain('fill="none"')
    expect(clean).not.toContain('#F1F1F1')
  })

  it('recolors the bundled sample fixture: no PlantUML ink colors remain', () => {
    const clean = sanitisedSvg('sample')
    expect(clean).toContain(PREVIEW_FOREGROUND)
    expect(clean).toContain(PREVIEW_SHAPE_BACKGROUND)
    expect(clean).not.toContain('#181818')
    expect(clean).not.toContain('#F1F1F1')
  })

  it('returns an empty string when DOMPurify is not supported — unsanitised markup is never inserted', () => {
    const original = DOMPurify.isSupported
    DOMPurify.isSupported = false
    try {
      expect(sanitizeSvg('<svg xmlns="http://www.w3.org/2000/svg"><text>hi</text></svg>')).toBe('')
    } finally {
      DOMPurify.isSupported = original
    }
  })
})
