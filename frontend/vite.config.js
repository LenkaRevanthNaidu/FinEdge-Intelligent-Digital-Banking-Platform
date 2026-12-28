import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// The browser only ever talks to the website's own address. Vite passes /api on to Spring Boot,
// so no CORS setup is needed and the refresh cookie counts as same-site.
const proxy = { '/api': { target: process.env.BACKEND_URL ?? 'http://localhost:8080' } }

export default defineConfig({
  plugins: [react()],
  server: { port: 5173, strictPort: true, proxy },
  preview: { port: 5173, strictPort: true, proxy },
  test: { environment: 'jsdom', restoreMocks: true, unstubGlobals: true },
})
