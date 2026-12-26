import { expect, type APIRequestContext } from '@playwright/test'

/** Lệnh nội bộ của place-service; e2e gọi thẳng cổng 8084 vì gateway không có route /internal. */
export const INTERNAL = 'http://127.0.0.1:8084/internal'

/** Token của lần `npm run e2e:stack`; ngắn hơn 32 ký tự nghĩa là stack không bật bằng script đó. */
export function ingestToken(): string {
  return process.env.INGEST_ADMIN_TOKEN ?? ''
}

/** Nạp fixture OSM cho Đà Nẵng và chờ run xong (place-ingest TC-030, place-coverage TC-014). */
export async function ingestFixture(request: APIRequestContext, token: string) {
  const headers = { 'X-Internal-Token': token }
  const started = await request.post(`${INTERNAL}/ingest-runs`, {
    headers,
    data: { province: 'DA_NANG' },
  })
  // 409: một run trước còn đang chạy; theo dõi run đó.
  expect([202, 409]).toContain(started.status())
  const body = await started.json()
  const runId: string = started.status() === 202 ? body.id : body.activeRunId

  let run: { status: string; error: string | null } = { status: 'PENDING', error: null }
  await expect
    .poll(
      async () => {
        run = await (await request.get(`${INTERNAL}/ingest-runs/${runId}`, { headers })).json()
        return run.status
      },
      { timeout: 60_000, intervals: [1_000] },
    )
    .toMatch(/SUCCEEDED|FAILED/)
  expect(run.error).toBeNull()
  expect(run.status).toBe('SUCCEEDED')
}
