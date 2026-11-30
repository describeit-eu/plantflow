<script setup lang="ts">
const title: string = 'PlantFlow'
const tagline: string = 'The PlantFlow web UI is a placeholder — the workflow engine UI is coming soon.'
</script>

<template>
  <main class="page">
    <section class="card">
      <h1 class="brand">{{ title }}</h1>
      <p class="tagline">{{ tagline }}</p>
    </section>
  </main>
</template>

<style scoped>
.page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0;
  font-family: 'Segoe UI', system-ui, -apple-system, sans-serif;
  background: #0f2a1d;
  color: #e8f5ee;
}

.card {
  text-align: center;
  padding: 3rem 4rem;
  border: 1px solid #2e7d5b;
  border-radius: 12px;
  background: #143723;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.35);
}

.brand {
  margin: 0 0 0.75rem;
  font-size: 2.5rem;
  letter-spacing: 0.04em;
  color: #7ee2a8;
}

.tagline {
  margin: 0;
  font-size: 1rem;
  color: #b9d9c6;
}
</style>
