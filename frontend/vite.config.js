import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// `npm run dev` talks to the services in one of two ways:
//   - the whole system runs in Docker (docker compose up): send every /api call to the API gateway   (default)
//   - you run services from your IDE: VITE_DIRECT=true npm run dev  -> the same routing table as the gateway,
//     straight to each service's port (gateway/default.conf.template is the source of truth).
const GATEWAY = process.env.VITE_GATEWAY ?? 'http://localhost:3000'
const DIRECT = {
  '/api/v1/auth': 8081, '/api/v1/users': 8081,
  '/api/v1/admin/catalog': 8082, '/api/v1/cities': 8082, '/api/v1/movies': 8082, '/api/v1/venues': 8082, '/api/v1/shows': 8082,
  '/api/v1/admin/bookings': 8083, '/api/v1/bookings': 8083, '/api/v1/seat-maps': 8083, '/api/v1/offers': 8083,
  '/api/v1/payments': 8084, '/api/v1/webhooks': 8084,
  '/api/v1/notifications': 8085,
  '/api/v1/admin/ai': 8086, '/api/v1/assistant': 8086, '/api/v1/mcp': 8086,
}
const proxy = process.env.VITE_DIRECT === 'true'
  ? Object.fromEntries(Object.entries(DIRECT).map(([path, port]) => [path, `http://localhost:${port}`]))
  : { '/api': GATEWAY, '/swagger': GATEWAY }

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { port: 5173, proxy },
  test: {
    environment: 'jsdom',
    globals: true,
  },
})
