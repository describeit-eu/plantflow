import { defineConfig } from 'vitest/config'

export default defineConfig({
  test: {
    environment: 'jsdom',
    include: ['test/**/*.spec.ts'],
    coverage: {
      provider: 'v8',
      include: ['app/lib/**/*.ts'],
      reporter: ['text', 'json'],
    },
  },
})
