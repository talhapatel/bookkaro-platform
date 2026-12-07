import { useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { post } from '../../shared/api/http'
import { Badge, EmptyState, ErrorState, Spinner } from '../../shared/components/ui'
import { MovieCard } from '../movies/MovieCard'

export function SearchPage() {
  const [params] = useSearchParams()
  const q = params.get('q') ?? ''
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['smart-search', q],
    queryFn: () => post('/assistant/smart-search', { query: q }),
    enabled: q.length > 0,
  })

  return (
    <div className="mx-auto max-w-6xl px-4 py-6">
      <h1 className="text-2xl font-bold text-ink">Results for “{q}”</h1>
      {isLoading && <Spinner label="Understanding your search..." />}
      {error && <ErrorState error={error} onRetry={refetch} />}
      {data && (
        <>
          <div className="mt-3 flex flex-wrap items-center gap-2 text-sm text-slate-500">
            <span>Understood as:</span>
            {Object.entries(data.understood).filter(([, v]) => v).map(([k, v]) => <Badge key={k} tone="brand">{k}: {v}</Badge>)}
            <Badge>{data.mode === 'ai' ? '✨ AI parsed' : 'keyword match'}</Badge>
          </div>
          {data.movies.length === 0
            ? <EmptyState title="Nothing found">Try fewer words or another city.</EmptyState>
            : (
              <div className="mt-6 grid grid-cols-2 gap-6 sm:grid-cols-3 lg:grid-cols-5">
                {data.movies.map((m) => <MovieCard key={m.id} movie={{ votes: 0, ...m }} />)}
              </div>
            )}
        </>
      )}
    </div>
  )
}
