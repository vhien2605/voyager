import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AvatarPicker } from '@/pages/Profile/AvatarPicker'
import { userService } from '@/services/userService'
import type { Avatar, UserProfile } from '@/types/api'

vi.mock('@/services/userService', () => ({
  userService: { getMe: vi.fn(), uploadAvatar: vi.fn() },
}))

const users = vi.mocked(userService)
const none: Avatar = { status: 'NONE', url512: null, url128: null, error: null }
const processing: Avatar = { ...none, status: 'PROCESSING' }
const ready: Avatar = { ...none, status: 'READY', url128: 'http://cdn/a/128.jpg' }

function profile(avatar: Avatar) {
  return { displayName: 'Nguyen An', avatar } as UserProfile
}

function Harness({ initial }: { initial: Avatar }) {
  const [value, setValue] = useState(profile(initial))
  return <AvatarPicker profile={value} onChange={setValue} pollMs={5} />
}

function choose(type: string, size = 10) {
  const file = new File([new Uint8Array(size)], 'a', { type })
  fireEvent.change(screen.getByLabelText('Đổi ảnh đại diện'), { target: { files: [file] } })
  return file
}

describe('AvatarPicker', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('uploads the file and waits until the new picture is ready', async () => {
    users.uploadAvatar.mockResolvedValue(processing)
    users.getMe.mockResolvedValueOnce(profile(processing)).mockResolvedValue(profile(ready))
    render(<Harness initial={none} />)

    const file = choose('image/png')

    expect(await screen.findByText('Đang xử lý ảnh…')).toBeTruthy()
    await waitFor(() =>
      expect(screen.getByRole('img', { name: 'Ảnh đại diện' }).getAttribute('src')).toBe(
        ready.url128,
      ),
    )
    expect(users.uploadAvatar).toHaveBeenCalledWith(file)
    expect(screen.queryByText('Đang xử lý ảnh…')).toBeNull()
  })

  it.each([
    ['image/gif', 10, 'Chỉ nhận ảnh JPG, PNG hoặc WebP.'],
    ['image/jpeg', 5_242_881, 'Ảnh tối đa 5 MB.'],
  ])('refuses %s of %i bytes without calling the server', async (type, size, message) => {
    render(<Harness initial={none} />)

    choose(type, size)

    expect((await screen.findByRole('alert')).textContent).toBe(message)
    expect(users.uploadAvatar).not.toHaveBeenCalled()
  })

  it('says so when the upload fails', async () => {
    users.uploadAvatar.mockRejectedValue(new Error('503'))
    render(<Harness initial={ready} />)

    choose('image/jpeg')

    expect((await screen.findByRole('alert')).textContent).toBe(
      'Chưa tải được ảnh. Vui lòng thử lại.',
    )
    expect(screen.getByRole('img', { name: 'Ảnh đại diện' })).toBeTruthy()
  })

  it('keeps the old picture and explains when processing failed', async () => {
    users.uploadAvatar.mockResolvedValue(processing)
    users.getMe.mockResolvedValue(profile({ ...ready, status: 'FAILED', error: 'INVALID_IMAGE' }))
    render(<Harness initial={ready} />)

    choose('image/jpeg')

    expect((await screen.findByRole('alert')).textContent).toContain('không dùng được')
    expect(screen.getByRole('img', { name: 'Ảnh đại diện' })).toBeTruthy()
  })

  it('invites another try after a temporary processing failure and accepts it', async () => {
    users.uploadAvatar.mockResolvedValue(processing)
    users.getMe.mockResolvedValue(profile(ready))
    render(<Harness initial={{ ...ready, status: 'FAILED', error: 'PROCESSING_FAILED' }} />)

    expect(screen.getByRole('alert').textContent).toBe(
      'Chưa xử lý được ảnh do lỗi tạm thời. Vui lòng tải ảnh lên lại.',
    )
    const input = screen.getByLabelText('Đổi ảnh đại diện') as HTMLInputElement
    expect(input.disabled).toBe(false)
    const file = choose('image/png')

    await waitFor(() => expect(users.getMe).toHaveBeenCalled())
    expect(users.uploadAvatar).toHaveBeenCalledWith(file)
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })

  it('offers the large file for dense screens', () => {
    render(<Harness initial={{ ...ready, url512: 'http://cdn/a/512.jpg' }} />)

    const image = screen.getByRole('img', { name: 'Ảnh đại diện' })
    expect(image.getAttribute('srcset')).toBe(`${ready.url128} 128w, http://cdn/a/512.jpg 512w`)
    expect(image.getAttribute('sizes')).toContain('4 * clamp(')
  })

  it('gives up waiting after a while', async () => {
    users.getMe.mockResolvedValue(profile(processing))
    render(<AvatarPicker profile={profile(processing)} onChange={() => {}} pollMs={1} />)

    expect(await screen.findByText(/Ảnh đang được xử lý lâu hơn/)).toBeTruthy()
  })
})
