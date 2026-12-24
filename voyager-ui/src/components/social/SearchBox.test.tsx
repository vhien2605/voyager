import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, useLocation, useNavigate } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SearchBox } from '@/components/social/SearchBox'

function Place() {
  const { pathname, search, key } = useLocation()
  const navigate = useNavigate()
  return (
    <>
      <output>{pathname + decodeURIComponent(search)}</output>
      <span data-testid="key">{key}</span>
      <button onClick={() => void navigate('/u/an')}>away</button>
      <button onClick={() => void navigate(-1)}>back</button>
    </>
  )
}
const open = (path: string) =>
  render(
    <MemoryRouter initialEntries={['/friends', path]} initialIndex={1}>
      <SearchBox className="" />
      <Place />
    </MemoryRouter>,
  )
const box = () => screen.getByRole<HTMLInputElement>('searchbox')
const type = (value: string) => fireEvent.change(box(), { target: { value } })
const place = () => screen.getByRole('status').textContent

describe('SearchBox', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('opens the results from any page once typing stops', () => {
    open('/')
    type('a')
    type('ánh')
    expect(place()).toBe('/')

    act(() => vi.advanceTimersByTime(300))

    expect(place()).toBe('/people?q=ánh')
    expect(box().value).toBe('ánh')
  })

  it('searches at once on Enter', () => {
    open('/')
    type('@an')
    fireEvent.submit(screen.getByRole('search'))

    expect(place()).toBe('/people?q=@an')
  })

  it('stays put for a single character, and clears the results when emptied', () => {
    open('/')
    type('a')
    act(() => vi.advanceTimersByTime(300))
    expect(place()).toBe('/')
    cleanup()

    open('/people?q=an')
    type('')
    act(() => vi.advanceTimersByTime(300))
    expect(place()).toBe('/people')
  })

  it('follows the address when the user goes back', () => {
    open('/people?q=an')
    expect(box().value).toBe('an')

    fireEvent.click(screen.getByText('back'))

    expect(box().value).toBe('')
  })

  it('does not pull the user back after they went elsewhere', () => {
    open('/')
    type('an')
    fireEvent.click(screen.getByText('away'))

    act(() => vi.advanceTimersByTime(300))

    expect(place()).toBe('/u/an')
  })

  it('asks again when Enter is pressed on the same words', () => {
    open('/people?q=an')
    const before = screen.getByTestId('key').textContent

    fireEvent.submit(screen.getByRole('search'))

    expect(place()).toBe('/people?q=an')
    expect(screen.getByTestId('key').textContent).not.toBe(before)
  })
})
