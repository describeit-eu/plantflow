<script setup lang="ts">
// CodeMirror 6 source editor for plain PlantUML text (no syntax highlighting).
// The parent page mounts this component client-only via <ClientOnly>, because
// CodeMirror needs a DOM — during SSR nothing is rendered here.
// Exposes selectRange for Source Navigation (ticket #86, spec #81): the
// /editor page calls it with the range the Source Navigator module resolved
// from a clicked Preview Label.
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { EditorSelection, EditorState, StateEffect, StateField } from '@codemirror/state'
import { Decoration, EditorView, type DecorationSet } from '@codemirror/view'
import { basicSetup } from 'codemirror'
import type { SelectionRange } from '../lib/sourceNavigator'

const props = defineProps<{ modelValue: string }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const host = ref<HTMLElement | null>(null)
let view: EditorView | null = null

// Minimal dark theme matching the PlantFlow page.
const editorTheme = EditorView.theme(
  {
    '&': { backgroundColor: '#10241a', color: '#e8f5ee' },
    '.cm-content': { caretColor: '#7ee2a8' },
    '.cm-gutters': { backgroundColor: '#10241a', color: '#5f8a74', border: 'none' },
  },
  { dark: true },
)

// Source Navigation highlight (spec #81): a mark decoration over the range of
// the last Preview Label click, kept visible after the editor loses focus. The
// next Source Navigation replaces it (via the effect below) and any document
// change clears it, so the mark never points at stale text.
const setNavigationHighlight = StateEffect.define<DecorationSet>()
const navigationHighlightField = StateField.define<DecorationSet>({
  create: () => Decoration.none,
  update: (value, tr) => {
    let next = value.map(tr.changes)
    for (const effect of tr.effects) {
      if (effect.is(setNavigationHighlight)) next = effect.value
    }
    if (tr.docChanged) next = Decoration.none // any edit clears the mark
    return next
  },
  provide: (field) => EditorView.decorations.from(field),
})
const navigationHighlightMark = Decoration.mark({ class: 'cm-source-navigation-highlight' })

/**
 * Source Navigation: selects `range` in the editor, scrolls it into view, adds
 * the highlight mark over the same range and focuses the editor, so the user
 * can start typing at the selected text immediately.
 */
function selectRange(range: SelectionRange): void {
  if (!view) return
  const selection = EditorSelection.range(range.from, range.to)
  view.dispatch({
    selection,
    effects: [
      EditorView.scrollIntoView(selection.main, { y: 'center' }),
      setNavigationHighlight.of(Decoration.set([navigationHighlightMark.range(range.from, range.to)])),
    ],
  })
  view.focus()
}

defineExpose({ selectRange })

onMounted(() => {
  if (!host.value) return
  view = new EditorView({
    parent: host.value,
    state: EditorState.create({
      doc: props.modelValue,
      extensions: [
        basicSetup,
        editorTheme,
        navigationHighlightField,
        EditorView.updateListener.of((update) => {
          if (update.docChanged) emit('update:modelValue', update.state.doc.toString())
        }),
      ],
    }),
  })
})

onBeforeUnmount(() => {
  view?.destroy()
  view = null
})
</script>

<template>
  <div ref="host" class="source-editor" />
</template>

<style scoped>
.source-editor {
  height: 100%;
  overflow: auto;
  text-align: left;
}

.source-editor :deep(.cm-editor) {
  height: 100%;
  font-size: 0.9rem;
}

.source-editor :deep(.cm-editor.cm-focused) {
  outline: none;
}

/* Source Navigation highlight mark (stays visible after the editor loses focus). */
.source-editor :deep(.cm-source-navigation-highlight) {
  background-color: rgba(126, 226, 168, 0.32);
  border-radius: 2px;
}
</style>
