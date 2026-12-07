import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

declare const process: { env: Record<string, string | undefined> };
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': backend,
      '/uploads': backend,
      '/gateway': backend,
      '/actuator': backend,
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
    target: ['chrome90', 'firefox88', 'safari14', 'edge90'],
    cssTarget: ['chrome90', 'firefox88', 'safari14', 'edge90'],
  },
});
