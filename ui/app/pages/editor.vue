<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { SAMPLE_DIAGRAM } from '../lib/sampleDiagram'
import { createRenderScheduler, SequenceTracker } from '../lib/renderPipeline'
import { sanitizeSvg } from '../lib/sanitizeSvg'
import { createSourceNavigator, type LabeledTextElement, type SelectionRange } from '../lib/sourceNavigator'
import { routePreviewClick } from '../lib/previewClick'

const source = ref<string>(SAMPLE_DIAGRAM)
const svg = ref<string>('')
const syntaxError = ref<{ line: number | null; message: string } | null>(null)
const unavailable = ref<boolean>(false)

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

async function parseJsonBody<T>(response: Response): Promise<T | null> {
  return (await response.json().catch(() => null)) as T | null
}

function renderError(
  error: { line?: unknown; message?: unknown } | undefined,
  fallbackMessage: string,
): { line: number | null; message: string } {
  return {
    line: typeof error?.line === 'number' ? error.line : null,
    message: typeof error?.message === 'string' ? error.message : fallbackMessage,
  }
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

  if (response.status === 200) {
    const data = await parseJsonBody<{ svg?: unknown }>(response)
    if (typeof data?.svg === 'string') {
      svg.value = sanitizeSvg(data.svg)
      syntaxError.value = null
      unavailable.value = false
      void refreshPreviewLabels()
    }
  } else if (response.status === 422) {
    const data = await parseJsonBody<{ error?: { line?: unknown; message?: unknown } }>(response)
    syntaxError.value = renderError(data?.error, 'Syntax error')
    unavailable.value = false
  } else if (response.status === 503) {
    unavailable.value = true
  } else {
    const data = await parseJsonBody<{ error?: { message?: unknown } }>(response)
    syntaxError.value = renderError(data?.error, `Render failed (HTTP ${response.status})`)
    unavailable.value = false
  }
}

onMounted(() => {
  if (import.meta.client) scheduler.schedule(source.value)
  previewSurface.value?.addEventListener('click', onPreviewClick)
})
watch(source, (doc) => {
  sourceNavigator.reset()
  void refreshPreviewLabels()
  if (import.meta.client) scheduler.schedule(doc)
})
onBeforeUnmount(() => {
  scheduler.cancel()
  previewSurface.value?.removeEventListener('click', onPreviewClick)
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
            <SourceEditor ref="sourceEditor" v-model="source" />
          </ClientOnly>
        </div>
      </section>
      <section class="pane preview-pane">
        <h2 class="pane-title">Diagram Preview</h2>
        <div ref="previewSurface" class="preview-surface" v-html="svg" />
        <p v-if="syntaxError" class="preview-error">
          <template v-if="syntaxError.line !== null">Line {{ syntaxError.line }}: </template>{{ syntaxError.message }}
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
  min-height: 100vh;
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
  overflow: auto;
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
