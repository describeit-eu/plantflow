<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { SAMPLE_DIAGRAM } from '../lib/sampleDiagram'
import { createRenderScheduler, SequenceTracker } from '../lib/renderPipeline'
import { buildLineExplanations } from '../lib/lineExplanations'
import { sanitizeSvg } from '../lib/sanitizeSvg'
import { createSourceNavigator, type LabeledTextElement, type SelectionRange } from '../lib/sourceNavigator'
import { routePreviewClick } from '../lib/previewClick'
import {
  createPreviewTabState,
  normalizeError,
  parseDualEnvelope,
  PREVIEW_TABS,
  type ArtifactError,
  type DualRenderResponse,
  type ExplanationEntry,
  type PreviewTabId,
} from '../lib/dualEnvelope'

const source = ref<string>(SAMPLE_DIAGRAM)
const artifacts = ref<DualRenderResponse | null>(null)
const transportError = ref<ArtifactError | null>(null)
const unavailable = ref<boolean>(false)

const tabState = createPreviewTabState()
const activeTab = ref<PreviewTabId>(tabState.active)

type SourceEditorHandle = {
  selectRange: (range: SelectionRange) => void
}

const sourceEditor = ref<SourceEditorHandle | null>(null)
const previewSurface = ref<HTMLElement | null>(null)

const sourceNavigator = createSourceNavigator()
let currentLabels: LabeledTextElement[] = []

const scheduler = createRenderScheduler({
  delayMs: 300,
  dispatch: (doc, seq) => {
    void sendRender(doc, seq)
  },
})
const sequences = new SequenceTracker()

const isExplanationTab = computed(() => activeTab.value === 'explanation')
const explanation = computed<ExplanationEntry[]>(() => artifacts.value?.explanation ?? [])
const lineExplanations = computed(() => buildLineExplanations(explanation.value))
const activeArtifact = computed(() => {
  const tab = activeTab.value
  if (tab === 'explanation' || artifacts.value === null) return null
  return artifacts.value[tab]
})
const activeSvg = computed(() => {
  const artifact = activeArtifact.value
  return artifact?.kind === 'svg' ? sanitizeSvg(artifact.svg) : ''
})
const activeError = computed<ArtifactError | null>(() => {
  const artifact = activeArtifact.value
  return artifact?.kind === 'error' ? artifact.error : null
})

function selectTab(tab: PreviewTabId): void {
  tabState.activate(tab)
  activeTab.value = tabState.active
}

async function parseJsonBody<T>(response: Response): Promise<T | null> {
  return (await response.json().catch(() => null)) as T | null
}

function renderError(error: unknown, fallbackMessage: string): ArtifactError {
  return normalizeError(error, fallbackMessage)
}

async function sendRender(doc: string, seq: number): Promise<void> {
  let response: Response
  try {
    response = await fetch('/api/render', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ source: doc }),
    })
  } catch {
    if (sequences.accept(seq)) unavailable.value = true
    return
  }
  if (!sequences.accept(seq)) return

  if (response.status === 503) {
    unavailable.value = true
    return
  }
  const data = await parseJsonBody<unknown>(response)
  if (response.status === 200 || response.status === 422 || response.status === 500) {
    const dual = parseDualEnvelope(data)
    if (dual !== null) {
      artifacts.value = dual
      transportError.value = null
      unavailable.value = false
      void refreshPreviewLabels()
      return
    }
  }
  const error = (data as { error?: unknown } | null)?.error
  transportError.value = renderError(error, `Render failed (HTTP ${response.status})`)
  unavailable.value = false
}

onMounted(() => {
  if (import.meta.client) scheduler.schedule(source.value)
})
watch(source, (doc) => {
  sourceNavigator.reset()
  void refreshPreviewLabels()
  if (import.meta.client) scheduler.schedule(doc)
})
watch(activeTab, () => {
  void refreshPreviewLabels()
})
onBeforeUnmount(() => {
  scheduler.cancel()
})

function previewLabels(): LabeledTextElement[] {
  const surface = previewSurface.value
  return surface ? sourceNavigator.extractFromDocument(surface) : []
}

async function refreshPreviewLabels(): Promise<void> {
  await nextTick()
  currentLabels = previewLabels()
  for (const { el, label } of currentLabels) {
    if (sourceNavigator.isClickable(label, source.value)) {
      el.classList.add('preview-label-clickable')
    } else {
      el.classList.remove('preview-label-clickable')
    }
  }
}

function onPreviewClick(event: MouseEvent): void {
  const outcome = routePreviewClick(event, sourceNavigator, {
    surface: previewSurface.value,
    labels: currentLabels,
    document: source.value,
  })
  if (outcome.range) sourceEditor.value?.selectRange(outcome.range)
}

</script>

