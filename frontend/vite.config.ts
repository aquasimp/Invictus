import { fileURLToPath, URL } from 'node:url';
import tailwindcss from '@tailwindcss/vite';
import { defineConfig } from 'vite';

export default defineConfig({
  base: '/invictus-ui/',
  plugins: [tailwindcss()],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  build: {
    target: 'es2022',
    outDir: '../target/classes/static/invictus-ui',
    emptyOutDir: true,
    rollupOptions: {
      input: { controls: 'src/controls.tsx' },
      output: {
        entryFileNames: 'controls.js',
        assetFileNames: asset => {
          if (asset.names.includes('controls.css')) return 'controls.css';
          // The form templates load selector styles before the lazy selector is mounted.
          if (asset.names.includes('astryx-selector-option.css')) return 'selector.css';
          return 'assets/[name]-[hash][extname]';
        },
      },
      onwarn(warning, warn) {
        if (warning.code !== 'MODULE_LEVEL_DIRECTIVE' || !warning.message.includes('"use client"')) warn(warning);
      },
    },
  },
});
