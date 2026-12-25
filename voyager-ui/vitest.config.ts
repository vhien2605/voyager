import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    coverage: {
      provider: 'v8',
      // Mã mới của TASK-002; khung sẵn có được đo khi sửa tới.
      include: [
        'src/services/**',
        'src/contexts/**',
        'src/routes/RequireAuth.tsx',
        'src/pages/Profile/**',
        'src/pages/Preferences/**',
        'src/pages/AiConsent/**',
        'src/pages/Activity/**',
        'src/pages/AdminUsers/**',
        'src/utils/roles.ts',
        'src/hooks/useRoleLevel.ts',
        'src/pages/AuthCallback/**',
        'src/components/layout/**',
        'src/pages/PlaceDetail/**',
        'src/pages/Explore/**',
        'src/components/place/**',
        'src/constants/places.ts',
        'src/utils/license.ts',
      ],
      thresholds: { lines: 90 },
    },
  },
})
