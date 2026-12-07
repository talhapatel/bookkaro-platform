import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { Navigate, useNavigate, useParams, useSearchParams } from 'react-router'
import { get, newIdempotencyKey, post } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { Alert, ErrorState, Spinner } from '../../shared/components/ui'
import { useCountdown } from '../../shared/hooks/useCountdown'
import { dateTime, money } from '../../shared/utils/format'
import { useAuth } from '../auth/AuthContext'
import { useBooking } from '../booking/api'
import { openRazorpay, redirectToStripe } from './providers'

const METHOD_LABELS = { UPI: '📱 UPI', CARD: '💳 Card', RAZORPAY: '🟦 Razorpay', STRIPE: '🟪 Stripe' }

const TEST_CARDS = [
  { label: 'Success', number: '4111 1111 1111 1111' },
  { label: 'Declined', number: '4000 0000 0000 0002' },
]

/**
 * Checkout. Paying is a dance with the backend:
 *  1. POST /payments
 *     - sandbox CARD/UPI -> SUCCEEDED / FAILED immediately
 *     - RAZORPAY -> INITIATED + order -> popup -> POST /payments/{id}/razorpay/verify (signature check)
 *     - STRIPE   -> INITIATED + url   -> redirect -> back here with ?paymentId -> POST /payments/{id}/refresh
 *  2. the booking turns CONFIRMED a moment later (PaymentSucceeded event on Kafka -> booking-service),
 *     so we poll the booking until it does. That is "eventual consistency" seen from the UI.
 */
