import { defineConfig } from 'vitest/config';

export default defineConfig({
  // Relative base ensures static assets resolve cleanly when served from Quarkus META-INF/resources (ARCH-02).
  base: './',
  build: {
    outDir: 'dist',
    emptyOutDir: true,
  },
  server: {
    port: 5173,
    proxy: {
      // Provisional local dev proxy path to be aligned with backend REST endpoints.
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'happy-dom',
    include: ['tests/**/*.test.ts'],
  },
});
