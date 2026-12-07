import { useCallback, useEffect, useReducer, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { newIdempotencyKey } from '../../shared/api/http'
import { Alert, ErrorState, Spinner } from '../../shared/components/ui'
import { dateTime, money } from '../../shared/utils/format'
import { useAuth } from '../auth/AuthContext'
import { useHoldSeats, usePricePreview, useSeatMap } from './api'
import { SeatMap } from './SeatMap'
import { initialSelection, seatSelectionReducer } from './seatSelection'

export function SeatSelectionPage() {
  const { showId } = useParams()
  const navigate = useNavigate()
  const { user } = useAuth()
  const { data: seatMap, isLoading, error, refetch } = useSeatMap(showId)
  const [selection, dispatch] = useReducer(seatSelectionReducer, initialSelection)
  const [coupon, setCoupon] = useState('')
  const [appliedCoupon, setAppliedCoupon] = useState('')
  const { data: price } = usePricePreview(showId, selection.seatIds, appliedCoupon)
  const hold = useHoldSeats()
  const idempotencyKey = useRef(newIdempotencyKey()) // one key per "Proceed" intent
  // useCallback: the SAME function object on every render, so the memoized seats below are not re-rendered.
  // (dispatch from useReducer never changes, hence the empty dependency list.)
  const toggleSeat = useCallback((seat) => dispatch({ type: 'toggle', seat }), [])

  // When the seat map refreshes, deselect seats someone else just took.
  useEffect(() => {
    if (!seatMap) return
    const available = seatMap.rows.flatMap((r) => r.seats).filter((s) => s.status === 'AVAILABLE').map((s) => s.id)
    dispatch({ type: 'drop-unavailable', availableIds: available })
  }, [seatMap])

  if (isLoading) return <Spinner label="Loading seat layout..." />
  if (error) return <ErrorState error={error} onRetry={refetch} />

  const labels = seatMap.rows.flatMap((r) => r.seats).filter((s) => selection.seatIds.includes(s.id)).map((s) => s.label)

  const proceed = () => {
    if (!user) {
      navigate('/login', { state: { from: `/shows/${showId}/seats` } })
      return
    }
    hold.mutate(
      { showId, seatIds: selection.seatIds, couponCode: appliedCoupon, idempotencyKey: idempotencyKey.current },
      {
        onSuccess: (booking) => navigate(`/checkout/${booking.id}`),
        onError: (e) => {
          idempotencyKey.current = newIdempotencyKey()
          if (e.code === 'SEATS_UNAVAILABLE') refetch()
        },
      },
    )
  }

  return (
    <div className="pb-40">
      <div className="border-b border-slate-200 bg-white">
        <div className="mx-auto max-w-6xl px-4 py-4">
          <h1 className="text-xl font-bold text-ink">{seatMap.movieTitle}</h1>
          <p className="text-sm text-slate-500">{seatMap.venueName} · {seatMap.screenName} · {dateTime(seatMap.startTime)}</p>
        </div>
      </div>
      <div className="mx-auto max-w-6xl px-4 py-6">
        {!seatMap.bookable && <Alert tone="warn">Booking for this show is closed.</Alert>}
        {selection.error && <div className="mb-3"><Alert tone="warn">{selection.error}</Alert></div>}
        {hold.error && <div className="mb-3"><Alert>{hold.error.message}</Alert></div>}
        <SeatMap seatMap={seatMap} selectedIds={selection.seatIds} onToggle={toggleSeat} />
      </div>

      {selection.seatIds.length > 0 && (
        <div className="fixed inset-x-0 bottom-0 z-30 border-t border-slate-200 bg-white/95 shadow-2xl backdrop-blur">
          <div className="mx-auto grid max-w-6xl items-center gap-4 px-4 py-4 md:grid-cols-[1fr_auto_auto]">
            <div>
              <p className="text-sm font-semibold text-ink">{labels.join(', ')}</p>
              {price && (
                <p className="text-xs text-slate-500">
                  Tickets {money(price.subtotal)} + fees {money(Number(price.convenienceFee) + Number(price.tax))}
                  {Number(price.discount) > 0 && <span className="text-emerald-600"> − {money(price.discount)}</span>}
                </p>
              )}
              {price?.couponMessage && <p className="text-xs text-brand-700">{price.couponMessage}</p>}
            </div>
            <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); setAppliedCoupon(coupon.trim().toUpperCase()) }}>
              <input className="input w-32 uppercase" placeholder="Coupon" value={coupon} onChange={(e) => setCoupon(e.target.value)} />
              <button className="btn-outline">Apply</button>
            </form>
            <button className="btn-primary px-8 py-3" onClick={proceed} disabled={hold.isPending || !seatMap.bookable}>
              {hold.isPending ? 'Holding seats...' : `Pay ${price ? money(price.total) : ''}`}
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
