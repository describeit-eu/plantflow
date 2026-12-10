import { describe, expect, it } from 'vitest'
import {
  createPreviewTabState,
  DEFAULT_PREVIEW_TAB,
  PREVIEW_TABS,
} from '../app/lib/previewTabs'

describe('preview tabs', () => {
  it('exposes the diagram, petrinet and explanation tabs with Diagram active by default', () => {
    expect(PREVIEW_TABS.map((t) => t.id)).toEqual(['diagram', 'petrinet', 'explanation'])
    expect(DEFAULT_PREVIEW_TAB).toBe('diagram')
    expect(createPreviewTabState().active).toBe('diagram')
  })

  it('activates tabs', () => {
    const state = createPreviewTabState()
    state.activate('petrinet')
    expect(state.active).toBe('petrinet')
    state.activate('explanation')
    expect(state.active).toBe('explanation')
  })
})
