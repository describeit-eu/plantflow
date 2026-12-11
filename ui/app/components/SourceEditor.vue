<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'
import { basicSetup } from 'codemirror'
import { applyGhostTexts, applySourceNavigation, ghostTextField, navigationHighlightField } from '../lib/editorNavigation'
import type { LineGhostText } from '../lib/ghostText'
import type { SelectionRange } from '../lib/sourceNavigator'

const props = withDefaults(defineProps<{ modelValue: string; ghostTexts?: ReadonlyMap<number, LineGhostText> }>(), {
  ghostTexts: () => new Map(),
})
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const host = ref<HTMLElement | null>(null)
let view: EditorView | null = null

const editorTheme = EditorView.theme(
  {
    '&': { backgroundColor: '#10241a', color: '#e8f5ee' },
    '.cm-content': { caretColor: '#7ee2a8' },
    '.cm-gutters': { backgroundColor: '#10241a', color: '#5f8a74', border: 'none' },
  },
  { dark: true },
)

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
        ghostTextField,
        EditorView.updateListener.of((update) => {
          if (update.docChanged) emit('update:modelValue', update.state.doc.toString())
        }),
      ],
    }),
  })
  applyGhostTexts(view, props.ghostTexts)
})

watch(
  () => props.modelValue,
  (value) => {
    if (view && value !== view.state.doc.toString()) {
      view.dispatch({ changes: { from: 0, to: view.state.doc.length, insert: value } })
    }
  },
)

watch(
  () => props.ghostTexts,
  (ghosts) => {
    if (view) applyGhostTexts(view, ghosts)
  },
)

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

.source-editor :deep(.cm-source-navigation-highlight) {
  background-color: rgba(126, 226, 168, 0.32);
  border-radius: 2px;
}

.source-editor :deep(.cm-explanation-ghost) {
  margin-left: 1ch;
  color: #344b3f;
  font-style: normal;
  font-family: ui-monospace, 'Cascadia Mono', Menlo, monospace;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: clip;
  cursor: default;
}

.source-editor :deep(.cm-explanation-ghost:hover) {
  color: #b9d9c6;
  cursor: pointer;
}
</style>
