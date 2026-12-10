// HTTP smoke test of the ui production server (ui/.output/server/index.mjs).
// Started by the Gradle task :ui:smokeTest with the Gradle-managed Node.js.
//
// It boots the production server on a test port and checks:
//   - GET /         -> 200, placeholder card with the "Open editor" link
//   - GET /editor   -> 200, SSR page shell with the Diagram and Petri Net preview tabs
//   - POST /api/diagram/render, /api/diagram/explain, /api/petrinet/render
//     -> 503 with a distinguishable body while no Render Server
//     (`plantflow serve`) is running
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'

const port = Number(process.env.SMOKE_PORT ?? '3457')
const host = '127.0.0.1'
const base = `http://${host}:${port}`

const server = spawn(process.execPath, ['.output/server/index.mjs'], {
  env: { ...process.env, HOST: host, PORT: String(port), NITRO_PORT: String(port) },
  stdio: ['ignore', 'pipe', 'pipe'],
})
let serverLog = ''
server.stdout.on('data', (chunk) => { serverLog += chunk })
server.stderr.on('data', (chunk) => { serverLog += chunk })

function fail(message) {
  console.error(`SMOKE TEST FAILED: ${message}`)
  if (serverLog) console.error(`--- server log ---\n${serverLog}`)
  server.kill('SIGTERM')
  process.exit(1)
}

async function waitForServer() {
  const deadline = Date.now() + 30_000
  while (Date.now() < deadline) {
    if (server.exitCode !== null) fail(`production server exited early with code ${server.exitCode}`)
    try {
      const res = await fetch(`${base}/`)
      if (res.status > 0) return
    } catch {
      // not listening yet
    }
    await delay(200)
  }
  fail(`production server did not start on ${base}`)
}

// One GET per path; every marker must appear in the body.
async function checkPage(path, markers) {
  const res = await fetch(base + path)
  const body = await res.text()
  if (res.status !== 200) fail(`GET ${path} -> HTTP ${res.status}, expected 200`)
  for (const marker of markers) {
    if (!body.includes(marker)) fail(`GET ${path} -> 200 but the body lacks "${marker}"`)
  }
  console.log(`ok: GET ${path} -> 200 (contains ${markers.map((m) => `"${m}"`).join(', ')})`)
}

// With no Render Server running, each same-origin proxy must answer 503 with a
// distinguishable error body (the page shows the "Render Server unavailable").
const PROXY_PATHS = ['/api/diagram/render', '/api/diagram/explain', '/api/petrinet/render']

async function checkProxyUnavailable(path) {
  const res = await fetch(`${base}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ source: '@startuml\nstart\nend\n@enduml' }),
  })
  const body = await res.text()
  if (res.status !== 503) {
    fail(`POST ${path} -> HTTP ${res.status}, expected 503 while the Render Server is down (body: ${body})`)
  }
  if (!/unavailable/i.test(body)) {
    fail(`POST ${path} -> 503 but the body is not distinguishable: ${body}`)
  }
  console.log(`ok: POST ${path} -> 503 (Render Server unavailable)`)
}

await waitForServer()
await checkPage('/', ['PlantFlow', 'Open editor'])
await checkPage('/editor', ['Diagram', 'Petri Net'])
for (const path of PROXY_PATHS) {
  await checkProxyUnavailable(path)
}

server.kill('SIGTERM')
console.log('SMOKE TEST PASSED')
process.exit(0)
