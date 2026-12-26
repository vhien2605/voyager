import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BlockMenu } from '@/components/social/BlockMenu'
import { forgetKeptLists } from '@/hooks/usePostList'
import { socialService } from '@/services/socialService'

vi.mock('@/hooks/usePostList', () => ({ forgetKeptLists: vi.fn() }))
vi.mock('@/services/socialService', () => ({ socialService: { block: vi.fn() } }))
const block = vi.mocked(socialService.block)
const done = vi.fn()
const openConfirm = () => {
  render(<BlockMenu userId="7" displayName="Bình" onBlocked={done} />)
  fireEvent.click(screen.getByRole('button', { name: 'Tuỳ chọn khác' }))
  fireEvent.click(screen.getByRole('button', { name: 'Chặn' }))
}

describe('BlockMenu', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('blocks only after the consequences are confirmed', async () => {
    block.mockResolvedValue()
    openConfirm()
    expect(screen.getByText('Chặn Bình?')).toBeTruthy()
    expect(block).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Chặn' }))

    await waitFor(() => expect(done).toHaveBeenCalled())
    expect(block).toHaveBeenCalledWith('7')
    expect(forgetKeptLists).toHaveBeenCalled()
  })

  it('closes with Escape without blocking', () => {
    openConfirm()
    fireEvent.keyDown(screen.getByText('Chặn Bình?'), { key: 'Escape' })

    expect(screen.queryByText('Chặn Bình?')).toBeNull()
    expect(block).not.toHaveBeenCalled()
  })

  it('stays open and says so when it fails', async () => {
    block.mockRejectedValue({ status: 500 })
    openConfirm()
    fireEvent.click(screen.getByRole('button', { name: 'Chặn' }))

    expect(await screen.findByRole('alert')).toBeTruthy()
    expect(done).not.toHaveBeenCalled()
  })

  const trigger = () => screen.getByRole('button', { name: 'Tuỳ chọn khác' })

  it.each(['Escape', 'Để sau'])('returns focus to the menu button after %s', (how) => {
    openConfirm()
    if (how === 'Escape') fireEvent.keyDown(screen.getByText('Chặn Bình?'), { key: 'Escape' })
    else fireEvent.click(screen.getByRole('button', { name: 'Để sau' }))

    expect(screen.queryByText('Chặn Bình?')).toBeNull()
    expect(document.activeElement).toBe(trigger())
  })

  it('closes on a click outside, not on a click inside', () => {
    openConfirm()
    fireEvent.pointerDown(screen.getByText('Chặn Bình?'))
    expect(screen.queryByText('Chặn Bình?')).not.toBeNull()

    fireEvent.pointerDown(document.body)

    expect(screen.queryByText('Chặn Bình?')).toBeNull()
  })
})
