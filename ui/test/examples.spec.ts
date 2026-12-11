import { describe, expect, it } from 'vitest'
import { formatExampleName, listExampleDiagrams } from '../app/lib/examples'

describe('listExampleDiagrams', () => {
  it('lists the copied core puml examples sorted by file name', () => {
    const examples = listExampleDiagrams()
    expect(examples.length).toBeGreaterThan(0)
    const names = examples.map((e) => e.name)
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b)))
    for (const name of names) expect(name.endsWith('.puml')).toBe(true)
  })

  it('embeds each example as raw PlantUML source', () => {
    for (const example of listExampleDiagrams()) {
      expect(example.source).toContain('@startuml')
      expect(example.source).toContain('@enduml')
    }
  })

  it('shows a human-readable label instead of the file name', () => {
    const byName = new Map(listExampleDiagrams().map((e) => [e.name, e.label]))
    expect(byName.get('batchProcessing.puml')).toBe('Batch Processing')
    expect(byName.get('crud.puml')).toBe('Crud')
    expect(byName.get('forkEndFork.puml')).toBe('Fork End Fork')
    expect(byName.get('ifEqualsThenEndif.puml')).toBe('If Equals Then Endif')
  })
})

describe('formatExampleName', () => {
  it('strips the .puml extension and splits camelCase into capitalized words', () => {
    expect(formatExampleName('whileInfinite.puml')).toBe('While Infinite')
    expect(formatExampleName('sequence.puml')).toBe('Sequence')
    expect(formatExampleName('switchCaseEndswitch.puml')).toBe('Switch Case Endswitch')
  })
})
