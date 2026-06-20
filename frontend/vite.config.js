import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue()],
  build: {
    rolldownOptions: {
      output: {
        codeSplitting: {
          groups: [
            {
              name: 'echarts-vendor',
              test: /node_modules[\\/].*echarts/,
              maxSize: 450000,
              priority: 30
            },
            {
              name: 'element-plus-vendor',
              test: /node_modules[\\/].*(element-plus|@element-plus)/,
              maxSize: 450000,
              priority: 20
            },
            {
              name: 'vue-vendor',
              test: /node_modules[\\/].*(vue|@vue|vue-router|pinia)/,
              maxSize: 450000,
              priority: 10
            }
          ]
        }
      }
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  }
})
