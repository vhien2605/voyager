import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { FeedHome } from '@/pages/HomePage/FeedHome'
import { feedService } from '@/services/feedService'
import { userService } from '@/services/userService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))
vi.mock('@/services/feedService', () => ({ feedService: { feed: vi.fn() } }))
vi.mock('@/services/userService', () => ({
  userService: { getMe: vi.fn(), putInterests: vi.fn(), dismissInvite: vi.fn() },
}))
vi.mock('@/pages/HomePage/FeedContacts', () => ({ FeedContacts: () => <p>bạn bè</p> }))
vi.mock('@/components/social/TrendingTags', () => ({ TrendingTags: () => <p>thịnh hành</p> }))
vi.mock('@/components/post/ComposerBox', () => ({ ComposerBox: () => <p>ô đăng</p> }))

const users = vi.mocked(userService)
const feed = vi.mocked(feedService.feed)
const INVITE = 'Bạn thích đi đâu, làm gì?'
let run = 0

function open(preferences = {}) {
  users.getMe.mockResolvedValue({
    preferences: { interests: [], personalized: true, inviteDismissed: false, ...preferences },
  } as never)
  render(
    <MemoryRouter initialEntries={[{ pathname: '/', key: `feed${++run}` }]}>
      <FeedHome />
    </MemoryRouter>,
  )
}
const invite = () => screen.queryByRole('region', { name: INVITE })

describe('FeedHome', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    feed.mockResolvedValue({ items: [], followable: [], nextCursor: null, emptyCircle: false })
  })
  afterEach(cleanup)

  it('has the trending box above the friends and a way to the personalisation switch', () => {
    open()

    const trending = screen.getByText('thịnh hành')
    expect(
      trending.compareDocumentPosition(screen.getByText('bạn bè')) &
        Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy()
    expect(screen.getByRole('link', { name: /Cá nhân hoá bảng tin/ }).getAttribute('href')).toBe(
      '/preferences',
    )
  })

  it('saves the chosen interests on the card and loads the feed again', async () => {
    users.putInterests.mockRejectedValueOnce({ status: 503 }).mockResolvedValueOnce(undefined)
    open()
    const save = await screen.findByRole('button', { name: 'Lưu' })
    expect(save.getAttribute('aria-disabled')).toBe('true')
    fireEvent.click(save)
    expect(users.putInterests).not.toHaveBeenCalled()

    fireEvent.click(screen.getByLabelText('Biển'))
    fireEvent.click(save)

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
    expect((screen.getByLabelText('Biển') as HTMLInputElement).checked).toBe(true)

    fireEvent.click(save)

    await waitFor(() => expect(invite()).toBeNull())
    expect(users.putInterests).toHaveBeenLastCalledWith(['BEACH'])
    await waitFor(() => expect(feed).toHaveBeenCalledTimes(2))
  })

  it('goes away for good on "Để sau"', async () => {
    users.dismissInvite.mockResolvedValue()
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Để sau' }))

    await waitFor(() => expect(invite()).toBeNull())
    expect(users.dismissInvite).toHaveBeenCalledOnce()
    expect(feed).toHaveBeenCalledTimes(1)
  })

  it.each([
    ['interests are chosen', { interests: ['FOOD'] }],
    ['personalisation is off', { personalized: false }],
    ['the invite was dismissed', { inviteDismissed: true }],
  ])('has no invite when %s', async (_, preferences) => {
    open(preferences)

    await waitFor(() => expect(users.getMe).toHaveBeenCalled())
    await Promise.resolve()
    expect(invite()).toBeNull()
  })
})
