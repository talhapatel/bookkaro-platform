import { describe, expect, it } from 'vitest'
import { initialSelection, MAX_SEATS, seatSelectionReducer as reduce } from './seatSelection'

const seat = (id, status = 'AVAILABLE') => ({ id, status })

describe('seat selection', () => {
  it('toggles an available seat on and off', () => {
    const one = reduce(initialSelection, { type: 'toggle', seat: seat(1) })
    expect(one.seatIds).toEqual([1])
    expect(reduce(one, { type: 'toggle', seat: seat(1) }).seatIds).toEqual([])
  })

  it('ignores booked or held seats', () => {
    expect(reduce(initialSelection, { type: 'toggle', seat: seat(1, 'BOOKED') })).toBe(initialSelection)
  })

  it('stops at the maximum', () => {
    let state = initialSelection
    for (let i = 0; i < MAX_SEATS + 1; i++) state = reduce(state, { type: 'toggle', seat: seat(i) })
    expect(state.seatIds).toHaveLength(MAX_SEATS)
    expect(state.error).toMatch(/up to/)
  })

  it('drops seats that became unavailable', () => {
    const state = { seatIds: [1, 2], error: null }
    const next = reduce(state, { type: 'drop-unavailable', availableIds: [2, 3] })
    expect(next.seatIds).toEqual([2])
    expect(next.error).toMatch(/taken/)
  })
})
