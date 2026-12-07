import { useQuery } from '@tanstack/react-query'
import { get } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'

/** Feature-level data hooks: components never build URLs themselves. */
export const useMovies = (filters) =>
  useQuery({ queryKey: keys.movies(filters), queryFn: () => get('/movies', filters), placeholderData: (prev) => prev })

export const useMovie = (id) => useQuery({ queryKey: keys.movie(id), queryFn: () => get(`/movies/${id}`) })

export const useOffers = () => useQuery({ queryKey: keys.offers, queryFn: () => get('/offers'), staleTime: 300_000 })
