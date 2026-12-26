import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { VisibilityPicker } from '@/pages/Profile/VisibilityPicker'

vi.mock('@/services/userService', () => ({ userService: { changeVisibility: vi.fn() } }))

describe('VisibilityPicker', () => {
  afterEach(cleanup)

  it('reminds that published posts keep their own level', () => {
    render(<VisibilityPicker profile={{ visibility: 'MEMBERS' } as never} onChange={vi.fn()} />)

    expect(screen.getByText('Bài viết đã đăng giữ nguyên mức xem của từng bài.')).toBeTruthy()
  })
})
