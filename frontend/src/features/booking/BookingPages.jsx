import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { get } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { Alert, Badge, EmptyState, ErrorState, Spinner, statusTone } from '../../shared/components/ui'
import { dateTime, money, titleCase } from '../../shared/utils/format'
import { useBooking, useCancelBooking, useMyBookings } from './api'

export function MyBookingsPage() {
  const { data, isLoading, error, refetch } = useMyBookings()
  if (isLoading) return <Spinner />
  if (error) return <ErrorState error={error} onRetry={refetch} />
  return (
    <div className="mx-auto max-w-4xl px-4 py-8">
      <h1 className="text-2xl font-bold text-ink">My bookings</h1>
      {data.length === 0 && <EmptyState icon="🎟️" title="No bookings yet"><Link className="text-brand-600" to="/">Find a movie</Link></EmptyState>}
      <div className="mt-6 space-y-3">
        {data.map((b) => (
          <Link key={b.id} to={b.status === 'PENDING_PAYMENT' ? `/checkout/${b.id}` : `/bookings/${b.id}`}
                className="card flex items-center justify-between gap-4 p-4 hover:border-brand-500">
            <div>
              <p className="font-semibold text-ink">{b.movieTitle}</p>
              <p className="text-sm text-slate-500">{b.venueName} · {dateTime(b.showTime)}</p>
              <p className="text-xs text-slate-400">{b.seats.map((s) => s.label).join(', ')} · {b.bookingRef}</p>
            </div>
            <div className="text-right">
              <Badge tone={statusTone(b.status)}>{titleCase(b.status)}</Badge>
              <p className="mt-1 text-sm font-semibold">{money(b.price.total)}</p>
            </div>
          </Link>
        ))}
      </div>
    </div>
  )
}

/** The e-ticket. A decorative "QR" pattern is drawn from the booking reference. */
export function BookingDetailsPage() {
  const { bookingId } = useParams()
  const [params] = useSearchParams()
  const { data: b, isLoading, error } = useBooking(bookingId)
  const { data: quote } = useQuery({
    queryKey: keys.refundQuote(bookingId),
    queryFn: () => get(`/bookings/${bookingId}/refund-quote`),
    enabled: b?.status === 'CONFIRMED',
  })
  const { data: payments = [] } = useQuery({ queryKey: keys.payments(bookingId), queryFn: () => get('/payments', { bookingId }) })
  const cancel = useCancelBooking(bookingId)
  const [confirming, setConfirming] = useState(false)

  if (isLoading) return <Spinner />
  if (error) return <ErrorState error={error} />

  return (
    <div className="mx-auto max-w-3xl px-4 py-8">
      {params.get('new') && b.status === 'CONFIRMED' && (
        <div className="mb-4"><Alert tone="success">🎉 Booking confirmed! Your e-ticket was also sent by email and SMS (see the backend logs).</Alert></div>
      )}
      <div className="card overflow-hidden">
        <div className="bg-ink p-6 text-white">
          <div className="flex items-start justify-between">
            <div>
              <h1 className="text-2xl font-black">{b.movieTitle}</h1>
              <p className="text-slate-300">{b.venueName} · {b.screenName}</p>
              <p className="mt-1 font-semibold">{dateTime(b.showTime)}</p>
            </div>
            <Badge tone={statusTone(b.status)}>{titleCase(b.status)}</Badge>
          </div>
        </div>
        <div className="grid gap-6 p-6 sm:grid-cols-[1fr_140px]">
          <div className="space-y-3">
            <div><p className="label">Seats</p><p className="text-lg font-bold">{b.seats.map((s) => s.label).join(', ')}</p>
              <p className="text-xs text-slate-500">{[...new Set(b.seats.map((s) => titleCase(s.category)))].join(', ')}</p></div>
            <div><p className="label">Booking ID</p><p className="font-mono text-lg font-bold tracking-wider">{b.bookingRef}</p></div>
            <div><p className="label">Amount</p><p>{money(b.price.total)}{b.price.appliedCoupon && <span className="text-xs text-emerald-600"> (coupon {b.price.appliedCoupon})</span>}</p></div>
            {b.statusReason && <p className="text-sm text-slate-500">{b.statusReason}</p>}
            {b.refundAmount != null && <p className="text-sm font-semibold text-emerald-700">Refund: {money(b.refundAmount)}</p>}
          </div>
          {b.status === 'CONFIRMED' && <TicketPattern seed={b.bookingRef} />}
        </div>
        {b.status === 'CONFIRMED' && quote && (
          <div className="border-t border-dashed border-slate-300 p-6">
            {cancel.error && <div className="mb-3"><Alert>{cancel.error.message}</Alert></div>}
            {quote.cancellable ? (
              confirming ? (
                <div className="flex flex-wrap items-center gap-3">
                  <span className="text-sm">Cancel and get <b>{money(quote.amount)}</b> back ({quote.percent}%)?</span>
                  <button className="btn-primary" disabled={cancel.isPending} onClick={() => cancel.mutate()}>Yes, cancel</button>
                  <button className="btn-ghost" onClick={() => setConfirming(false)}>Keep booking</button>
                </div>
              ) : (
                <button className="btn-outline" onClick={() => setConfirming(true)}>Cancel booking · {quote.message}</button>
              )
            ) : <p className="text-sm text-slate-500">{quote.message}</p>}
          </div>
        )}
      </div>
      {payments.length > 0 && (
        <div className="card mt-6 p-6">
          <p className="label">Payment attempts</p>
          <ul className="mt-2 divide-y divide-slate-100 text-sm">
            {payments.map((p) => (
              <li key={p.id} className="flex justify-between py-2">
                <span>{p.instrument ?? p.method} {p.failureReason && <span className="text-red-600">· {p.failureReason}</span>}</span>
                <Badge tone={p.status === 'SUCCEEDED' ? 'green' : p.status === 'REFUNDED' ? 'amber' : 'red'}>{titleCase(p.status)}</Badge>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}

function TicketPattern({ seed }) {
  const start = [...seed].reduce((h, c) => (h * 31 + c.charCodeAt(0)) >>> 0, 7)
  const cells = []
  for (let i = 0, h = start; i < 121; i++) {
    h = (h * 1103515245 + 12345) >>> 0
    cells.push(h % 3 === 0)
  }
  return (
    <div className="grid h-36 w-36 grid-cols-11 gap-px rounded-lg border-4 border-ink bg-white p-1" aria-label="Ticket code">
      {cells.map((on, i) => <span key={i} className={on ? 'bg-ink' : ''} />)}
    </div>
  )
}
