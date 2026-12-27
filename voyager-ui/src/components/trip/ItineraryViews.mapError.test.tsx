import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ItineraryViews } from '@/components/trip/ItineraryViews'
import { TC011 } from '@/components/trip/itineraryFixture'

// Chunk Leaflet tải lỗi (FR-015, Error cases).
vi.mock('@/components/trip/ItineraryMap', () => {
  throw new Error('chunk lỗi')
})

describe('ItineraryViews when the map chunk fails', () => {
  afterEach(cleanup)

  it('says so and offers to try again', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    render(
      <ItineraryViews
        view={TC011}
        canEdit
        onAdd={vi.fn()}
        onEdit={vi.fn()}
        onRemove={vi.fn()}
        onMove={vi.fn()}
      />,
    )
    fireEvent.click(screen.getByRole('tab', { name: 'Bản đồ' }))
    expect(await screen.findByText('Không tải được bản đồ.')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))
    expect(await screen.findByText('Không tải được bản đồ.')).toBeTruthy()
  })
})
