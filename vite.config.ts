import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// Forward /api/* to the Java Controller so the browser talks to a single origin (no CORS setup needed).
// Set the NOMA_API environment variable if the Java server runs on another address.
const proxy = { '/api': { target: process.env.NOMA_API || 'http://127.0.0.1:8080', changeOrigin: false } }

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { proxy },
  preview: { proxy },
})
