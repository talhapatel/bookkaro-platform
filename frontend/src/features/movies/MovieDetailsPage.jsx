import { Link, useParams } from 'react-router'
import { Poster } from '../../shared/components/Poster'
import { ErrorState, Spinner } from '../../shared/components/ui'
import { dateLong, duration } from '../../shared/utils/format'
import { useMovie } from './api'

export function MovieDetailsPage() {
  const { movieId } = useParams()
  const { data: movie, isLoading, error, refetch } = useMovie(movieId)
  if (isLoading) return <Spinner />
  if (error) return <ErrorState error={error} onRetry={refetch} />

  return (
    <div>
      <section className="text-white" style={{ background: `linear-gradient(90deg, #0f172a 30%, ${movie.posterColor} 120%)` }}>
        <div className="mx-auto grid max-w-6xl gap-8 px-4 py-10 md:grid-cols-[240px_1fr]">
          <Poster title={movie.title} color={movie.posterColor} url={movie.posterUrl} certificate={movie.certificate} size="lg" />
          <div className="self-center">
            <h1 className="text-4xl font-black">{movie.title}</h1>
            <div className="mt-4 inline-flex items-center gap-3 rounded-lg bg-white/10 px-4 py-2">
              <span className="text-xl text-brand-500">★</span>
              <span className="text-lg font-bold">{movie.rating}/10</span>
              <span className="text-sm text-slate-300">{movie.votes.toLocaleString('en-IN')} votes</span>
            </div>
            <div className="mt-4 flex flex-wrap gap-2">
              {movie.languages.map((l) => <span key={l} className="chip border-white/30 bg-white/10">{l}</span>)}
            </div>
            <p className="mt-4 text-slate-200">
              {duration(movie.durationMinutes)} · {movie.genres.join(', ')} · {movie.certificate} · Released {dateLong(movie.releaseDate)}
            </p>
            <Link to={`/movies/${movie.id}/showtimes`} className="btn-primary mt-6 px-8 py-3 text-base">Book tickets</Link>
          </div>
        </div>
      </section>
      <section className="mx-auto max-w-6xl space-y-6 px-4 py-8">
        <div>
          <h2 className="text-xl font-bold text-ink">About the movie</h2>
          <p className="mt-2 max-w-3xl text-slate-600">{movie.synopsis}</p>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="card p-4"><p className="label">Director</p><p className="font-medium">{movie.director}</p></div>
          <div className="card p-4"><p className="label">Cast</p><p className="font-medium">{movie.cast}</p></div>
        </div>
      </section>
    </div>
  )
}
