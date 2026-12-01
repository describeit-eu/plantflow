<script setup lang="ts">
// /editor (spec #81, ADR-0013): split view with a CodeMirror 6 source editor
// on the left and the Diagram Preview on the right. Edits re-render the
// preview 300 ms after the last keystroke through the same-origin Nitro proxy
// POST /api/render (which forwards to the cli Render Server, `plantflow serve`).
// Source Navigation (ticket #86): clicking a clickable Preview Label in the
// preview selects, scrolls to and highlights the matching source text in the
// editor; the pure logic lives in app/lib/sourceNavigator.ts (the test seam).
// Hyperlink clicks (ticket #87): an allowlisted href (http:, https:, mailto:)
// additionally opens in a new tab with noopener,noreferrer — the window.open
// call sits behind the injectable seam in app/lib/previewClick.ts.
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { SAMPLE_DIAGRAM } from '../lib/sampleDiagram'
import { createRenderScheduler, SequenceTracker } from '../lib/renderPipeline'
import { sanitizeSvg } from '../lib/sanitizeSvg'
import { createSourceNavigator, type LabeledTextElement, type SelectionRange } from '../lib/sourceNavigator'
import { routePreviewClick } from '../lib/previewClick'

// Nothing is persisted: a reload restores the built-in sample diagram.
const source = ref<string>(SAMPLE_DIAGRAM)
const svg = ref<string>('') // sanitised inline SVG of the last good render
const syntaxError = ref<{ line: number | null; message: string } | null>(null)
const unavailable = ref<boolean>(false)

/** The handle the SourceEditor component exposes to this page. */
type SourceEditorHandle = {
  /** Selects, scrolls to, highlights and focuses `range` in the editor. */
  selectRange: (range: SelectionRange) => void
}

// CodeMirror view handle (exposed by SourceEditor) and the preview surface.
const sourceEditor = ref<SourceEditorHandle | null>(null)
const previewSurface = ref<HTMLElement | null>(null)

// The Source Navigator: extracts Preview Labels from the live preview DOM and
// resolves clicks to selection ranges, with occurrence cycling. All matching
// happens against the CURRENT editor document, never a stale snapshot.
const sourceNavigator = createSourceNavigator()
// Preview Labels of the currently shown preview, each PAIRED with its live
// <text> element in the inserted DOM — derived from the DOM itself after each
// render, so empty <text> fragments can never shift the element↔label pairing.
let currentLabels: LabeledTextElement[] = []

// Debounced render pipeline: each request carries a sequence number and
// out-of-order responses are dropped (a slow, stale render never wins).
const scheduler = createRenderScheduler({
  delayMs: 300,
  dispatch: (doc, seq) => {
    void sendRender(doc, seq)
  },
})
const sequences = new SequenceTracker()

// The proxy relays status + body unchanged; a non-JSON body reads as null.
async function parseJsonBody<T>(response: Response): Promise<T | null> {
  return (await response.json().catch(() => null)) as T | null
}

// The `{line, message}` preview-error object built by the 422/else branches.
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
    // Network failure talking to the UI's own origin: same as 503.
    if (sequences.accept(seq)) unavailable.value = true
    return
  }
  if (!sequences.accept(seq)) return // a newer response was already applied

  if (response.status === 200) {
    const data = await parseJsonBody<{ svg?: unknown }>(response)
    if (typeof data?.svg === 'string') {
      svg.value = sanitizeSvg(data.svg) // untrusted SVG, sanitised before inline insertion
      syntaxError.value = null
      unavailable.value = false
      void refreshPreviewLabels() // mark clickable Preview Labels of the new preview
    }
  } else if (response.status === 422) {
    const data = await parseJsonBody<{ error?: { line?: unknown; message?: unknown } }>(response)
    // Keep the last good preview; show message + line below it.
    syntaxError.value = renderError(data?.error, 'Syntax error')
    unavailable.value = false
  } else if (response.status === 503) {
    // Render Server unreachable: the editor keeps working, the next edit retries.
    unavailable.value = true
  } else {
    const data = await parseJsonBody<{ error?: { message?: unknown } }>(response)
    syntaxError.value = renderError(data?.error, `Render failed (HTTP ${response.status})`)
    unavailable.value = false
  }
}

onMounted(() => {
  // Initial render of the sample diagram on load (never during SSR).
  if (import.meta.client) scheduler.schedule(source.value)
  // One delegated click handler on the preview surface: it survives the
  // v-html replacement of the SVG after every render.
  previewSurface.value?.addEventListener('click', onPreviewClick)
})
watch(source, (doc) => {
  sourceNavigator.reset() // any document change resets the occurrence cycle
  void refreshPreviewLabels() // clickability is judged against the current document
  if (import.meta.client) scheduler.schedule(doc) // never during SSR
})
onBeforeUnmount(() => {
  scheduler.cancel()
  previewSurface.value?.removeEventListener('click', onPreviewClick)
})

/**
 * The ONE place the preview's <text> elements are queried: extracts the
 * Preview Labels of the LIVE inserted SVG, each paired with its own <text>
 * element (empty fragments are skipped on the same pass, so the element↔label
 * pairing is 1:1 by construction — never an index zip against a separately
 * parsed string).
 */
function previewLabels(): LabeledTextElement[] {
  const surface = previewSurface.value
  return surface ? sourceNavigator.extractFromDocument(surface) : []
}

/**
 * After each successful render, marks the clickable Preview Labels of the
 * freshly inserted SVG with the clickable class (pointer cursor + hover
 * style). Only labels whose search text occurs in the current document are
 * clickable; unmatched (e.g. creole-transformed) labels stay inert.
 */
async function refreshPreviewLabels(): Promise<void> {
  await nextTick() // wait for v-html to insert the new SVG
  currentLabels = previewLabels()
  for (const { el, label } of currentLabels) {
    if (sourceNavigator.isClickable(label, source.value)) {
      el.classList.add('preview-label-clickable')
    } else {
      el.classList.remove('preview-label-clickable')
    }
  }
}

/**
 * Preview click → interception + Hyperlink policy + Source Navigation (tickets
 * #86/#87, spec #81). The pure routing lives in app/lib/previewClick.ts (the
 * test seam): every anchor click is intercepted (preventDefault), so the
 * editor page never navigates away; an allowlisted Hyperlink href (http:,
 * https:, mailto:) opens in a new tab with noopener,noreferrer while every
 * other scheme or relative target never opens; and Source Navigation runs on
 * the label's search text (the href for a Hyperlink) in both cases. The
 * clicked element is mapped to its label through the stored live-DOM pairing,
 * and the range is resolved against the CURRENT editor document.
 */
function onPreviewClick(event: MouseEvent): void {
  const outcome = routePreviewClick(event, sourceNavigator, {
    surface: previewSurface.value,
    labels: currentLabels,
    document: source.value,
    // windowOpen defaults to the browser's window.open
  })
  if (outcome.range) sourceEditor.value?.selectRange(outcome.range) // select + scrollIntoView + highlight + focus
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

/* Scaling of the inline SVG is left to the browser. */
.preview-surface :deep(svg) {
  max-width: 100%;
  height: auto;
}

/* Clickable Preview Labels (Source Navigation, ticket #86): only labels whose
   search text occurs in the current document get this class. */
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
