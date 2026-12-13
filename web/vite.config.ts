import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

export default defineConfig({
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['logo.png'],
      manifest: {
        name: 'ImhotepOpenBoard',
        short_name: 'OpenBoard',
        description:
          'Offline-first personal tasks and Kanban project board with end-to-end encrypted GitHub sync.',
        theme_color: '#0D0E11',
        background_color: '#0D0E11',
        display: 'standalone',
        start_url: '/',
        icons: [
          {
            src: 'logo.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'any maskable',
          },
        ],
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,ico,png,svg,wasm}'],
        maximumFileSizeToCacheInBytes: 5 * 1024 * 1024,
      },
    }),
  ],
  optimizeDeps: {
    exclude: ['./src/wasm/openboard_sync_wasm.js'],
  },
  server: {
    port: 5173,
    fs: {
      allow: ['..'],
    },
  },
});
