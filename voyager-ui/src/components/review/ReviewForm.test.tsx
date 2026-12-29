import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ReviewForm } from '@/components/review/ReviewForm'
import { myReview } from '@/components/review/testReviews'
import { reviewService } from '@/services/reviewService'
import { uploadService } from '@/services/uploadService'
import type { CriterionCode, MyReview } from '@/types/review'

vi.mock('@/services/reviewService', () => ({
  reviewService: { create: vi.fn(), update: vi.fn(), getMine: vi.fn(), requestPhotos: vi.fn() },
}))
vi.mock('@/services/uploadService', () => ({ uploadService: { put: vi.fn() } }))

const api = vi.mocked(reviewService)
const onSaved = vi.fn()
const onStale = vi.fn()
const HOTEL: CriterionCode[] = ['LOCATION', 'ROOM', 'SERVICE', 'VALUE']
const COMMENT = 'Phòng rộng, nhân viên nhiệt tình.'

function open(existing?: MyReview, criteria = HOTEL) {
  return render(
    <MemoryRouter>
      <ReviewForm
        placeId="p1"
        criteria={criteria}
        existing={existing}
        onClose={() => {}}
        onSaved={onSaved}
        onStale={onStale}
      />
    </MemoryRouter>,
  )
}

const star = (criterion: string, stars: number) =>
  within(screen.getByRole('group', { name: criterion })).getByRole<HTMLInputElement>('radio', {
    name: `${stars} sao`,
  })
const comment = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /Nhận xét/ })
const type = (text: string) => fireEvent.change(comment(), { target: { value: text } })
const send = (label = 'Đăng') => fireEvent.click(screen.getByRole('button', { name: label }))
function fill() {
  for (const name of ['Vị trí', 'Phòng', 'Dịch vụ', 'Giá trị']) fireEvent.click(star(name, 4))
  type(COMMENT)
}
const file = (name: string, type = 'image/png', size = 3) => {
  const made = new File(['x'], name, { type })
  Object.defineProperty(made, 'size', { value: size })
  return made
}
const pick = (...files: File[]) =>
  fireEvent.change(screen.getByLabelText('Thêm ảnh'), { target: { files } })

