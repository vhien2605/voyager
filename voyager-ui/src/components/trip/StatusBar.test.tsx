import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { StatusBar } from '@/components/trip/StatusBar'
import type { TripStatus } from '@/types/trip'

const buttons = () => screen.queryAllByRole('button').map((b) => b.textContent)

/** Nút chuyển trạng thái theo bảng của mục 6 (FR-005); chỉ OWNER thấy. */
describe('StatusBar', () => {
  afterEach(cleanup)

  it.each<[TripStatus, string[]]>([
    ['DRAFT', ['Lên kế hoạch', 'Huỷ chuyến đi']],
    ['PLANNING', ['Về nháp', 'Xác nhận', 'Huỷ chuyến đi']],
    ['CONFIRMED', ['Lên kế hoạch lại', 'Huỷ chuyến đi']],
    ['IN_PROGRESS', ['Huỷ chuyến đi']],
    ['COMPLETED', []],
    ['CANCELLED', []],
  ])('offers the owner the moves out of %s', (status, labels) => {
    render(<StatusBar status={status} canChange onMove={vi.fn()} onCancel={vi.fn()} />)
    expect(buttons()).toEqual(labels)
  })

  it('shows only the label to other members', () => {
    render(<StatusBar status="PLANNING" canChange={false} onMove={vi.fn()} onCancel={vi.fn()} />)
    expect(screen.getByRole('status', { name: 'Trạng thái' }).textContent).toContain(
      'Đang lên kế hoạch',
    )
    expect(buttons()).toEqual([])
  })

  it('moves directly but asks before cancelling', () => {
    const onMove = vi.fn()
    const onCancel = vi.fn()
    render(<StatusBar status="PLANNING" canChange onMove={onMove} onCancel={onCancel} />)

    fireEvent.click(screen.getByRole('button', { name: 'Xác nhận' }))
    fireEvent.click(screen.getByRole('button', { name: 'Về nháp' }))
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ chuyến đi' }))

    expect(onMove.mock.calls).toEqual([['CONFIRMED'], ['DRAFT']])
    expect(onCancel).toHaveBeenCalledTimes(1)
  })

  it('disables the buttons while a move is running', () => {
    render(<StatusBar status="DRAFT" canChange busy onMove={vi.fn()} onCancel={vi.fn()} />)
    expect(screen.getByRole('button', { name: 'Lên kế hoạch' })).toHaveProperty('disabled', true)
  })
})
