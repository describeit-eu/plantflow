// Vitest configuration for the pure, framework-free modules in app/lib
// (ticket #86, spec #81). jsdom environment: the Source Navigator parses SVG
// with DOMParser and the specs sanitise fixtures with DOMPurify, both of which
// need a DOM. Only pure-module unit tests live here — no component or
// end-to-end tests (see AGENTS.md).
import { defineConfig } from 'vitest/config'

export default defineConfig({
  test: {
    environment: 'jsdom',
    include: ['test/**/*.spec.ts'],
    // Coverage (ticket #86): on-demand only via `npm run test:coverage`
    // (`vitest run --coverage`, exposed as :ui:testCoverage) — plain
    // `vitest run` stays the :ui:check gate. Reports the pure app/lib modules.
    coverage: {
      provider: 'v8',
      include: ['app/lib/**/*.ts'],
      reporter: ['text', 'json'],
    },
  },
})
