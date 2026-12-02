<script setup lang="ts">
// CodeMirror 6 source editor for plain PlantUML text (no syntax highlighting).
// The parent page mounts this component client-only via <ClientOnly>, because
// CodeMirror needs a DOM — during SSR nothing is rendered here.
// Exposes selectRange for Source Navigation (ticket #86, spec #81): the
// /editor page calls it with the range the Source Navigator module resolved
// from a clicked Preview Label; the CodeMirror dispatch itself lives in
// app/lib/editorNavigation.ts (covered by test/editorNavigation.spec.ts).
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'
import { basicSetup } from 'codemirror'
import { applySourceNavigation, navigationHighlightField } from '../lib/editorNavigation'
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

/**
 * Source Navigation: selects `range` in the editor, scrolls it into view, adds
 * the highlight mark over the same range and focuses the editor, so the user
 * can start typing at the selected text immediately.
 */
function selectRange(range: SelectionRange): void {
  if (!view) return
  applySourceNavigation(view, range)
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
