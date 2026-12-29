import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenOf } from '@/components/post/testComments'
import { ReviewSection } from '@/components/review/ReviewSection'
import { hotelRating, myReview, testReview } from '@/components/review/testReviews'
import { usePlaceRating } from '@/components/review/usePlaceRating'
import { AuthContext } from '@/contexts/authContext'
import { authService } from '@/services/authService'
import { moderationService } from '@/services/moderationService'
import { reviewService } from '@/services/reviewService'

vi.mock('@/services/reviewService', () => ({
  reviewService: {
    getRating: vi.fn(),
    list: vi.fn(),
    getMine: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    setAiChoice: vi.fn(),
    remove: vi.fn(),
    vote: vi.fn(),
    requestPhotos: vi.fn(),
  },
}))
vi.mock('@/services/moderationService', () => ({ moderationService: { removeReview: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))

const api = vi.mocked(reviewService)

function Page() {
  return <ReviewSection placeId="p1" rating={usePlaceRating('p1')} />
}

function open({ me, role = 'USER', url = '/places/p1' }: Record<string, string> = {}) {
  const user = me ? ({ profile: { sub: me }, access_token: tokenOf(role) } as never) : null
  return render(
    <AuthContext.Provider value={{ user, loading: false, refresh: async () => {} }}>
      <MemoryRouter initialEntries={[url]}>
        <Page />
      </MemoryRouter>
    </AuthContext.Provider>,
  )
}

const click = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }))

