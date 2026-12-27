import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it } from 'vitest'
import { TripCard } from '@/components/trip/TripCard'
import type { TripCard as Card } from '@/types/trip'

const TRIP: Card = {
  id: 't1',
  name: 'Hội An 2 ngày',
  status: 'PLANNING',
  startDate: '2027-01-26',
  endDate: '2027-01-27',
  destinations: [{ kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' }],
  activityCount: 3,
  budgetVnd: 5000000,
  myRole: 'EDITOR',
  cover: null,
  updatedAt: '2026-12-27T00:00:00Z',
}

function renderCard(trip: Card) {
  render(
    <MemoryRouter>
      <TripCard trip={trip} />
    </MemoryRouter>,
  )
  return screen.getByRole('link', { name: /Hội An 2 ngày/ })
}

/** TC-021 phía FE: thẻ Trip có ảnh bìa, hoặc hình minh hoạ khi chưa có ảnh. */
describe('TripCard', () => {
  afterEach(cleanup)

  it('shows the cover thumbnail', () => {
    const card = renderCard({
      ...TRIP,
      cover: {
        thumbnailUrl: 'https://cdn/t.jpg',
        displayUrl: 'https://cdn/d.jpg',
        author: 'A',
        license: 'CC BY 4.0',
        licenseUrl: null,
        sourceUrl: 'https://commons/x',
      },
    })
    expect(card.querySelector('img')?.getAttribute('src')).toBe('https://cdn/t.jpg')
    expect(card.getAttribute('href')).toBe('/trips/t1')
    expect(card.textContent).toContain('3 hoạt động')
    expect(card.textContent).toContain('Cùng lên kế hoạch')
  })

  it('falls back to an illustration without a cover', () => {
    const card = renderCard(TRIP)
    expect(card.querySelector('img')).toBeNull()
    expect(card.textContent).toContain('luggage')
  })
})
