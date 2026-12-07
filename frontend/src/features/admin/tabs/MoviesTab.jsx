import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Poster } from '../../../shared/components/Poster'
import { Alert } from '../../../shared/components/ui'
import { useToast } from '../../../shared/components/Toaster'
import { adminApi, adminKeys } from '../api'

const EMPTY = {
  title: '', synopsis: '', durationMinutes: 120, certificate: 'UA', releaseDate: new Date().toISOString().slice(0, 10),
  director: '', cast: '', languages: 'Hindi, English', genres: 'Drama', posterColor: '#7c3aed', posterUrl: '',
}

/** All movies with their posters. Click one to edit it (incl. the poster image URL), or add a new one. */
export function MoviesTab() {
  const [editingId, setEditingId] = useState(null) // null = add new
  const { data: movies = [] } = useQuery({ queryKey: adminKeys.movies, queryFn: adminApi.movies })
  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_24rem]">
      <div className="card p-5">
        <div className="flex items-center justify-between">
          <h2 className="font-bold text-ink">Movies ({movies.length})</h2>
          <button className="btn-outline py-1 text-xs" onClick={() => setEditingId(null)}>+ Add movie</button>
        </div>
        <div className="mt-4 grid grid-cols-3 gap-3 sm:grid-cols-4 md:grid-cols-5">
          {movies.map((m) => (
            <button key={m.id} onClick={() => setEditingId(m.id)} title={`Edit ${m.title}`}
                    className={`rounded-xl text-left ${editingId === m.id ? 'ring-2 ring-brand-600' : ''}`}>
              <Poster title={m.title} color={m.posterColor} url={m.posterUrl} certificate={m.certificate} size="sm" />
              <p className="mt-1 truncate text-xs font-semibold text-ink">{m.title}</p>
              {!m.posterUrl && <p className="text-[10px] text-amber-600">no image</p>}
            </button>
          ))}
        </div>
      </div>
      <MovieForm key={editingId ?? 'new'} movieId={editingId} onSaved={setEditingId} />
    </div>
  )
}

function MovieForm({ movieId, onSaved }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const { data: existing } = useQuery({ queryKey: ['movie', movieId], queryFn: () => adminApi.movie(movieId), enabled: !!movieId })
  const [form, setForm] = useState(null)
  const values = form ?? (existing ? fromMovie(existing) : EMPTY)
  const set = (k) => (e) => setForm({ ...values, [k]: e.target.value })

  const save = useMutation({
    mutationFn: () => {
      const body = {
        ...values, durationMinutes: Number(values.durationMinutes), posterUrl: values.posterUrl.trim() || null,
        languages: split(values.languages), genres: split(values.genres),
      }
      return movieId ? adminApi.updateMovie(movieId, body) : adminApi.createMovie(body)
    },
    onSuccess: (m) => {
      toast(`${movieId ? 'Updated' : 'Added'} ${m.title}`, 'success')
      queryClient.invalidateQueries({ queryKey: adminKeys.movies })
      queryClient.invalidateQueries({ queryKey: ['movies'] })
      queryClient.invalidateQueries({ queryKey: ['movie', m.id] })
      onSaved(m.id)
    },
  })
  const err = save.error?.fieldErrors ?? {}

  return (
    <form className="card h-fit space-y-3 p-5" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
      <h2 className="font-bold text-ink">{movieId ? `Edit: ${values.title}` : 'Add a movie'}</h2>
      {save.error && <Alert>{save.error.message}{Object.keys(err).length > 0 && `: ${Object.entries(err).map(([k, v]) => `${k} ${v}`).join(', ')}`}</Alert>}
      <div className="flex gap-3">
        <div className="w-24 shrink-0"><Poster title={values.title || 'Preview'} color={values.posterColor} url={values.posterUrl.trim()} size="sm" /></div>
        <div className="flex-1 space-y-2">
          <label className="label" htmlFor="posterUrl">Poster image URL (https)</label>
          <input id="posterUrl" className="input" placeholder="https://image.tmdb.org/t/p/w500/....jpg" value={values.posterUrl} onChange={set('posterUrl')} />
          <p className="text-[11px] text-slate-500">Tip: open the movie on themoviedb.org, right-click the poster, "Copy image address". Empty = gradient poster in this colour:</p>
          <input className="input h-9 w-20 p-1" type="color" value={values.posterColor} onChange={set('posterColor')} title="Poster colour" />
        </div>
      </div>
      <input className="input" placeholder="Title" value={values.title} onChange={set('title')} required />
      <textarea className="input" rows={2} placeholder="Synopsis" value={values.synopsis} onChange={set('synopsis')} />
      <div className="grid grid-cols-2 gap-3">
        <input className="input" type="number" min="30" max="300" value={values.durationMinutes} onChange={set('durationMinutes')} title="Minutes" />
        <select className="input" value={values.certificate} onChange={set('certificate')}>{['U', 'UA', 'A'].map((c) => <option key={c}>{c}</option>)}</select>
      </div>
      <input className="input" placeholder="Languages (comma separated)" value={values.languages} onChange={set('languages')} />
      <input className="input" placeholder="Genres (comma separated)" value={values.genres} onChange={set('genres')} />
      <input className="input" placeholder="Director" value={values.director} onChange={set('director')} />
      <input className="input" placeholder="Cast" value={values.cast} onChange={set('cast')} />
      <input className="input" type="date" value={values.releaseDate} onChange={set('releaseDate')} />
      <button className="btn-primary w-full" disabled={save.isPending}>{movieId ? 'Save changes' : 'Add movie'}</button>
    </form>
  )
}

const split = (text) => text.split(',').map((s) => s.trim()).filter(Boolean)

const fromMovie = (m) => ({
  title: m.title, synopsis: m.synopsis ?? '', durationMinutes: m.durationMinutes, certificate: m.certificate,
  releaseDate: m.releaseDate, director: m.director ?? '', cast: m.cast ?? '', languages: m.languages.join(', '),
  genres: m.genres.join(', '), posterColor: m.posterColor ?? '#7c3aed', posterUrl: m.posterUrl ?? '',
})
