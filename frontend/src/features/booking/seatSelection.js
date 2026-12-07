/**
 * Seat selection as a PURE reducer: (state, action) -> new state.
 * No React, no API -> trivial to unit test (see seatSelection.test.js).
 */
export const MAX_SEATS = 10

export const initialSelection = { seatIds: [], error: null }

export function seatSelectionReducer(state, action) {
  switch (action.type) {
    case 'toggle': {
      const { seat } = action
      if (seat.status !== 'AVAILABLE') return state
      if (state.seatIds.includes(seat.id)) {
        return { seatIds: state.seatIds.filter((id) => id !== seat.id), error: null }
      }
      if (state.seatIds.length >= MAX_SEATS) {
        return { ...state, error: `You can select up to ${MAX_SEATS} seats` }
      }
      return { seatIds: [...state.seatIds, seat.id], error: null }
    }
    case 'clear':
      return initialSelection
    case 'drop-unavailable': {
      // seat map refreshed: someone else took a seat we had selected
      const available = new Set(action.availableIds)
      const kept = state.seatIds.filter((id) => available.has(id))
      return kept.length === state.seatIds.length
        ? state
        : { seatIds: kept, error: 'Some seats you picked were just taken by someone else' }
    }
    default:
      return state
  }
}
