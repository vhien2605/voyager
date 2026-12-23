import { expect, it } from 'vitest'
import { timeAgo } from '@/utils/timeAgo'

const now = Date.parse('2026-12-23T12:00:00Z')

it.each([
  ['2026-12-23T11:59:30Z', 'Vừa xong'],
  ['2026-12-23T12:00:05Z', 'Vừa xong'],
  ['2026-12-23T11:55:00Z', '5 phút trước'],
  ['2026-12-23T09:00:00Z', '3 giờ trước'],
  ['2026-12-22T11:00:00Z', 'Hôm qua'],
  ['2026-12-02T12:00:00Z', '3 tuần trước'],
])('%s is %s', (at, text) => {
  expect(timeAgo(at, now).toLowerCase()).toBe(text.toLowerCase())
})
