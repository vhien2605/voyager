import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { hasOsm } from '@/components/place/osm'
import { OsmAttribution } from '@/components/place/OsmAttribution'

/** place-ingest TC-023: ghi công OSM bắt buộc (RULE-05). */
describe('OsmAttribution', () => {
  afterEach(cleanup)

  it('links "© OpenStreetMap contributors" to the OSM copyright page', () => {
    render(<OsmAttribution />)
    const link = screen.getByRole('link', { name: '© OpenStreetMap contributors' })
    expect(link.getAttribute('href')).toBe('https://www.openstreetmap.org/copyright')
    expect(link.getAttribute('target')).toBe('_blank')
    expect(link.getAttribute('rel')).toBe('noopener noreferrer')
  })

  it('is needed only when OSM is one of the sources', () => {
    expect(hasOsm(['OSM'])).toBe(true)
    expect(hasOsm(['WIKIDATA', 'OSM'])).toBe(true)
    expect(hasOsm(['WIKIDATA'])).toBe(false)
    expect(hasOsm([])).toBe(false)
  })
})
