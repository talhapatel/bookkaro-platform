import { useQuery } from '@tanstack/react-query'
import { Link, useParams, useSearchParams } from 'react-router'
import { get } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { EmptyState, ErrorState, Spinner } from '../../shared/components/ui'
import { dayChip, money, time } from '../../shared/utils/format'
import { useCity } from '../city/CityContext'

/** "Pick a cinema and a time": date strip + one row per cinema, like BookMyShow's buy-tickets page. */
export function ShowtimesPage() {
  const { movieId } = useParams()
  const { city } = useCity()
  const [params, setParams] = useSearchParams()
  const date = params.get('date') ?? undefined
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: keys.showtimes(movieId, city, date),
    queryFn: () => get(`/movies/${movieId}/showtimes`, { city, date }),
  })

  if (isLoading) return <Spinner label="Finding shows near you..." />
  if (error) return <ErrorState error={error} onRetry={refetch} />

  return (
    <div className="mx-auto max-w-6xl px-4 py-6">
      <h1 className="text-3xl font-black text-ink">{data.movieTitle}</h1>
      <p className="text-sm text-slate-500">Showtimes in {city}</p>

      <div className="mt-5 flex gap-2 overflow-x-auto border-b border-slate-200 pb-3">
        {data.availableDates.map((d) => {
          const chip = dayChip(d)
          const active = d === data.date
          return (
            <button key={d} onClick={() => setParams({ date: d })}
                    className={`flex w-16 flex-col items-center rounded-xl py-2 ${active ? 'bg-brand-600 text-white' : 'text-slate-600 hover:bg-slate-100'}`}>
              <span className="text-[10px] font-semibold">{chip.day}</span>
              <span className="text-xl font-bold">{chip.date}</span>
              <span className="text-[10px]">{chip.month}</span>
            </button>
          )
        })}
      </div>

      {data.venues.length === 0 ? (
        <EmptyState icon="🍿" title={`No shows in ${city} on this day`}>
          Try another date or switch city from the top bar.
        </EmptyState>
      ) : (
        <div className="mt-4 divide-y divide-slate-200 rounded-2xl border border-slate-200 bg-white">
          {data.venues.map((venue) => (
            <div key={venue.venueId} className="grid gap-4 p-5 md:grid-cols-[280px_1fr]">
              <div>
                <p className="font-semibold text-ink">{venue.venueName}</p>
                <p className="text-xs text-slate-500">{venue.address}</p>
                <p className="mt-1 text-xs text-slate-400">{venue.amenities.join(' · ')}</p>
              </div>
              <div className="flex flex-wrap gap-3">
                {venue.shows.map((show) => (
                  <Link key={show.showId} to={`/shows/${show.showId}/seats`}
                        className="group rounded-lg border border-emerald-500 px-4 py-2 text-center hover:bg-emerald-50"
                        title={`${show.screenName} · from ${money(show.minPrice)}`}>
                    <span className="block text-sm font-semibold text-emerald-700">{time(show.startTime)}</span>
                    <span className="block text-[10px] uppercase text-slate-500">{show.format} · {show.language}</span>
                  </Link>
                ))}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
