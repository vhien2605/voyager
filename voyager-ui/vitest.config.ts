import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['./vitest.setup.ts'],
    // Mặc định chạy gần bằng số luồng CPU: các worker tranh nhau, test dài nhất vượt 5 giây.
    maxWorkers: 4,
    coverage: {
      provider: 'v8',
      // Đo mọi file, để thư mục mới không lọt khỏi ngưỡng; chỉ bỏ điểm khởi động và test.
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/main.tsx', 'src/**/*.test.{ts,tsx}', 'src/**/test*.{ts,tsx}'],
      thresholds: { lines: 90 },
    },
  },
})
