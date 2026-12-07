/** Tiny UI kit: consistent loading, error and empty states everywhere. */

export function Spinner({ label = 'Loading...' }) {
  return (
    <div className="flex items-center justify-center gap-3 py-16 text-slate-500" role="status">
      <span className="h-5 w-5 animate-spin rounded-full border-2 border-slate-300 border-t-brand-600" />
      <span className="text-sm">{label}</span>
    </div>
  )
}

export function ErrorState({ error, onRetry }) {
  return (
    <div className="card mx-auto my-10 max-w-lg p-6 text-center">
      <p className="text-3xl">😕</p>
      <p className="mt-2 font-semibold text-slate-800">{error?.message ?? 'Something went wrong'}</p>
      {error?.code && <p className="mt-1 text-xs text-slate-400">code: {error.code}</p>}
      {onRetry && <button className="btn-outline mt-4" onClick={onRetry}>Try again</button>}
    </div>
  )
}

export function EmptyState({ icon = '🎬', title, children }) {
  return (
    <div className="mx-auto my-10 max-w-md text-center text-slate-500">
      <p className="text-4xl">{icon}</p>
      <p className="mt-3 font-semibold text-slate-700">{title}</p>
      <div className="mt-1 text-sm">{children}</div>
    </div>
  )
}

export function Alert({ tone = 'error', children }) {
  const tones = {
    error: 'border-red-200 bg-red-50 text-red-700',
    success: 'border-emerald-200 bg-emerald-50 text-emerald-700',
    info: 'border-sky-200 bg-sky-50 text-sky-700',
    warn: 'border-amber-200 bg-amber-50 text-amber-800',
  }
  return <div className={`rounded-lg border px-3 py-2 text-sm ${tones[tone]}`} role="alert">{children}</div>
}

export function Badge({ children, tone = 'slate' }) {
  const tones = {
    slate: 'border-slate-200 bg-slate-100 text-slate-700',
    green: 'border-emerald-200 bg-emerald-50 text-emerald-700',
    amber: 'border-amber-200 bg-amber-50 text-amber-700',
    red: 'border-red-200 bg-red-50 text-red-700',
    brand: 'border-brand-100 bg-brand-50 text-brand-700',
  }
  return <span className={`chip ${tones[tone]}`}>{children}</span>
}

export const statusTone = (status) =>
  ({ CONFIRMED: 'green', PENDING_PAYMENT: 'amber', CANCELLED: 'red', EXPIRED: 'slate' })[status] ?? 'slate'
