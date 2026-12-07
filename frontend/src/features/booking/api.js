import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { get, newIdempotencyKey, post } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'

/** Live seat map: polled every 10s so seats taken by others turn grey without a reload. */
export const useSeatMap = (showId) =>
  useQuery({ queryKey: keys.seatMap(showId), queryFn: () => get(`/shows/${showId}/seat-map`), refetchInterval: 10_000, staleTime: 0 })

export const usePricePreview = (showId, seatIds, couponCode) =>
  useQuery({
    queryKey: ['price-preview', showId, seatIds, couponCode],
    queryFn: () => post('/bookings/price-preview', { showId: Number(showId), seatIds, couponCode: couponCode || null }),
    enabled: seatIds.length > 0,
    placeholderData: (prev) => prev,
  })

export const useBooking = (id, options = {}) =>
  useQuery({ queryKey: keys.booking(String(id)), queryFn: () => get(`/bookings/${id}`), ...options })

export const useMyBookings = () => useQuery({ queryKey: keys.bookings, queryFn: () => get('/bookings') })

/**
 * Hold seats. The Idempotency-Key is created ONCE per click; axios retries or a double click
 * send the same key, so the server returns the same booking instead of creating two.
 */
export function useHoldSeats() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ showId, seatIds, couponCode, idempotencyKey = newIdempotencyKey() }) =>
      post('/bookings', { showId: Number(showId), seatIds, couponCode: couponCode || null }, { 'Idempotency-Key': idempotencyKey }),
    onSuccess: (booking) => {
      queryClient.setQueryData(keys.booking(String(booking.id)), booking)
      queryClient.invalidateQueries({ queryKey: keys.seatMap(String(booking.showId)) })
    },
  })
}

export function useCancelBooking(id) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => post(`/bookings/${id}/cancel`),
    onSuccess: (booking) => {
      queryClient.setQueryData(keys.booking(String(id)), booking)
      queryClient.invalidateQueries({ queryKey: keys.bookings })
      queryClient.invalidateQueries({ queryKey: keys.notifications })
    },
  })
}
