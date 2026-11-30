<script setup lang="ts">
// CodeMirror 6 source editor for plain PlantUML text (no syntax highlighting).
// The parent page mounts this component client-only via <ClientOnly>, because
// CodeMirror needs a DOM — during SSR nothing is rendered here.
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'
import { basicSetup } from 'codemirror'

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

onMounted(() => {
  if (!host.value) return
  view = new EditorView({
    parent: host.value,
    state: EditorState.create({
      doc: props.modelValue,
      extensions: [
        basicSetup,
        editorTheme,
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
</style>
