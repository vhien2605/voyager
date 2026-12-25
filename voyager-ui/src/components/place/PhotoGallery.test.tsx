import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import beachDefault from '@/assets/places/default-beach.svg'
import cultureDefault from '@/assets/places/default-culture.svg'
import { PhotoGallery } from '@/components/place/PhotoGallery'
import type { PlacePhoto } from '@/types/place'

const photo: PlacePhoto = {
  thumbnailUrl: 'http://cdn/thumb.webp',
  displayUrl: 'http://cdn/display.webp',
  author: 'Nguyễn A',
  license: 'CC-BY-SA-4.0',
  licenseUrl: 'https://creativecommons.org/licenses/by-sa/4.0/',
  sourceUrl: 'https://commons.wikimedia.org/wiki/File:Hoi_An.jpg',
  source: 'WIKIMEDIA_COMMONS',
}

/** TC-036: ảnh CC luôn có ghi công; không có ảnh hay ảnh lỗi thì dùng ảnh mặc định. */
describe('PhotoGallery', () => {
  afterEach(cleanup)

  it('(a) credits the author, the licence and the source', () => {
    render(<PhotoGallery photos={[photo]} category="CULTURE" placeName="Phố cổ Hội An" />)

    expect(screen.getByRole('img', { name: 'Phố cổ Hội An' }).getAttribute('src')).toBe(
      photo.displayUrl,
    )
    expect(screen.getByText(/Nguyễn A/)).toBeTruthy()
    expect(screen.getByRole('link', { name: 'CC BY-SA 4.0' }).getAttribute('href')).toBe(
      photo.licenseUrl,
    )
    expect(screen.getByRole('link', { name: 'Nguồn' }).getAttribute('href')).toBe(photo.sourceUrl)
  })

  it('(b) shows the default picture of the first category without credits', () => {
    render(<PhotoGallery photos={[]} category="CULTURE" placeName="Phố cổ Hội An" />)

    expect(screen.getByRole('img', { name: 'Phố cổ Hội An' }).getAttribute('src')).toBe(
      cultureDefault,
    )
    expect(cultureDefault).not.toBe(beachDefault)
    expect(screen.queryByRole('link')).toBeNull()
    expect(screen.queryByText(/Ảnh:/)).toBeNull()
  })

  it('(c) falls back to the default picture when the image fails to load', () => {
    render(<PhotoGallery photos={[photo]} category="BEACH" placeName="Mỹ Khê" />)

    fireEvent.error(screen.getByRole('img', { name: 'Mỹ Khê' }))

    expect(screen.getByRole('img', { name: 'Mỹ Khê' }).getAttribute('src')).toBe(beachDefault)
    expect(screen.queryByText(/Nguyễn A/)).toBeNull()
    expect(screen.queryByRole('link')).toBeNull()
  })

  it('names other licences the way people read them', () => {
    render(
      <PhotoGallery photos={[{ ...photo, license: 'CC0-1.0' }]} category="CAFE" placeName="Quán" />,
    )

    expect(screen.getByRole('link', { name: 'CC0 1.0' })).toBeTruthy()
  })
})
