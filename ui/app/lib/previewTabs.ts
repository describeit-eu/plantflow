export type PreviewTabId = 'diagram' | 'petrinet' | 'explanation'

export const PREVIEW_TABS: ReadonlyArray<{ id: PreviewTabId; label: string }> = [
  { id: 'diagram', label: 'Diagram' },
  { id: 'petrinet', label: 'Petri Net' },
  { id: 'explanation', label: 'Explanation' },
]

export const DEFAULT_PREVIEW_TAB: PreviewTabId = 'diagram'

export interface PreviewTabState {
  readonly active: PreviewTabId
  activate: (tab: PreviewTabId) => void
}

export function createPreviewTabState(
  initial: PreviewTabId = DEFAULT_PREVIEW_TAB,
): PreviewTabState {
  let active = initial
  return {
    get active() {
      return active
    },
    activate(tab: PreviewTabId) {
      active = tab
    },
  }
}
