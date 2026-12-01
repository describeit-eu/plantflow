// Vitest specs for the SVG sanitiser: the Render Server's SVG is untrusted,
// and the /editor page only ever inserts what sanitizeSvg returns (the
// Diagram Preview). The jsdom environment provides the DOM DOMPurify needs.
import DOMPurify from 'dompurify'
import { describe, expect, it } from 'vitest'
import { sanitizeSvg } from '../app/lib/sanitizeSvg'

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