describe('ReviewSection', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true
    }
    HTMLDialogElement.prototype.close = function () {
      this.open = false
    }
    api.getRating.mockResolvedValue(hotelRating)
    api.list.mockResolvedValue({ items: [testReview()], nextCursor: null })
    api.getMine.mockResolvedValue(null)
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('shows the score, each criterion, and a review without an average of its own', async () => {
    open()

    expect(await screen.findByText('2 đánh giá')).toBeTruthy()
    const scores = screen.getByRole('list', { name: 'Điểm từng tiêu chí' })
    expect(
      within(scores)
        .getAllByRole('listitem')
        .map((it) => it.textContent),
    ).toEqual(['Vị trí4,0', 'Phòng3,5', 'Dịch vụ4,0', 'Giá trịChưa có'])
    const card = await screen.findByRole('article')
    expect(within(card).getByText('Phòng sạch, gần biển.')).toBeTruthy()
    expect(within(card).getByText('Yên tĩnh')).toBeTruthy()
    expect(within(card).getByText('Đi tháng 10/2026')).toBeTruthy()
    expect(within(card).getByLabelText('Phòng: 4 trên 5 sao')).toBeTruthy()
    expect(within(card).getByText('2 người thấy hữu ích')).toBeTruthy()
    expect(card.textContent).not.toContain('4,5')
    expect(api.list).toHaveBeenCalledWith('p1', { sort: 'HELPFUL' }, false)
    expect(api.getMine).not.toHaveBeenCalled()
  })

  it('invites a guest to sign in to write, to vote and to see the writer', async () => {
    open()
    await screen.findByRole('article')

    click('Viết đánh giá')
    expect(authService.login).toHaveBeenLastCalledWith('/places/p1?write=1')
    click('Có')
    expect(authService.login).toHaveBeenLastCalledWith('/places/p1')
    click('Lan')
    expect(authService.login).toHaveBeenLastCalledWith('/u/lan')
    expect(api.vote).not.toHaveBeenCalled()
  })

  it('invites the first review when there is none', async () => {
    api.getRating.mockResolvedValue({ ...hotelRating, average: null, count: 0 })
    api.list.mockResolvedValue({ items: [], nextCursor: null })
    open()

    expect(await screen.findByText('Chưa có đánh giá nào')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Viết đánh giá' })).toBeTruthy()
    expect(screen.queryByRole('combobox', { name: 'Sắp xếp' })).toBeNull()
  })

  it('combines the sort and every filter, says when nothing matches, and clears them', async () => {
    open()
    await screen.findByRole('article')
    api.list.mockResolvedValue({ items: [], nextCursor: null })

    fireEvent.change(screen.getByRole('combobox', { name: 'Sắp xếp' }), {
      target: { value: 'LOWEST' },
    })
    click('Tiêu cực')
    click('Có ảnh')
    fireEvent.change(screen.getByRole('combobox', { name: 'Thẻ' }), { target: { value: 'QUIET' } })

    expect(await screen.findByText('Không có đánh giá nào khớp bộ lọc')).toBeTruthy()
    expect(api.list).toHaveBeenLastCalledWith(
      'p1',
      { sort: 'LOWEST', level: 'NEGATIVE', photos: true, tag: 'QUIET' },
      false,
    )
    api.list.mockResolvedValue({ items: [testReview()], nextCursor: null })
    click('Bỏ lọc')
    expect(await screen.findByRole('article')).toBeTruthy()
    expect(api.list).toHaveBeenLastCalledWith('p1', { sort: 'LOWEST' }, false)
  })

  it('reads on by cursor and drops a review it already has', async () => {
    api.list
      .mockResolvedValueOnce({ items: [testReview()], nextCursor: 'c1' })
      .mockResolvedValueOnce({
        items: [testReview(), testReview({ id: 'r2', comment: 'Bữa sáng ngon lắm.' })],
        nextCursor: null,
      })
    open()
    await screen.findByRole('article')

    click('Xem thêm')

    await waitFor(() => expect(screen.getAllByRole('article')).toHaveLength(2))
    expect(api.list).toHaveBeenLastCalledWith('p1', { sort: 'HELPFUL', cursor: 'c1' }, false)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('offers a retry when the reviews cannot be read', async () => {
    api.list.mockRejectedValueOnce({ status: 503 })
    open()

    expect(await screen.findByText('Chưa tải được đánh giá')).toBeTruthy()
    click('Thử lại')

    expect(await screen.findByRole('article')).toBeTruthy()
  })

  it('pins my own review, with edit and delete but no helpful question', async () => {
    api.getMine.mockResolvedValue(myReview({ editedAt: '2026-12-01T03:00:00Z' }))
    api.list.mockResolvedValue({ items: [testReview()], nextCursor: null })
    open({ me: 'me' })

    const [mine, other] = await screen.findAllByRole('article')
    expect(within(mine).getByText('Đánh giá của chính tôi.')).toBeTruthy()
    expect(within(mine).getByText('Đã chỉnh sửa 01/12/2026')).toBeTruthy()
    expect(within(mine).queryByRole('button', { name: 'Có' })).toBeNull()
    expect(within(mine).getByRole('button', { name: 'Sửa' })).toBeTruthy()
    expect(within(mine).getByRole('button', { name: 'Xoá' })).toBeTruthy()
    expect(within(other).queryByRole('button', { name: 'Sửa' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Sửa đánh giá của bạn' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Viết đánh giá' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Gỡ' })).toBeNull()
  })

  it('votes, takes the vote back, and undoes a vote that fails', async () => {
    api.list.mockResolvedValue({ items: [testReview({ myVote: null })], nextCursor: null })
    api.vote
      .mockResolvedValueOnce({ helpfulCount: 3, myVote: 'YES' })
      .mockResolvedValueOnce({ helpfulCount: 2, myVote: null })
      .mockRejectedValueOnce({ status: 429, code: 'VOTE_LIMIT', retryAt: '2026-12-29T03:00:05Z' })
    open({ me: 'me' })
    await screen.findByRole('article')
    const yes = screen.getByRole('button', { name: 'Có' })

    fireEvent.click(yes)
    expect(await screen.findByText('3 người thấy hữu ích')).toBeTruthy()
    expect(yes.getAttribute('aria-pressed')).toBe('true')
    fireEvent.click(yes)
    expect(await screen.findByText('2 người thấy hữu ích')).toBeTruthy()
    expect(api.vote.mock.calls).toEqual([
      ['r1', 'YES'],
      ['r1', null],
    ])

    click('Không')
    expect((await screen.findByRole('alert')).textContent).toContain('Bạn bấm nhanh quá')
    expect(screen.getByRole('button', { name: 'Không' }).getAttribute('aria-pressed')).toBe('false')
  })

  it('deletes after asking, then reads the score again from the API', async () => {
    api.getMine.mockResolvedValueOnce(myReview()).mockResolvedValue(null)
    api.remove.mockResolvedValue()
    open({ me: 'me' })
    await screen.findByText('Đánh giá của chính tôi.')
    api.getRating.mockResolvedValue({ ...hotelRating, average: 3.5, count: 1 })

    click('Xoá')
    expect(api.remove).not.toHaveBeenCalled()
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Xoá' }))

    expect(await screen.findByText('1 đánh giá')).toBeTruthy()
    expect(api.remove).toHaveBeenCalledWith('mine')
    await waitFor(() => expect(screen.queryByText('Đánh giá của chính tôi.')).toBeNull())
  })

  it('opens my saved review from the pinned Sửa button, with the current criteria', async () => {
    api.getMine.mockResolvedValue(myReview())
    api.update.mockResolvedValue()
    open({ me: 'me' })
    await screen.findByText('Đánh giá của chính tôi.')

    api.getRating.mockRejectedValueOnce({ status: 503 })
    click('Sửa')
    expect((await screen.findByRole('alert')).textContent).toBe('Chưa mở được. Vui lòng thử lại.')
    click('Sửa')
    const form = await screen.findByRole('dialog', { name: 'Sửa đánh giá' })
    fireEvent.click(within(form).getByRole('button', { name: 'Lưu' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(api.update).toHaveBeenCalledWith('mine', expect.objectContaining({ version: 1 }))
    await waitFor(() => expect(api.list).toHaveBeenCalledTimes(2))
  })

  it('changes the AI choice after publishing, and puts the switch back on failure', async () => {
    api.getMine.mockResolvedValue(myReview())
    api.setAiChoice.mockRejectedValue({ status: 500 })
    open({ me: 'me' })
    const ai = await screen.findByRole<HTMLInputElement>('switch', { name: /Cho phép AI đọc/ })
    expect(ai.checked).toBe(true)

    fireEvent.click(ai)

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
    expect(ai.checked).toBe(true)
    expect(api.setAiChoice).toHaveBeenCalledWith('mine', false, 1)
  })

  it.each([
    ['saved', () => Promise.resolve()],
    ['still being saved', () => new Promise<void>(() => {})],
  ])(
    'keeps AI reading off when editing from the header while the choice is %s',
    async (_, answer) => {
      api.getMine.mockResolvedValue(myReview())
      api.setAiChoice.mockImplementation(answer)
      open({ me: 'me' })
      const name = /Cho phép AI đọc/
      fireEvent.click(await screen.findByRole('switch', { name }))
      await waitFor(() => expect(api.setAiChoice).toHaveBeenCalledWith('mine', false, 1))

      click('Sửa đánh giá của bạn')
      const form = await screen.findByRole('dialog', { name: 'Sửa đánh giá' })
      expect(within(form).getByRole<HTMLInputElement>('switch', { name }).checked).toBe(false)
      fireEvent.click(within(form).getByRole('button', { name: 'Lưu' }))

      await waitFor(() =>
        expect(api.update).toHaveBeenCalledWith(
          'mine',
          expect.objectContaining({ aiAllowed: false }),
        ),
      )
    },
  )

  it.each([
    [{ status: 404 }, 'Đánh giá này đã được gỡ rồi.'],
    [{ status: 409 }, 'Người viết vừa sửa đánh giá. Hãy xem bản mới rồi quyết định lại.'],
  ])('lets a moderator remove a review by its version (%o)', async (failure, said) => {
    vi.mocked(moderationService.removeReview).mockRejectedValue(failure)
    api.list.mockResolvedValue({ items: [testReview({ version: 7 })], nextCursor: null })
    open({ me: 'mod', role: 'MODERATOR' })
    await screen.findByRole('article')

    click('Gỡ')
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Gỡ' }))

    expect(await screen.findByText(said)).toBeTruthy()
    expect(moderationService.removeReview).toHaveBeenCalledWith('r1', 7)
    await waitFor(() => expect(api.list).toHaveBeenCalledTimes(2))
  })

  it('asks for my photos every 3 seconds for a minute at most, and says why one failed', async () => {
    vi.useFakeTimers()
    const photo = { id: 'f', width: null, height: null, url480: null, url1080: null, url2048: null }
    api.getMine.mockResolvedValue(
      myReview({
        photos: [
          { ...photo, status: 'PROCESSING', error: null },
          { ...photo, id: 'g', status: 'FAILED', error: 'TOO_MANY_PIXELS' },
        ],
      }),
    )
    const view = open({ me: 'me' })
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByText('Đang xử lý ảnh')).toBeTruthy()
    expect(screen.getByText('Ảnh hỏng: quá 52 triệu điểm ảnh')).toBeTruthy()

    await act(() => vi.advanceTimersByTimeAsync(3000))
    expect(api.getMine).toHaveBeenCalledTimes(2)
    await act(() => vi.advanceTimersByTimeAsync(120_000))
    expect(api.getMine).toHaveBeenCalledTimes(21)
    view.unmount()
  })

  it('stops asking when the page is left', async () => {
    vi.useFakeTimers()
    const photo = { id: 'f', width: null, height: null, url480: null, url1080: null, url2048: null }
    api.getMine.mockResolvedValue(
      myReview({ photos: [{ ...photo, status: 'PROCESSING', error: null }] }),
    )
    const view = open({ me: 'me' })
    await act(() => vi.advanceTimersByTimeAsync(0))
    view.unmount()

    await vi.advanceTimersByTimeAsync(30_000)
    expect(api.getMine).toHaveBeenCalledTimes(1)
  })

  it('shows a photo large, and reads the review again when its link has expired', async () => {
    const photo = { status: 'READY' as const, width: 4, height: 3, error: null }
    const at = (link: string) =>
      testReview({
        photos: [{ ...photo, id: 'f', url480: link, url1080: link, url2048: link }],
      })
    api.list
      .mockResolvedValueOnce({ items: [at('https://cdn/old')], nextCursor: null })
      .mockResolvedValue({ items: [at('https://cdn/new')], nextCursor: null })
    open()
    const card = await screen.findByRole('article')

    fireEvent.error(card.querySelector('img[data-picture]')!)
    await waitFor(() =>
      expect(card.querySelector('img[data-picture]')!.getAttribute('src')).toBe('https://cdn/new'),
    )
    click('Xem ảnh 1 trên 1')

    expect(screen.getByRole('dialog', { name: 'Xem ảnh' })).toBeTruthy()
    click('Đóng')
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('opens the form when coming back from signing in', async () => {
    open({ me: 'me', url: '/places/p1?write=1' })

    expect(await screen.findByRole('dialog', { name: 'Viết đánh giá' })).toBeTruthy()
  })
})
