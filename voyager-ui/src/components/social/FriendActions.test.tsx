import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { FriendActions } from '@/components/social/FriendActions'
import { forgetKeptLists } from '@/hooks/usePostList'
import { socialService } from '@/services/socialService'
import type { Relationship } from '@/types/api'

vi.mock('@/hooks/usePostList', () => ({ forgetKeptLists: vi.fn() }))
vi.mock('@/services/socialService', () => ({
  socialService: { invite: vi.fn(), accept: vi.fn(), removeRequest: vi.fn(), unfriend: vi.fn() },
}))
const social = vi.mocked(socialService)

function Holder({ start }: { start: Relationship }) {
  const [relationship, setRelationship] = useState(start)
  return (
    <FriendActions
      person={{ userId: '7', displayName: 'Bình', relationship }}
      onChange={setRelationship}
    />
  )
}
const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }))

describe('FriendActions', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('invites, then lets me cancel', async () => {
    social.invite.mockResolvedValue('OUTGOING')
    social.removeRequest.mockResolvedValue('NONE')
    render(<Holder start="NONE" />)

    click('Kết bạn')
    fireEvent.click(await screen.findByRole('button', { name: 'Huỷ lời mời' }))

    expect(await screen.findByRole('button', { name: 'Kết bạn' })).toBeTruthy()
    expect(social.invite).toHaveBeenCalledWith('7')
    expect(social.removeRequest).toHaveBeenCalledWith('7')
  })

  it('accepts an invitation', async () => {
    social.accept.mockResolvedValue('FRIENDS')
    render(<Holder start="INCOMING" />)

    click('Chấp nhận')

    expect(await screen.findByRole('button', { name: 'Bạn bè' })).toBeTruthy()
    expect(forgetKeptLists).toHaveBeenCalled()
  })

  it('asks before unfriending', async () => {
    social.unfriend.mockResolvedValue('NONE')
    render(<Holder start="FRIENDS" />)

    click('Bạn bè')
    click('Giữ lại')
    expect(social.unfriend).not.toHaveBeenCalled()
    click('Bạn bè')
    click('Huỷ kết bạn')

    expect(await screen.findByRole('button', { name: 'Kết bạn' })).toBeTruthy()
  })

  it('says when I can invite again after the daily limit', async () => {
    social.invite.mockRejectedValue({
      status: 429,
      code: 'FRIEND_REQUEST_LIMIT',
      retryAt: '2026-12-24T03:00:00Z',
    })
    render(<Holder start="NONE" />)

    click('Kết bạn')

    expect((await screen.findByRole('alert')).textContent).toMatch(/Gửi tiếp được từ .*24\/12/)
  })

  it('goes back to strangers when the invitation is gone', async () => {
    social.accept.mockRejectedValue({ status: 404, code: 'REQUEST_GONE' })
    render(<Holder start="INCOMING" />)

    click('Chấp nhận')

    expect(await screen.findByRole('button', { name: 'Kết bạn' })).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toContain('không còn')
  })

  it('shows nothing on my own profile', () => {
    render(<Holder start="SELF" />)
    expect(screen.queryByRole('button')).toBeNull()
  })

  const press = (name: string) => {
    const button = screen.getByRole('button', { name })
    button.focus()
    fireEvent.click(button)
  }
  const focused = () => document.activeElement?.textContent

  it('keeps keyboard focus on the next button, confirm step included', async () => {
    social.accept.mockResolvedValue('FRIENDS')
    social.unfriend.mockResolvedValue('NONE')
    social.invite.mockResolvedValue('OUTGOING')
    social.removeRequest.mockResolvedValue('NONE')
    render(<Holder start="INCOMING" />)

    press('Chấp nhận')
    await waitFor(() => expect(focused()).toContain('Bạn bè'))
    press('Bạn bè')
    await waitFor(() => expect(focused()).toBe('Giữ lại'))
    press('Giữ lại')
    await waitFor(() => expect(focused()).toContain('Bạn bè'))
    press('Bạn bè')
    press('Huỷ kết bạn')
    await waitFor(() => expect(focused()).toContain('Kết bạn'))
    press('Kết bạn')
    await waitFor(() => expect(focused()).toBe('Huỷ lời mời'))
    press('Huỷ lời mời')
    await waitFor(() => expect(focused()).toContain('Kết bạn'))
  })

  it('keeps focus when the new relationship arrives later, as on a profile', async () => {
    social.invite.mockResolvedValue('OUTGOING')
    const view = (relationship: Relationship) => (
      <FriendActions
        person={{ userId: '7', displayName: 'Bình', relationship }}
        onChange={() => {}}
      />
    )
    const { rerender } = render(view('NONE'))
    press('Kết bạn')
    await waitFor(() =>
      expect((screen.getByRole('button') as HTMLButtonElement).disabled).toBe(false),
    )

    rerender(view('OUTGOING'))

    expect(focused()).toBe('Huỷ lời mời')
  })

  it('names the person on each button in a list', () => {
    const named = (relationship: Relationship) => (
      <FriendActions
        named
        person={{ userId: '7', displayName: 'Bình', relationship }}
        onChange={() => {}}
      />
    )
    const { rerender } = render(named('INCOMING'))
    expect(screen.getByRole('button', { name: 'Chấp nhận Bình' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Từ chối Bình' })).toBeTruthy()
    rerender(named('OUTGOING'))
    expect(screen.getByRole('button', { name: 'Huỷ lời mời Bình' })).toBeTruthy()
    rerender(named('NONE'))
    expect(screen.getByRole('button', { name: 'Kết bạn Bình' })).toBeTruthy()
  })
})