describe('ReviewForm', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true
    }
    HTMLDialogElement.prototype.close = function () {
      this.open = false
    }
    URL.createObjectURL = vi.fn(() => 'blob:x')
    URL.revokeObjectURL = vi.fn()
  })
  afterEach(cleanup)

  it('says it is public, has AI reading on, and points at what is missing', async () => {
    open()

    expect(screen.getByText(/ai cũng đọc được, kèm tên và ảnh đại diện/)).toBeTruthy()
    expect(screen.getByRole<HTMLInputElement>('switch').checked).toBe(true)
    type('  ngắn  ')
    send()

    expect(screen.getByText('Chấm sao cho đủ mọi tiêu chí.')).toBeTruthy()
    expect(screen.getByText('Nhận xét cần từ 10 đến 2.000 ký tự.')).toBeTruthy()
    expect(screen.getByText('4 / 2000')).toBeTruthy()
    expect(api.create).not.toHaveBeenCalled()
  })

  it('sends the whole review and keeps its id when sent again', async () => {
    api.create.mockRejectedValueOnce({ status: 0 }).mockResolvedValueOnce()
    open()
    fill()
    fireEvent.click(screen.getByRole('checkbox', { name: 'Yên tĩnh' }))
    fireEvent.change(screen.getByRole('combobox', { name: 'Tháng đi' }), {
      target: { value: '3' },
    })
    fireEvent.change(screen.getByRole('combobox', { name: 'Năm đi' }), {
      target: { value: String(new Date().getFullYear() - 1) },
    })
    fireEvent.click(screen.getByRole('switch'))

    send()
    expect((await screen.findByRole('alert')).textContent).toBe('Chưa gửi được. Vui lòng thử lại.')
    expect(comment().value).toBe(COMMENT)
    send()

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    const [first, second] = api.create.mock.calls.map(([body]) => body)
    expect(second).toEqual(first)
    expect(first).toEqual({
      reviewId: expect.any(String),
      placeId: 'p1',
      scores: { LOCATION: 4, ROOM: 4, SERVICE: 4, VALUE: 4 },
      comment: COMMENT,
      tags: ['QUIET'],
      visitedMonth: `${new Date().getFullYear() - 1}-03`,
      photoIds: [],
      aiAllowed: false,
      aiNoticeVersion: 1,
    })
  })

  it('takes at most five tags', () => {
    open()
    const names = ['Yên tĩnh', 'Sôi động', 'View đẹp', 'Chụp ảnh đẹp', 'Đáng tiền']
    for (const name of names) fireEvent.click(screen.getByRole('checkbox', { name }))

    expect(screen.getByRole<HTMLInputElement>('checkbox', { name: 'Dễ đỗ xe' }).disabled).toBe(true)
    expect(screen.getByRole<HTMLInputElement>('checkbox', { name: 'Yên tĩnh' }).disabled).toBe(
      false,
    )
  })

  it.each([
    ['comment', 'Nhận xét cần từ 10 đến 2.000 ký tự.'],
    ['visitedMonth', 'Tháng đi không được ở tương lai hay quá 10 năm trước.'],
    ['scores.ROOM', 'Chấm sao cho đủ mọi tiêu chí.'],
    ['tags', 'Chọn tối đa 5 thẻ.'],
    ['photoIds', 'Ảnh không hợp lệ.'],
  ])('puts a 400 on %s where it belongs and keeps what was typed', async (field, said) => {
    api.create.mockRejectedValue({ status: 400, code: 'VALIDATION_FAILED', field })
    open()
    fill()
    send()

    expect(await screen.findByText(said)).toBeTruthy()
    expect(comment().value).toBe(COMMENT)
    expect(onStale).toHaveBeenCalledTimes(field.startsWith('scores') ? 1 : 0)
  })

  it('says when to write again after ten a day', async () => {
    api.create.mockRejectedValue({
      status: 429,
      code: 'REVIEW_LIMIT',
      retryAt: '2026-12-30T01:30:00Z',
    })
    open()
    fill()
    send()

    const said = (await screen.findByRole('alert')).textContent
    expect(said).toContain('Viết tiếp được lúc')
    expect(said).toContain('30/12/2026')
    expect(comment().value).toBe(COMMENT)
  })

  it('turns into the edit form, keeping the typed text, when this place is already reviewed', async () => {
    api.create.mockRejectedValue({ status: 409, code: 'REVIEW_EXISTS' })
    api.getMine.mockResolvedValue(myReview({ version: 3 }))
    api.update.mockResolvedValue()
    open()
    fill()
    send()

    expect(await screen.findByRole('dialog', { name: 'Sửa đánh giá' })).toBeTruthy()
    expect(screen.getByText('Đánh giá của chính tôi.')).toBeTruthy()
    expect(comment().value).toBe(COMMENT)
    send('Lưu')

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(api.update).toHaveBeenCalledWith(
      'mine',
      expect.objectContaining({ version: 3, comment: COMMENT }),
    )
  })

  it('shows the newer version on a conflict without losing what is being typed', async () => {
    api.update.mockRejectedValueOnce({ status: 409, code: 'VERSION_CONFLICT' }).mockResolvedValue()
    api.getMine.mockResolvedValue(myReview({ version: 2, comment: 'Bản sửa từ máy khác.' }))
    open(myReview())
    type('Đang gõ dở ở máy này.')
    send('Lưu')

    expect(await screen.findByText('Bản sửa từ máy khác.')).toBeTruthy()
    expect(comment().value).toBe('Đang gõ dở ở máy này.')
    send('Lưu')

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(api.update).toHaveBeenLastCalledWith(
      'mine',
      expect.objectContaining({ version: 2, comment: 'Đang gõ dở ở máy này.' }),
    )
  })

  it('keeps the stars of same-named criteria after the place changes category', () => {
    open(myReview(), ['LOCATION', 'FOOD', 'VALUE'])

    expect(star('Vị trí', 5).checked).toBe(true)
    expect(star('Giá trị', 5).checked).toBe(true)
    expect(
      within(screen.getByRole('group', { name: 'Món' })).queryByRole('radio', { checked: true }),
    ).toBeNull()
    expect(screen.queryByRole('group', { name: 'Phòng' })).toBeNull()
  })

  it('refuses a wrong or big file and a sixth photo where they are chosen', () => {
    open()
    pick(file('a.gif', 'image/gif'), file('to.png', 'image/png', 11 * 1024 * 1024))
    expect(screen.getByText('a.gif: Chỉ nhận ảnh JPG, PNG hoặc WebP')).toBeTruthy()
    expect(screen.getByText('to.png: Quá 10 MB')).toBeTruthy()

    pick(...[1, 2, 3, 4, 5, 6].map((n) => file(`${n}.png`)))

    expect(screen.getAllByRole('button', { name: /^Bỏ ảnh/ })).toHaveLength(5)
    expect(screen.getByText('6.png: Chỉ thêm được 5 ảnh')).toBeTruthy()
  })

  it('uploads new photos with progress and sends them in the chosen order', async () => {
    api.requestPhotos.mockResolvedValue([
      { photoId: 'n1', uploadUrl: 'https://s/1', expiresAt: '' },
    ])
    let finish = () => {}
    vi.mocked(uploadService.put).mockImplementation((_url, _file, loaded) => {
      loaded(2)
      return new Promise<void>((done) => (finish = done))
    })
    api.create.mockRejectedValueOnce({ status: 500 }).mockResolvedValue()
    open()
    fill()
    pick(file('1.png', 'image/png', 4))
    send()

    expect(await screen.findByText('50%')).toBeTruthy()
    finish()
    await screen.findByRole('alert')
    send()

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(api.requestPhotos).toHaveBeenCalledTimes(1)
    expect(api.requestPhotos).toHaveBeenCalledWith([{ contentType: 'image/png', size: 4 }])
    expect(api.create).toHaveBeenLastCalledWith(expect.objectContaining({ photoIds: ['n1'] }))
  })

  it('reorders and drops the photos a review already has', async () => {
    const photo = { width: 1, height: 1, url1080: null, url2048: null, error: null }
    api.update.mockResolvedValue()
    open(
      myReview({
        photos: ['a', 'b', 'c'].map((id) => ({
          ...photo,
          id,
          status: 'READY' as const,
          url480: `https://cdn/${id}`,
        })),
      }),
    )

    fireEvent.click(screen.getByRole('button', { name: 'Đưa ảnh 2 lên trước' }))
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ ảnh 3' }))
    send('Lưu')

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(api.update).toHaveBeenCalledWith(
      'mine',
      expect.objectContaining({ photoIds: ['b', 'a'] }),
    )
    expect(api.requestPhotos).not.toHaveBeenCalled()
  })
})
