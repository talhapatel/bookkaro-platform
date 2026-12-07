import { useState } from 'react'
import { Link } from 'react-router'
import { useCity } from '../city/CityContext'
import { Poster } from '../../shared/components/Poster'
import { EmptyState, ErrorState, Spinner } from '../../shared/components/ui'
import { duration } from '../../shared/utils/format'
import { MovieCard } from './MovieCard'
import { useMovies, useOffers } from './api'

const LANGUAGES = ['Hindi', 'English', 'Tamil', 'Telugu', 'Marathi', 'Kannada']
const GENRES = ['Action', 'Comedy', 'Drama', 'Thriller', 'Family', 'Sci-Fi', 'Horror', 'Animation']

function FilterChips({ title, options, value, onChange }) {
  return (
    <div>
      <p className="label">{title}</p>
      <div className="flex flex-wrap gap-2">
        {options.map((o) => (
          <button key={o} onClick={() => onChange(value === o ? '' : o)}
                  className={`chip ${value === o ? 'border-brand-600 bg-brand-600 text-white' : 'border-slate-300 bg-white text-slate-700 hover:border-brand-500'}`}>
            {o}
          </button>
        ))}
      </div>
    </div>
  )
}

export function HomePage() {
  const { city } = useCity()
  const [language, setLanguage] = useState('')
  const [genre, setGenre] = useState('')
  const [page, setPage] = useState(0)
  const { data, isLoading, error, refetch } = useMovies({ city, language: language || undefined, genre: genre || undefined, page, size: 12 })
  const { data: offers = [] } = useOffers()
  const featured = !language && !genre && page === 0 ? data?.content?.[0] : null

  return (
    <div className="mx-auto max-w-7xl px-4 py-6">
      {featured && (
        <section className="relative mb-8 overflow-hidden rounded-3xl text-white"
                 style={{ background: `linear-gradient(110deg, #0f172a 35%, ${featured.posterColor})` }}>
          <div className="grid items-center gap-6 p-8 md:grid-cols-[1fr_200px]">
            <div>
              <p className="text-xs font-bold uppercase tracking-[0.2em] text-brand-100">Top rated in {city}</p>
              <h1 className="mt-2 text-4xl font-black md:text-5xl">{featured.title}</h1>
              <p className="mt-3 text-slate-200">
                ★ {featured.rating}/10 · {duration(featured.durationMinutes)} · {featured.genres.join(', ')} · {featured.languages.join(', ')}
              </p>
              <Link to={`/movies/${featured.id}/showtimes`} className="btn-primary mt-6">Book tickets</Link>
            </div>
            <Poster title={featured.title} color={featured.posterColor} url={featured.posterUrl} certificate={featured.certificate} className="hidden md:flex" />
          </div>
        </section>
      )}

      {offers.length > 0 && (
        <section className="mb-8 flex gap-3 overflow-x-auto pb-1">
          {offers.map((o) => (
            <div key={o.code} className="min-w-64 rounded-xl border border-dashed border-brand-500 bg-brand-50 px-4 py-3">
              <p className="font-mono text-sm font-bold text-brand-700">{o.code}</p>
              <p className="text-xs text-slate-600">{o.description}</p>
            </div>
          ))}
        </section>
      )}

      <div className="grid gap-8 lg:grid-cols-[240px_1fr]">
        <aside className="card h-fit space-y-5 p-5">
          <h2 className="font-bold text-ink">Filters</h2>
          <FilterChips title="Language" options={LANGUAGES} value={language} onChange={(v) => { setLanguage(v); setPage(0) }} />
          <FilterChips title="Genre" options={GENRES} value={genre} onChange={(v) => { setGenre(v); setPage(0) }} />
        </aside>

        <section>
          <h2 className="mb-4 text-2xl font-bold text-ink">Movies in {city}</h2>
          {isLoading && <Spinner />}
          {error && <ErrorState error={error} onRetry={refetch} />}
          {data && data.content.length === 0 && (
            <EmptyState title="No movies match these filters">Try another language or genre.</EmptyState>
          )}
          <div className="grid grid-cols-2 gap-6 sm:grid-cols-3 xl:grid-cols-4">
            {data?.content.map((m) => <MovieCard key={m.id} movie={m} />)}
          </div>
          {data && data.totalPages > 1 && (
            <div className="mt-8 flex items-center justify-center gap-3">
              <button className="btn-outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
              <span className="text-sm text-slate-500">Page {page + 1} of {data.totalPages}</span>
              <button className="btn-outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</button>
            </div>
          )}
        </section>
      </div>
    </div>
  )
}
