import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Alert } from '../../../shared/components/ui'
import { useToast } from '../../../shared/components/Toaster'
import { time } from '../../../shared/utils/format'
import { useCity } from '../../city/CityContext'
import { adminApi, adminKeys } from '../api'

/** Schedule a show on a screen. The catalog publishes ShowScheduled -> booking builds the seat inventory. */
export function ShowsTab() {
  const { city } = useCity()
  const toast = useToast()
  const queryClient = useQueryClient()
  const [venueId, setVenueId] = useState('')
  const [form, setForm] = useState({ movieId: '', screenId: '', startTime: '', language: '', format: 'TWO_D', CLASSIC: 200, PRIME: 300, RECLINER: 500 })
  const { data: venues = [] } = useQuery({ queryKey: adminKeys.venues(city), queryFn: () => adminApi.venues(city) })
  const { data: screens = [] } = useQuery({ queryKey: adminKeys.screens(venueId), queryFn: () => adminApi.screens(venueId), enabled: !!venueId })
  const { data: movies = [] } = useQuery({ queryKey: adminKeys.movies, queryFn: adminApi.movies })
  const movie = movies.find((m) => String(m.id) === String(form.movieId))
  const schedule = useMutation({
    mutationFn: () => adminApi.scheduleShow({
      movieId: Number(form.movieId), screenId: Number(form.screenId), startTime: form.startTime,
      language: form.language || movie?.languages[0], format: form.format,
      prices: { CLASSIC: form.CLASSIC, PRIME: form.PRIME, RECLINER: form.RECLINER },
    }),
    onSuccess: (show) => {
      toast(`Scheduled ${show.movieTitle} at ${time(show.startTime)}`, 'success')
      queryClient.invalidateQueries({ queryKey: ['admin-shows'] })
      queryClient.invalidateQueries({ queryKey: ['showtimes'] })
    },
  })
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })

  return (
    <form className="card max-w-xl space-y-3 p-6" onSubmit={(e) => { e.preventDefault(); schedule.mutate() }}>
      <h2 className="font-bold text-ink">Schedule a show <span className="text-xs font-normal text-slate-400">({city})</span></h2>
      {schedule.error && <Alert>{schedule.error.message}</Alert>}
      <select className="input" value={venueId} onChange={(e) => { setVenueId(e.target.value); setForm({ ...form, screenId: '' }) }} required>
        <option value="">Cinema...</option>
        {venues.map((v) => <option key={v.id} value={v.id}>{v.name}</option>)}
      </select>
      <select className="input" value={form.screenId} onChange={set('screenId')} required>
        <option value="">Screen...</option>
        {screens.map((s) => <option key={s.id} value={s.id}>{s.name} · {s.screenType} · {s.seatCount} seats</option>)}
      </select>
      <select className="input" value={form.movieId} onChange={set('movieId')} required>
        <option value="">Movie...</option>
        {movies.map((m) => <option key={m.id} value={m.id}>{m.title}</option>)}
      </select>
      <div className="grid grid-cols-2 gap-3">
        <input className="input" type="datetime-local" value={form.startTime} onChange={set('startTime')} required />
        <select className="input" value={form.language} onChange={set('language')}>
          {(movie?.languages ?? ['Language']).map((l) => <option key={l}>{l}</option>)}
        </select>
      </div>
      <div className="grid grid-cols-3 gap-3">
        {['CLASSIC', 'PRIME', 'RECLINER'].map((c) => (
          <label key={c} className="text-xs text-slate-500">{c}<input className="input" type="number" min="1" value={form[c]} onChange={set(c)} /></label>
        ))}
      </div>
      <button className="btn-primary w-full" disabled={schedule.isPending}>Schedule show</button>
      <p className="text-xs text-slate-400">Overlapping shows on the same screen are rejected with 409 CONFLICT.</p>
    </form>
  )
}

