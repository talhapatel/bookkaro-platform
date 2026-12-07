import { QueryClient } from '@tanstack/react-query'

/**
 * TanStack Query = server-state cache for the browser: deduplicates requests, caches results,
 * refetches in the background and gives every screen loading/error states for free.
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: (count, error) => error?.status >= 500 && count < 2, // never retry 4xx
      refetchOnWindowFocus: false,
    },
  },
})

/** Query keys in one place, so invalidation never misses a typo. */
export const keys = {
  cities: ['cities'],
  movies: (filters) => ['movies', filters],
  movie: (id) => ['movie', id],
  showtimes: (movieId, city, date) => ['showtimes', movieId, city, date],
  show: (id) => ['show', id],
  seatMap: (showId) => ['seat-map', showId],
  offers: ['offers'],
  bookings: ['bookings'],
  booking: (id) => ['booking', id],
  refundQuote: (id) => ['refund-quote', id],
  payments: (bookingId) => ['payments', bookingId],
  notifications: ['notifications'],
  assistantStatus: ['assistant-status'],
  adminStats: ['admin-stats'],
  venues: (city) => ['venues', city],
  screens: (venueId) => ['screens', venueId],
  adminShows: (date, venueId) => ['admin-shows', date, venueId],
}
