/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: false,
    css: true,
    setupFiles: ['src/test-setup.ts'],
    // The default "threads" pool (worker_threads) leaves setupFiles running
    // before Vitest's own per-file collector state is ready on this Node/Vite
    // combination, so a top-level afterEach throws "failed to find the
    // current suite". "vmThreads" isolates per file with vm contexts instead
    // of worker threads and doesn't hit it; see docs/PROGRESS.md Phase 03.
    pool: 'vmThreads',
  },
})
