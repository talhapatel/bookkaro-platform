import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../auth/AuthContext'
import { adminApi, adminKeys } from './api'
import { AiTab } from './tabs/AiTab'
import { CinemasTab } from './tabs/CinemasTab'
import { DashboardTab } from './tabs/DashboardTab'
import { MoviesTab } from './tabs/MoviesTab'
import { ShowsTab } from './tabs/ShowsTab'

const TABS = [
  { id: 'dashboard', label: 'Dashboard', component: DashboardTab },
  { id: 'shows', label: 'Shows', component: ShowsTab },
  { id: 'movies', label: 'Movies', component: MoviesTab },
  { id: 'cinemas', label: 'Cities & cinemas', component: CinemasTab },
  { id: 'ai', label: 'AI & RAG', component: AiTab },
]

/**
 * Admin console. One tab per job; each tab lives in its own file under ./tabs and gets its data
 * through ./api.js. All calls hit /api/v1/admin/** (ROLE_ADMIN).
 */
export function AdminPage() {
  const { isAdminDemo } = useAuth()
  const [tab, setTab] = useState('dashboard')
  const Current = TABS.find((t) => t.id === tab).component
  if (isAdminDemo) return <AdminPreview />
  return (
    <div className="mx-auto max-w-6xl px-4 py-8">
      <h1 className="text-2xl font-bold text-ink">Admin console</h1>
      <div className="mt-4 flex flex-wrap gap-2 border-b border-slate-200" role="tablist">
        {TABS.map((t) => (
          <button key={t.id} role="tab" aria-selected={tab === t.id} onClick={() => setTab(t.id)}
                  className={`-mb-px border-b-2 px-4 py-2 text-sm font-semibold ${tab === t.id ? 'border-brand-600 text-brand-600' : 'border-transparent text-slate-500 hover:text-ink'}`}>
            {t.label}
          </button>
        ))}
      </div>
      <div className="mt-6 space-y-6"><Current /></div>
    </div>
  )
}

function AdminPreview() {
  const { data, isError } = useQuery({ queryKey: adminKeys.rag, queryFn: adminApi.ragStatus })
  return (
    <div className="mx-auto max-w-6xl space-y-6 px-4 py-8">
      <div>
        <h1 className="text-2xl font-bold text-ink">Admin preview</h1>
        <p className="mt-1 text-sm text-slate-500">Read-only access to the show schedule and RAG status.</p>
      </div>
      <DashboardTab readOnly />
      <div className="card p-6">
        <h2 className="font-bold text-ink">Policy search</h2>
        <p className="mt-1 text-sm text-slate-600">{isError ? 'RAG status is unavailable.' : data?.searchMode ?? 'Loading RAG status…'}</p>
      </div>
    </div>
  )
}
