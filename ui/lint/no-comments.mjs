import { readFileSync, writeFileSync, readdirSync, statSync } from 'node:fs'
import { join, relative, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const uiRoot = join(dirname(fileURLToPath(import.meta.url)), '..')
const baselinePath = join(uiRoot, 'lint', 'no-comments-baseline.json')
const scopeDirs = ['app', 'server', 'test']
const scopeFiles = ['nuxt.config.ts', 'vitest.config.ts']
const extensions = new Set(['.ts', '.vue'])

function collectFiles() {
  const files = []
  const walk = (dir) => {
    for (const entry of readdirSync(dir)) {
      const full = join(dir, entry)
      if (statSync(full).isDirectory()) walk(full)
      else if (extensions.has(full.slice(full.lastIndexOf('.')))) files.push(full)
    }
  }
  for (const dir of scopeDirs) walk(join(uiRoot, dir))
  for (const file of scopeFiles) files.push(join(uiRoot, file))
  return files
}

function countCommentLines(src) {
  const commentLines = new Set()
  let i = 0
  const n = src.length
  let line = 1
  let lineHasCode = false
  let lineHasComment = false
  let inBlockComment = false
  const flush = () => {
    if ((lineHasComment || inBlockComment) && !lineHasCode) commentLines.add(line)
    lineHasCode = false
    lineHasComment = false
  }
  while (i < n) {
    const c = src[i]
    const next = i + 1 < n ? src[i + 1] : ''
    if (c === '\n') {
      flush()
      line++
      i++
      continue
    }
    if (c === '/' && next === '/' && src.slice(i, i + 3) !== '///') {
      lineHasComment = true
      while (i < n && src[i] !== '\n') i++
      continue
    }
    if (c === '/' && next === '*') {
      lineHasComment = true
      inBlockComment = true
      i += 2
      while (i < n && !(src[i] === '*' && src[i + 1] === '/')) {
        if (src[i] === '\n') {
          flush()
          line++
        }
        i++
      }
      i += 2
      inBlockComment = false
      continue
    }
    if (c === "'" || c === '"' || c === '`') {
      const quote = c
      i++
      while (i < n && src[i] !== quote) {
        if (src[i] === '\\') {
          i += 2
          continue
        }
        if (src[i] === '\n') {
          flush()
          line++
        }
        i++
      }
      i++
      lineHasCode = true
      continue
    }
    if (c !== ' ' && c !== '\t' && c !== '\r') lineHasCode = true
    i++
  }
  flush()
  return commentLines.size
}

const update = process.argv.includes('--update')
const counts = {}
for (const file of collectFiles()) {
  const rel = relative(uiRoot, file)
  counts[rel] = countCommentLines(readFileSync(file, 'utf8'))
}

if (update) {
  const sorted = Object.fromEntries(Object.entries(counts).sort(([a], [b]) => a.localeCompare(b)))
  writeFileSync(baselinePath, JSON.stringify(sorted, null, 2) + '\n')
  console.log(`no-comments baseline updated: ${baselinePath}`)
  process.exit(0)
}

const baseline = JSON.parse(readFileSync(baselinePath, 'utf8'))
const violations = []
for (const [file, count] of Object.entries(counts)) {
  const allowed = baseline[file] ?? 0
  if (count > allowed) violations.push(`  ${file}: ${count} comment line(s), baseline allows ${allowed}`)
}
for (const file of Object.keys(baseline)) {
  if (!(file in counts)) violations.push(`  ${file}: baseline entry for a file no longer in scope`)
}
if (violations.length > 0) {
  console.error('no-comments: comment lines exceed the ratchet baseline:')
  for (const v of violations) console.error(v)
  console.error('Comments are banned in ui sources. If a comment is a decision record, record it in AGENTS.md or an ADR instead.')
  console.error('If lines were legitimately removed, lower the baseline: npm run lint:update')
  process.exit(1)
}
const total = Object.values(counts).reduce((a, b) => a + b, 0)
console.log(`no-comments: OK (${total} comment line(s) within baseline across ${Object.keys(counts).length} files)`)
