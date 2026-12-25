import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it } from 'vitest'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { PlaceCard } from '@/components/place/PlaceCard'
import type { PlaceSummary } from '@/types/place'

const PLACE: PlaceSummary = {
  id: '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001',
  name: 'Phố cổ Hội An',
  area: 'HOI_AN',
  categories: ['CULTURE', 'ATTRACTION'],
  thumbnailUrl: 'http://localhost:9000/voyager-places/places/a/b-thumb',
}

function renderCard(place: PlaceSummary) {
  render(
    <MemoryRouter>
      <PlaceCard place={place} />
    </MemoryRouter>,
  )
  return screen.getByRole('link').querySelector('img') as HTMLImageElement
}

describe('PlaceCard (FR-010)', () => {
  afterEach(cleanup)

  it('uses the stored thumbnail when there is one', () => {
    expect(renderCard(PLACE).getAttribute('src')).toBe(PLACE.thumbnailUrl)
  })

  it('falls back to the default photo of the first category without a thumbnail', () => {
    expect(renderCard({ ...PLACE, thumbnailUrl: null }).getAttribute('src')).toBe(
      DEFAULT_PHOTOS.CULTURE,
    )
  })

  it('swaps to the default photo when the thumbnail fails to load', () => {
    const img = renderCard(PLACE)
    fireEvent.error(img)
    expect(img.getAttribute('src')).toBe(DEFAULT_PHOTOS.CULTURE)
  })
})
