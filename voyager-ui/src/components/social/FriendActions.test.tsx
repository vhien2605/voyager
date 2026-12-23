import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { FriendActions } from '@/components/social/FriendActions'
import { socialService } from '@/services/socialService'
import type { Relationship } from '@/types/api'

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
})
