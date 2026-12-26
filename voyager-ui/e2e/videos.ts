import { execFileSync } from 'node:child_process'
import { existsSync, ftruncateSync, mkdirSync, openSync, closeSync, renameSync } from 'node:fs'
import { resolve } from 'node:path'
import { expect, type Locator, type Page } from '@playwright/test'

/** Video dùng cho test: tạo bằng ffmpeg của máy một lần rồi dùng lại (ảnh Docker có các trình
 *  duyệt khác không có ffmpeg như vậy). */
const FOLDER = resolve(process.env.E2E_CLIPS ?? 'node_modules/.cache/voyager-clips')

function made(name: string, make: (path: string) => void) {
  const path = `${FOLDER}/${name}`
  if (!existsSync(path)) {
    mkdirSync(FOLDER, { recursive: true })
    const part = `${FOLDER}/part-${process.pid}-${name}`
    make(part)
    renameSync(part, path)
  }
  return path
}

/** Có nhiễu để file đủ lớn: trình duyệt không tải luôn cả video 180 giây. Có tiếng. */
export function clip(seconds: number, width: number, height: number) {
  return made(`${width}x${height}-${seconds}.mp4`, (path) =>
    execFileSync('ffmpeg', [
      ...['-v', 'error', '-y'],
      ...['-f', 'lavfi', '-i', `testsrc2=size=${width}x${height}:rate=30`],
      ...['-f', 'lavfi', '-i', 'sine=frequency=440:sample_rate=48000'],
      ...['-t', String(seconds), '-vf', 'noise=alls=12:allf=t', '-pix_fmt', 'yuv420p'],
      ...['-c:v', 'libx264', '-preset', 'veryfast', '-b:v', '3M', '-maxrate', '3M'],
      ...['-bufsize', '6M', '-c:a', 'aac', '-movflags', '+faststart', path],
    ]),
  )
}

/** File thưa 101 MB: chỉ có cỡ, không bao giờ được đọc. */
export function tooHeavy() {
  return made('qua-nang.mp4', (path) => {
    const file = openSync(path, 'w')
    ftruncateSync(file, 101 * 1024 * 1024)
    closeSync(file)
  })
}

export const videoTray = (page: Page) => page.getByRole('group', { name: 'Video sắp gửi' })
export const playButton = (page: Page) => page.getByRole('button', { name: /^Phát video/ })

export async function sendVideo(page: Page, path: string) {
  await page.locator('input[type="file"]').setInputFiles(path)
  await page.getByRole('button', { name: 'Gửi' }).click()
  await expect(videoTray(page)).toHaveCount(0)
  await expect(page.getByRole('progressbar', { name: 'Tải video lên' })).toHaveCount(0, {
    timeout: 120_000,
  })
}

/** Chờ tới khi hình chạy quá giây `past`. */
export async function moving(player: Locator, past: number) {
  await expect
    .poll(() => player.evaluate((it: HTMLVideoElement) => (it.seeking ? 0 : it.currentTime)), {
      intervals: [50],
      timeout: 15_000,
    })
    .toBeGreaterThan(past)
}