<template>
  <main class="editor-page">
    <header class="editor-header">
      <h1 class="brand">PlantFlow Editor</h1>
      <NuxtLink class="home-link" to="/">Back to home</NuxtLink>
    </header>
    <div class="split">
      <section class="pane editor-pane">
        <h2 class="pane-title">Source</h2>
        <div class="editor-host">
          <ClientOnly>
            <SourceEditor ref="sourceEditor" v-model="source" :line-explanations="lineExplanations" />
          </ClientOnly>
        </div>
      </section>
      <section class="pane preview-pane">
        <h2 class="pane-title">Preview</h2>
        <div class="preview-tabs" role="tablist">
          <button
            v-for="tab in PREVIEW_TABS"
            :key="tab.id"
            type="button"
            role="tab"
            class="preview-tab"
            :class="{ 'preview-tab-active': activeTab === tab.id }"
            :aria-selected="activeTab === tab.id"
            @click="selectTab(tab.id)"
          >
            {{ tab.label }}
          </button>
        </div>
        <div
          v-if="isExplanationTab"
          class="explanation-surface"
          role="tabpanel"
        >
          <p v-if="explanation.length === 0" class="explanation-empty">
            No explanation available for this source.
          </p>
          <div
            v-for="(entry, index) in explanation"
            :key="index"
            class="explanation-entry"
            :class="{ 'explanation-entry-error': entry.input.length === 0 }"
          >
            <pre v-if="entry.input.length > 0" class="explanation-input"><code>{{ entry.input.join('\n') }}</code></pre>
            <p class="explanation-text">
              <span v-if="entry.lineNumber !== undefined" class="explanation-line">Line {{ entry.lineNumber }}: </span>{{ entry.explain }}
            </p>
          </div>
        </div>
        <div v-else ref="previewSurface" class="preview-surface" v-html="activeSvg" @click="onPreviewClick" />
        <p v-if="activeError" class="preview-error">
          <template v-if="activeError.line !== null">Line {{ activeError.line }}: </template>{{ activeError.message }}
        </p>
        <p v-if="transportError" class="preview-error">
          <template v-if="transportError.line !== null">Line {{ transportError.line }}: </template>{{ transportError.message }}
        </p>
        <p v-if="unavailable" class="preview-unavailable">
          Render Server unavailable — start it with <code>plantflow serve</code>
          (default <code>http://localhost:8080</code>). The editor keeps working;
          the preview retries on your next edit.
        </p>
      </section>
    </div>
  </main>
</template>

<style scoped>
.editor-page {
  height: 100vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.editor-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.75rem 1.25rem;
  border-bottom: 1px solid #2e7d5b;
  background: #143723;
}

.brand {
  margin: 0;
  font-size: 1.4rem;
  letter-spacing: 0.04em;
  color: #7ee2a8;
}

.home-link {
  color: #7ee2a8;
  text-decoration: none;
  border: 1px solid #2e7d5b;
  border-radius: 8px;
  padding: 0.3rem 0.8rem;
}

.home-link:hover,
.home-link:focus-visible {
  background: #1d4a31;
}

.split {
  flex: 1;
  display: grid;
  grid-template-columns: 1fr 1fr;
  min-height: 0;
}

.pane {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  padding: 0.75rem 1rem;
}

.editor-pane {
  border-right: 1px solid #2e7d5b;
}

.pane-title {
  margin: 0 0 0.5rem;
  font-size: 0.95rem;
  font-weight: 600;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: #b9d9c6;
}

.editor-host {
  flex: 1;
  min-height: 0;
  border: 1px solid #2e7d5b;
  border-radius: 8px;
  overflow: hidden;
  background: #10241a;
}

.preview-pane {
  min-height: 0;
}

.preview-tabs {
  display: flex;
  gap: 0.25rem;
  margin-bottom: 0.5rem;
}

.preview-tab {
  border: 1px solid #2e7d5b;
  border-radius: 8px 8px 0 0;
  background: transparent;
  color: #b9d9c6;
  padding: 0.3rem 0.9rem;
  font-size: 0.85rem;
  cursor: pointer;
}

.preview-tab:hover,
.preview-tab:focus-visible {
  background: #1d4a31;
}

.preview-tab-active {
  background: #1d4a31;
  color: #7ee2a8;
  font-weight: 600;
}

.preview-surface {
  flex: 1;
  min-height: 0;
  overflow: auto;
  border: 1px solid #2e7d5b;
  border-radius: 8px;
  background: #fdfdfd;
  padding: 0.5rem;
}

.preview-surface :deep(svg) {
  max-width: 100%;
  height: auto;
}

.preview-surface :deep(text.preview-label-clickable) {
  cursor: pointer;
}

.preview-surface :deep(text.preview-label-clickable:hover) {
  fill: #1d6b40;
  text-decoration: underline;
}

.explanation-surface {
  flex: 1;
  min-height: 0;
  overflow: auto;
  border: 1px solid #2e7d5b;
  border-radius: 8px;
  background: #fdfdfd;
  padding: 0.5rem;
  color: #1c2b22;
}

.explanation-empty {
  margin: 0.5rem;
  color: #5c6f64;
  font-size: 0.9rem;
}

.explanation-entry {
  padding: 0.4rem 0.6rem;
  border-bottom: 1px solid #d7e4dc;
}

.explanation-entry:last-child {
  border-bottom: none;
}

.explanation-entry-error {
  border-left: 3px solid #b3452e;
  background: #f9ece8;
}

.explanation-input {
  margin: 0 0 0.25rem;
  padding: 0.35rem 0.5rem;
  border-radius: 6px;
  background: #10241a;
  color: #7ee2a8;
  font-family: ui-monospace, 'Cascadia Mono', Menlo, monospace;
  font-size: 0.8rem;
  white-space: pre-wrap;
}

.explanation-text {
  margin: 0;
  font-size: 0.88rem;
}

.explanation-line {
  font-weight: 600;
  color: #1d6b40;
}

.preview-error {
  margin: 0.5rem 0 0;
  padding: 0.5rem 0.75rem;
  border: 1px solid #b3452e;
  border-radius: 8px;
  background: #3a1a12;
  color: #f2b8a6;
  font-family: ui-monospace, 'Cascadia Mono', Menlo, monospace;
  font-size: 0.85rem;
  white-space: pre-wrap;
}

.preview-unavailable {
  margin: 0.5rem 0 0;
  padding: 0.5rem 0.75rem;
  border: 1px solid #b38a2e;
  border-radius: 8px;
  background: #33270e;
  color: #f2dfa6;
  font-size: 0.9rem;
}

.preview-unavailable code {
  font-family: ui-monospace, 'Cascadia Mono', Menlo, monospace;
}
</style>
