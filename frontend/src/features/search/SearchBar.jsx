import { useState } from 'react'
import { useNavigate } from 'react-router'

/** Free-text search. The backend's AI turns "funny hindi movie in pune" into structured filters. */
export function SearchBar() {
  const [query, setQuery] = useState('')
  const navigate = useNavigate()
  return (
    <form className="relative w-full max-w-md" onSubmit={(e) => {
      e.preventDefault()
      if (query.trim()) navigate(`/search?q=${encodeURIComponent(query.trim())}`)
    }}>
      <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-slate-400">🔍</span>
      <input className="w-full rounded-lg border-0 bg-white py-2 pl-9 pr-3 text-sm text-ink outline-none ring-brand-500 focus:ring-2"
             placeholder='Try "funny hindi movie in Pune"' value={query} onChange={(e) => setQuery(e.target.value)} />
    </form>
  )
}
