import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import beachDefault from '@/assets/places/default-beach.svg'
import cultureDefault from '@/assets/places/default-culture.svg'
import villageDefault from '@/assets/places/default-village.svg'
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

const gallery = ['A', 'B', 'C'].map((k): PlacePhoto => ({
  ...photo,
  thumbnailUrl: `http://cdn/${k}-thumb.webp`,
  displayUrl: `http://cdn/${k}.webp`,
  author: `Tác giả ${k}`,
  sourceUrl: `https://commons.wikimedia.org/wiki/File:${k}.jpg`,
}))

const big = () => screen.getByRole('img', { name: 'Lô Lô Chải' })
const shows = (k: string) => {
  expect(big().getAttribute('src')).toBe(`http://cdn/${k}.webp`)
  expect(screen.getByText(new RegExp(`Tác giả ${k}`))).toBeTruthy()
}
const thumb = (i: number, n = 3) => screen.getByRole('button', { name: `Ảnh ${i} / ${n}` })

/** TC-019 (place-coverage): gallery hiện mọi ảnh, ghi công ảnh đang chọn (FR-012, ADR-025). */
describe('PhotoGallery with many photos', () => {
  afterEach(cleanup)
  const renderGallery = (photos = gallery) =>
    render(<PhotoGallery photos={photos} category="VILLAGE" placeName="Lô Lô Chải" />)

  it('shows the first photo, its credit and one button per photo', () => {
    renderGallery()

    shows('A')
    expect([1, 2, 3].map((i) => thumb(i).getAttribute('aria-current'))).toEqual([
      'true',
      null,
      null,
    ])
  })

  it('switches to the photo whose button is pressed', () => {
    renderGallery()

    fireEvent.click(thumb(2))

    shows('B')
    expect(screen.queryByText(/Tác giả A/)).toBeNull()
    expect(thumb(2).getAttribute('aria-current')).toBe('true')
    expect(thumb(1).getAttribute('aria-current')).toBeNull()
  })

  it('moves forwards and backwards around the ends', () => {
    renderGallery()
    const next = screen.getByRole('button', { name: 'Ảnh sau' })
    const previous = screen.getByRole('button', { name: 'Ảnh trước' })

    fireEvent.click(next)
    fireEvent.click(next)
    shows('C')
    fireEvent.click(next)
    shows('A')
    fireEvent.click(previous)
    shows('C')
  })

  it('selects with Enter or Space on a thumbnail button', () => {
    renderGallery()

    fireEvent.keyDown(thumb(3), { key: 'Enter' })
    shows('C')
    fireEvent.keyDown(thumb(2), { key: ' ' })
    shows('B')
    fireEvent.keyDown(thumb(1), { key: 'a' })
    shows('B')
  })

  it('drops a photo that fails to load and shows the next one', () => {
    renderGallery()
    fireEvent.click(thumb(2))

    fireEvent.error(big())

    shows('C')
    expect(screen.getAllByRole('button', { name: /^Ảnh \d \/ 2$/ })).toHaveLength(2)
    expect(screen.queryByText(/Tác giả B/)).toBeNull()
  })

  it('shows no thumbnails or arrows for a single photo', () => {
    renderGallery([gallery[0]])

    shows('A')
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('falls back to the category picture when every photo fails', () => {
    renderGallery()

    fireEvent.error(big())
    fireEvent.error(big())
    fireEvent.error(big())

    expect(big().getAttribute('src')).toBe(villageDefault)
    expect(screen.queryByText(/Ảnh:/)).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('loads thumbnails lazily from thumbnailUrl', () => {
    const { container } = renderGallery()

    const thumbs = [...container.querySelectorAll('button img')]
    expect(thumbs.map((img) => img.getAttribute('src'))).toEqual(gallery.map((p) => p.thumbnailUrl))
    expect(thumbs.every((img) => img.getAttribute('loading') === 'lazy')).toBe(true)
  })
})
