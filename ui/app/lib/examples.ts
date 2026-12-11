/// <reference types="vite/client" />

export interface ExampleDiagram {
  name: string
  label: string
  source: string
}

const modules = import.meta.glob('../examples/*.puml', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>

export function formatExampleName(fileName: string): string {
  const base = fileName.replace(/\.puml$/, '')
  const spaced = base.replace(/([a-z0-9])([A-Z])/g, '$1 $2')
  return spaced.charAt(0).toUpperCase() + spaced.slice(1)
}

export function listExampleDiagrams(): ExampleDiagram[] {
  return Object.entries(modules)
    .map(([path, source]) => {
      const name = path.slice(path.lastIndexOf('/') + 1)
      return { name, label: formatExampleName(name), source }
    })
    .sort((a, b) => a.name.localeCompare(b.name))
}
