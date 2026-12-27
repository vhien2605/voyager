import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { TripForm } from '@/components/trip/TripForm'
import type { Regions } from '@/types/trip'

const REGIONS: Regions = {
  provinces: [
    { code: 'HA_NOI', name: 'Hà Nội' },
    { code: 'DA_NANG', name: 'Đà Nẵng' },
  ],
  destinations: [{ code: 'HOI_AN', name: 'Hội An', provinceCode: 'DA_NANG' }],
}

function setup(onSubmit = vi.fn().mockResolvedValue(undefined), regions: Regions | null = REGIONS) {
  render(<TripForm regions={regions} onSubmit={onSubmit} onCancel={vi.fn()} />)
  return onSubmit
}

const type = (label: string, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Lưu' }))

/** TC-001, phía FE: form gửi đúng TripInput và hiện lỗi theo trường. */
describe('TripForm', () => {
  afterEach(cleanup)

  it('sends only a name when nothing else is filled', async () => {
    const onSubmit = setup()

    type('Tên chuyến đi', '  Hà Giang 3 ngày ')
    save()

    expect(onSubmit).toHaveBeenCalledWith({
      name: 'Hà Giang 3 ngày',
      description: null,
      startDate: null,
      endDate: null,
      travelers: 1,
      budgetVnd: null,
      goals: [],
      goalNote: null,
      destinations: [],
    })
  })

  it('turns a start date and a day count into the end date', async () => {
    const onSubmit = setup()

    type('Tên chuyến đi', 'Hội An 2 ngày')
    type('Ngày bắt đầu', '2027-01-31')
    type('Số ngày', '2')
    type('Số người', '4')
    type('Ngân sách (VND)', '20000000')
    type('Mô tả', 'Đi cùng gia đình')
    fireEvent.click(screen.getByRole('checkbox', { name: 'Thiên nhiên' }))
    fireEvent.click(screen.getByRole('checkbox', { name: 'Văn hoá' }))
    type('Ghi chú mục tiêu', 'săn mây')
    fireEvent.change(screen.getByLabelText('Thêm điểm đến'), {
      target: { value: 'DESTINATION:HOI_AN' },
    })
    fireEvent.change(screen.getByLabelText('Thêm điểm đến'), {
      target: { value: 'PROVINCE:HA_NOI' },
    })
    save()

    expect(onSubmit).toHaveBeenCalledWith({
      name: 'Hội An 2 ngày',
      description: 'Đi cùng gia đình',
      startDate: '2027-01-31',
      endDate: '2027-02-01',
      travelers: 4,
      budgetVnd: 20000000,
      goals: ['CULTURE', 'NATURE'],
      goalNote: 'săn mây',
      destinations: [
        { kind: 'DESTINATION', code: 'HOI_AN' },
        { kind: 'PROVINCE', code: 'HA_NOI' },
      ],
    })
  })

  it('lists picked destinations in order and lets the user drop one', () => {
    setup()
    const picker = screen.getByLabelText('Thêm điểm đến')
    fireEvent.change(picker, { target: { value: 'DESTINATION:HOI_AN' } })
    fireEvent.change(picker, { target: { value: 'PROVINCE:DA_NANG' } })
    // Chọn lại một điểm đã có thì không thêm lần nữa.
    fireEvent.change(picker, { target: { value: 'PROVINCE:DA_NANG' } })

    const list = screen.getByRole('list', { name: 'Điểm đến đã chọn' })
    expect(
      within(list)
        .getAllByRole('listitem')
        .map((li) => li.textContent),
    ).toEqual([expect.stringContaining('Hội An'), expect.stringContaining('Đà Nẵng')])
    // Điểm đã chọn không còn trong ô chọn.
    expect(within(picker).queryByRole('option', { name: 'Hội An' })).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: 'Bỏ Hội An' }))
    expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  })

  it('stops at twenty destinations', () => {
    const many: Regions = {
      provinces: Array.from({ length: 21 }, (_, i) => ({ code: `P${i}`, name: `Tỉnh ${i}` })),
      destinations: [],
    }
    setup(vi.fn(), many)
    const picker = screen.getByLabelText('Thêm điểm đến')
    for (let i = 0; i < 20; i++) fireEvent.change(picker, { target: { value: `PROVINCE:P${i}` } })

    expect(screen.getByLabelText('Thêm điểm đến')).toHaveProperty('disabled', true)
    expect(screen.getByText('Tối đa 20 điểm đến')).toBeTruthy()
  })

  it('checks the fields before sending', () => {
    const onSubmit = setup()

    type('Tên chuyến đi', '   ')
    type('Số người', '51')
    type('Số ngày', '31')
    save()

    expect(onSubmit).not.toHaveBeenCalled()
    expect(screen.getByText('Nhập tên chuyến đi')).toBeTruthy()
    expect(screen.getByText('Từ 1 đến 50 người')).toBeTruthy()
    expect(screen.getByText('Từ 1 đến 30 ngày')).toBeTruthy()
    expect(screen.getByLabelText('Tên chuyến đi').getAttribute('aria-invalid')).toBe('true')
  })

  it('rejects a name that is too long and a negative budget', () => {
    const onSubmit = setup()

    type('Tên chuyến đi', 'x'.repeat(121))
    type('Ngân sách (VND)', '-1')
    save()

    expect(onSubmit).not.toHaveBeenCalled()
    expect(screen.getByText('Tối đa 120 ký tự')).toBeTruthy()
    expect(screen.getByText('Ngân sách không hợp lệ')).toBeTruthy()
  })

  it('shows the errors the server returns next to their fields', async () => {
    const onSubmit = setup(
      vi.fn().mockRejectedValue({
        status: 400,
        message: 'x',
        code: 'VALIDATION',
        errors: [
          { field: 'endDate', code: 'TOO_LONG' },
          { field: 'goals', code: 'UNKNOWN' },
        ],
      }),
    )

    type('Tên chuyến đi', 'A')
    save()

    expect(await screen.findByText('Chuyến đi dài tối đa 30 ngày')).toBeTruthy()
    expect(screen.getByText('Giá trị không hợp lệ')).toBeTruthy()
    expect(onSubmit).toHaveBeenCalledTimes(1)
  })

  it('explains a region that no longer exists and an unavailable catalogue', async () => {
    const onSubmit = vi
      .fn()
      .mockRejectedValueOnce({ status: 422, message: 'x', code: 'REGION_NOT_FOUND' })
      .mockRejectedValueOnce({ status: 503, message: 'x', code: 'DEPENDENCY_UNAVAILABLE' })
      .mockRejectedValueOnce({ status: 0, message: 'Network Error' })
    setup(onSubmit)
    type('Tên chuyến đi', 'A')

    save()
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Điểm đến không còn trong danh mục',
    )
    save()
    expect(await screen.findByText(/Chưa kiểm được điểm đến/)).toBeTruthy()
    save()
    expect(await screen.findByText('Không lưu được chuyến đi. Thử lại sau.')).toBeTruthy()
  })

  it('waits for the region list before offering destinations', () => {
    setup(vi.fn(), null)

    expect(screen.getByLabelText('Thêm điểm đến')).toHaveProperty('disabled', true)
    expect(screen.getByText('Đang tải danh sách điểm đến…')).toBeTruthy()
  })

  it('starts from the current trip when editing', () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined)
    render(
      <TripForm
        regions={REGIONS}
        initial={{
          name: 'Hội An 2 ngày',
          description: 'mô tả',
          startDate: '2027-01-31',
          endDate: '2027-02-01',
          travelers: 3,
          budgetVnd: 5000000,
          goals: ['FOOD'],
          goalNote: 'bánh mì',
          destinations: [{ kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' }],
        }}
        onSubmit={onSubmit}
        onCancel={vi.fn()}
      />,
    )

    expect((screen.getByLabelText('Số ngày') as HTMLInputElement).value).toBe('2')
    type('Tên chuyến đi', 'Hội An 3 ngày')
    type('Số ngày', '3')
    save()

    expect(onSubmit).toHaveBeenCalledWith({
      name: 'Hội An 3 ngày',
      description: 'mô tả',
      startDate: '2027-01-31',
      endDate: '2027-02-02',
      travelers: 3,
      budgetVnd: 5000000,
      goals: ['FOOD'],
      goalNote: 'bánh mì',
      destinations: [{ kind: 'DESTINATION', code: 'HOI_AN' }],
    })
  })
})
