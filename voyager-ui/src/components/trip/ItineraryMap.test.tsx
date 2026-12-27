import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it } from 'vitest'
import ItineraryMap from '@/components/trip/ItineraryMap'
import { TC011 } from '@/components/trip/itineraryFixture'

function renderMap(day: number | 'ALL') {
  return render(
    <MemoryRouter>
      <ItineraryMap view={TC011} day={day} />
    </MemoryRouter>,
  )
}

const markers = (root: HTMLElement) =>
  Array.from(root.querySelectorAll<HTMLElement>('.leaflet-marker-icon'))
const lines = (root: HTMLElement) =>
  Array.from(root.querySelectorAll<SVGPathElement>('path.leaflet-interactive'))

/** TC-011 bước 4–5, FR-015. */
describe('ItineraryMap', () => {
  afterEach(cleanup)

  it('numbers the places of a day and draws the route', async () => {
    const { container } = renderMap(1)
    expect(markers(container).map((m) => m.textContent)).toEqual(['1', '2'])
    expect(lines(container)).toHaveLength(1)
    expect(lines(container)[0].getAttribute('stroke-dasharray')).toBeNull()
    expect(container.textContent).toContain('© OpenStreetMap contributors')

    fireEvent.click(markers(container)[1])
    expect(await screen.findByText('13:30–15:00')).toBeTruthy()
    const link = screen.getByRole('link', { name: 'P2' })
    expect(link.getAttribute('href')).toBe('/places/place-p2')
  })

  it('dashes estimated legs and colours the whole trip by day', () => {
    const day2 = renderMap(2)
    expect(lines(day2.container)[0].getAttribute('stroke-dasharray')).toBeTruthy()
    cleanup()

    const { container } = renderMap('ALL')
    const all = markers(container)
    expect(all).toHaveLength(4)
    const colours = new Set(all.map((m) => m.querySelector('span')?.style.backgroundColor))
    expect(colours.size).toBe(2)
  })

  it('says when a day has no place', () => {
    renderMap(3)
    expect(screen.getByText('Ngày này chưa có địa điểm trên bản đồ')).toBeTruthy()
  })
})
