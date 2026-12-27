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
      // Mã mới từ TASK-002; khung sẵn có được đo khi sửa tới.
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
        'src/components/chat/**',
        'src/pages/Messages/**',
        'src/hooks/useChat.ts',
        'src/hooks/useChatStore.ts',
        'src/components/common/ShortNotice.tsx',
        'src/utils/chat.ts',
        'src/components/common/ConfirmDialog.tsx',
        'src/components/post/**',
        'src/hooks/useComments.ts',
        'src/hooks/usePostList.ts',
        'src/hooks/useReaction.ts',
        'src/pages/Post/**',
        'src/pages/Trips/**',
        'src/pages/TripDetail/**',
        'src/components/trip/**',
        'src/constants/trips.ts',
        'src/utils/tripFormat.ts',
      ],
      thresholds: { lines: 90 },
    },
  },
})