export function CheckoutPage() {
  const { bookingId } = useParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { user } = useAuth()
  const [params, setParams] = useSearchParams()
  const [method, setMethod] = useState('UPI')
  const [notice, setNotice] = useState(null)
  const { data: options = [] } = useQuery({ queryKey: ['payment-options'], queryFn: () => get('/payments/options'), staleTime: 300_000 })
  const [cardNumber, setCardNumber] = useState(TEST_CARDS[0].number)
  const [upiId, setUpiId] = useState('success@bookkaro')
  const [awaitingConfirmation, setAwaitingConfirmation] = useState(false)
  const idempotencyKey = useRef(newIdempotencyKey())

  const { data: booking, isLoading, error } = useBooking(bookingId, {
    refetchInterval: (query) => (awaitingConfirmation && query.state.data?.status === 'PENDING_PAYMENT' ? 1000 : false),
  })
  const secondsLeft = useCountdown(booking?.holdExpiresAt)

  const pay = useMutation({
    mutationFn: () => post('/payments', { bookingId: Number(bookingId), method, cardNumber: method === 'CARD' ? cardNumber : null, upiId: method === 'UPI' ? upiId : null },
      { 'Idempotency-Key': idempotencyKey.current }),
    onSuccess: async (payment) => {
      idempotencyKey.current = newIdempotencyKey() // next attempt is a NEW payment
      queryClient.invalidateQueries({ queryKey: keys.notifications })
      if (payment.status === 'SUCCEEDED') setAwaitingConfirmation(true)
      if (payment.status !== 'INITIATED' || !payment.checkout) return
      if (payment.checkout.provider === 'stripe') {
        redirectToStripe(payment.checkout)
        return
      }
      try {
        const signed = await openRazorpay(payment.checkout, user)
        const verified = await post(`/payments/${payment.id}/razorpay/verify`, signed)
        if (verified.status === 'SUCCEEDED') setAwaitingConfirmation(true)
      } catch (e) {
        setNotice(e.message)
      }
    },
    onError: () => { idempotencyKey.current = newIdempotencyKey() },
  })

  // Back from Stripe: ask our server (which asks Stripe) whether the payment went through.
  const returnedPaymentId = params.get('paymentId')
  const cancelled = params.get('cancelled')
  useEffect(() => {
    if (!returnedPaymentId || cancelled) return undefined
    let attempts = 0
    let stopped = false
    const check = async () => {
      attempts += 1
      try {
        const payment = await post(`/payments/${returnedPaymentId}/refresh`)
        if (payment.status === 'SUCCEEDED') {
          setAwaitingConfirmation(true)
          setParams({}, { replace: true })
          return
        }
        if (payment.status === 'FAILED') {
          setNotice(payment.failureReason ?? 'Payment failed')
          return
        }
      } catch (e) {
        setNotice(e.message)
        return
      }
      if (!stopped && attempts < 10) setTimeout(check, 3000)
      else if (!stopped) setNotice('Still waiting for Stripe. Your booking will update automatically once Stripe confirms.')
    }
    check()
    return () => { stopped = true }
  }, [returnedPaymentId, cancelled, setParams])

  useEffect(() => {
    if (booking?.status === 'CONFIRMED') navigate(`/bookings/${booking.id}?new=1`, { replace: true })
  }, [booking, navigate])

  if (isLoading) return <Spinner />
  if (error) return <ErrorState error={error} />
  if (booking.status === 'CANCELLED') return <Navigate to={`/bookings/${booking.id}`} replace />

  const expired = booking.status === 'EXPIRED' || (secondsLeft === 0 && booking.status === 'PENDING_PAYMENT')
  const mm = String(Math.floor(secondsLeft / 60)).padStart(2, '0')
  const ss = String(secondsLeft % 60).padStart(2, '0')

  return (
    <div className="mx-auto grid max-w-5xl gap-6 px-4 py-8 md:grid-cols-[1fr_360px]">
      <section className="card p-6">
        <div className="flex items-center justify-between">
          <h1 className="text-xl font-bold text-ink">Payment</h1>
          {!expired && <span className={`font-mono text-sm font-bold ${secondsLeft < 60 ? 'text-red-600' : 'text-slate-600'}`}>⏱ {mm}:{ss}</span>}
        </div>
        {expired ? (
          <div className="mt-6 space-y-4">
            <Alert tone="warn">Your seat hold expired and the seats were released. Please choose seats again.</Alert>
            <button className="btn-primary" onClick={() => navigate(`/shows/${booking.showId}/seats`)}>Select seats again</button>
          </div>
        ) : (
          <form className="mt-6 space-y-5" onSubmit={(e) => { e.preventDefault(); setNotice(null); pay.mutate() }}>
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
              {(options.length ? options.map((o) => o.method) : ['UPI', 'CARD']).map((m) => (
                <button type="button" key={m} onClick={() => setMethod(m)}
                        className={`btn border ${method === m ? 'border-brand-600 bg-brand-50 text-brand-700' : 'border-slate-300'}`}>
                  {METHOD_LABELS[m] ?? m}
                </button>
              ))}
            </div>
            {(method === 'RAZORPAY' || method === 'STRIPE') ? (
              <div className="rounded-lg bg-slate-50 p-3 text-sm text-slate-600">
                <p className="font-semibold">{options.find((o) => o.method === method)?.label}</p>
                <p>{method === 'RAZORPAY' ? 'A Razorpay window opens on this page.' : 'You will be redirected to Stripe and brought back here.'}</p>
                <p className="mt-1 text-xs text-slate-400">Test: {options.find((o) => o.method === method)?.testHint}</p>
              </div>
            ) : method === 'UPI' ? (
              <div>
                <label className="label" htmlFor="upi">UPI ID</label>
                <input id="upi" className="input" value={upiId} onChange={(e) => setUpiId(e.target.value)} />
                <p className="mt-1 text-xs text-slate-400">Test: success@bookkaro (pays) · failure@bookkaro (declines)</p>
              </div>
            ) : (
              <div>
                <label className="label" htmlFor="card">Card number</label>
                <input id="card" className="input font-mono" value={cardNumber} onChange={(e) => setCardNumber(e.target.value)} />
                <div className="mt-2 flex gap-2">
                  {TEST_CARDS.map((c) => (
                    <button type="button" key={c.number} className="chip border-slate-300" onClick={() => setCardNumber(c.number)}>{c.label} card</button>
                  ))}
                </div>
              </div>
            )}
            {pay.data?.status === 'FAILED' && <Alert>{pay.data.failureReason}. Your seats are still held - try again.</Alert>}
            {pay.error && <Alert>{pay.error.message}</Alert>}
            {(notice || cancelled) && (
              <Alert tone="warn">{notice ?? 'Stripe payment cancelled. Your seats are still held - choose a payment method.'}</Alert>
            )}
            {awaitingConfirmation && <Alert tone="success">Payment received! Confirming your seats...</Alert>}
            <button className="btn-primary w-full py-3 text-base" disabled={pay.isPending || awaitingConfirmation}>
              {pay.isPending ? 'Processing...' : `Pay ${money(booking.price.total)}`}
            </button>
          </form>
        )}
      </section>

      <aside className="card h-fit p-6">
        <p className="label">Booking summary</p>
        <h2 className="text-lg font-bold text-ink">{booking.movieTitle}</h2>
        <p className="text-sm text-slate-500">{booking.venueName} · {booking.screenName}</p>
        <p className="text-sm text-slate-500">{dateTime(booking.showTime)}</p>
        <p className="mt-3 text-sm font-semibold">{booking.seats.map((s) => s.label).join(', ')}</p>
        <dl className="mt-4 space-y-1 border-t border-dashed border-slate-300 pt-4 text-sm">
          <Row label="Tickets" value={money(booking.price.subtotal)} />
          <Row label="Convenience fee" value={money(booking.price.convenienceFee)} />
          <Row label="GST on fee (18%)" value={money(booking.price.tax)} />
          {Number(booking.price.discount) > 0 && <Row label={`Discount (${booking.price.appliedCoupon})`} value={`− ${money(booking.price.discount)}`} green />}
          <div className="flex justify-between border-t border-slate-200 pt-2 text-base font-bold"><dt>Total</dt><dd>{money(booking.price.total)}</dd></div>
        </dl>
        <p className="mt-3 text-xs text-slate-400">Ref {booking.bookingRef}</p>
      </aside>
    </div>
  )
}

function Row({ label, value, green }) {
  return <div className={`flex justify-between ${green ? 'text-emerald-600' : 'text-slate-600'}`}><dt>{label}</dt><dd>{value}</dd></div>
}
