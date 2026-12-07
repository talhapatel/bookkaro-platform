import { useQuery } from '@tanstack/react-query'
import { get } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { useCity } from './CityContext'

export function CityPicker() {
  const { city, setCity } = useCity()
  const { data: cities = [] } = useQuery({ queryKey: keys.cities, queryFn: () => get('/cities'), staleTime: Infinity })
  return (
    <label className="flex items-center gap-1 text-sm text-slate-200">
      <span aria-hidden>📍</span>
      <span className="sr-only">City</span>
      <select className="cursor-pointer bg-transparent font-medium text-white outline-none"
              value={city} onChange={(e) => setCity(e.target.value)}>
        {(cities.length ? cities : [{ name: city }]).map((c) => (
          <option key={c.name} value={c.name} className="text-ink">{c.name}</option>
        ))}
      </select>
    </label>
  )
}
