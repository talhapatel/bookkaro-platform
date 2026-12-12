import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Badge } from '../../../shared/components/ui'
import { useToast } from '../../../shared/components/Toaster'
import { money, time } from '../../../shared/utils/format'
import { adminApi, adminKeys } from '../api'

/** KPIs + today's shows (cancel a show -> every booking is refunded via events). */
export function DashboardTab({ readOnly = false }) {
  return (
    <>
      {!readOnly && <Stats />}
      <ShowsOfDay readOnly={readOnly} />
    </>
  )
}

function Stats() {
  const { data } = useQuery({ queryKey: adminKeys.stats, queryFn: adminApi.stats, refetchInterval: 10_000 })
  const tiles = [
    ['Confirmed', data?.confirmed], ['Awaiting payment', data?.pending], ['Cancelled', data?.cancelled],
    ['Expired holds', data?.expired], ['Revenue', data ? money(data.revenue) : undefined],
  ]
  return (
    <div className="grid grid-cols-2 gap-4 md:grid-cols-5">
      {tiles.map(([label, value]) => (
        <div key={label} className="card p-4"><p className="label">{label}</p><p className="text-2xl font-bold text-ink">{value ?? '–'}</p></div>
      ))}
    </div>
  )
}

function ShowsOfDay({ readOnly }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10))
  const { data: shows = [] } = useQuery({ queryKey: adminKeys.shows(date), queryFn: () => adminApi.showsOn(date) })
  const cancel = useMutation({
    mutationFn: (id) => adminApi.cancelShow(id, 'Technical issue at the cinema'),
    onSuccess: () => {
      toast('Show cancelled - all bookings are being refunded', 'success')
      queryClient.invalidateQueries({ queryKey: ['admin-shows'] })
    },
    onError: (e) => toast(e.message, 'error'),
  })
  return (
    <div className="card p-6">
      <div className="flex items-center justify-between">
        <h2 className="font-bold text-ink">Shows on</h2>
        <input className="input w-44" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
      </div>
      <div className="mt-4 max-h-96 overflow-y-auto">
        <table className="w-full text-left text-sm">
          <thead className="text-xs uppercase text-slate-400"><tr><th className="py-2">Time</th><th>Movie</th><th>Cinema</th><th>Status</th><th /></tr></thead>
          <tbody className="divide-y divide-slate-100">
            {shows.map((s) => (
              <tr key={s.showId}>
                <td className="py-2">{time(s.startTime)}</td>
                <td>{s.movieTitle}</td>
                <td className="text-slate-500">{s.venueName} · {s.screenName}</td>
                <td><Badge tone={s.status === 'SCHEDULED' ? 'green' : 'red'}>{s.status}</Badge></td>
                <td className="text-right">
                  {!readOnly && s.status === 'SCHEDULED' && <button className="btn-ghost text-xs text-red-600" onClick={() => cancel.mutate(s.showId)}>Cancel show</button>}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {shows.length === 0 && <p className="py-6 text-center text-sm text-slate-400">No shows on this date.</p>}
      </div>
    </div>
  )
}
