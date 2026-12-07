import { Link } from 'react-router'
import { Poster } from '../../shared/components/Poster'

export function MovieCard({ movie }) {
  return (
    <Link to={`/movies/${movie.id}`} className="group block">
      <Poster title={movie.title} color={movie.posterColor} url={movie.posterUrl} certificate={movie.certificate}
              className="transition group-hover:-translate-y-1 group-hover:shadow-xl" />
      <div className="mt-2 flex items-center gap-1 text-sm">
        <span className="text-brand-600">★</span>
        <span className="font-semibold">{Number(movie.rating).toFixed(1)}/10</span>
        {movie.votes > 0 && <span className="text-slate-400">· {(movie.votes / 1000).toFixed(1)}K votes</span>}
      </div>
      <h3 className="mt-0.5 font-semibold text-ink group-hover:text-brand-600">{movie.title}</h3>
      <p className="text-xs text-slate-500">{movie.genres.join(' / ')}</p>
    </Link>
  )
}
