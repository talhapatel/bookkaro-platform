import { Link, NavLink, Outlet } from 'react-router'
import { useAuth } from '../features/auth/AuthContext'
import { CityPicker } from '../features/city/CityPicker'
import { AssistantWidget } from '../features/assistant/AssistantWidget'
import { NotificationBell } from '../features/notifications/NotificationBell'
import { SearchBar } from '../features/search/SearchBar'
import { withErrorBoundary } from '../shared/hoc/withErrorBoundary'
import { LiveVersion } from '../shared/components/LiveVersion'

// If the chat widget ever crashes, it disappears instead of taking the whole page down.
const SafeAssistantWidget = withErrorBoundary(AssistantWidget)

export function Layout() {
  const { user, isAdmin, isAdminDemo, signOut } = useAuth()
  const navClass = ({ isActive }) => `text-sm ${isActive ? 'text-white' : 'text-slate-300 hover:text-white'}`
  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-30 bg-ink">
        <div className="mx-auto flex max-w-7xl items-center gap-4 px-4 py-3">
          <Link to="/" className="flex items-center gap-1 text-xl font-black text-white">
            <span className="rounded-md bg-brand-600 px-1.5">book</span>karo deployment test
          </Link>
          <div className="hidden flex-1 justify-center md:flex"><SearchBar /></div>
          <div className="ml-auto flex items-center gap-4">
            <CityPicker />
            {user && !isAdminDemo && <NavLink to="/bookings" className={navClass}>My bookings</NavLink>}
            {(isAdmin || isAdminDemo) && <NavLink to="/admin" className={navClass}>Admin</NavLink>}
            {user && !isAdminDemo && <NotificationBell />}
            {user ? (
              <button className="rounded-full bg-white/10 px-3 py-1 text-sm text-white hover:bg-white/20" onClick={signOut} title="Sign out">
                Hi, {user.name.split(' ')[0]} · Sign out
              </button>
            ) : (
              <Link to="/login" className="btn-primary py-1.5">Sign in</Link>
            )}
            <NavLink to="/help" title="Help: how to use BookKaro, scenarios to try, system design behind each screen"
                     aria-label="Help"
                     className={({ isActive }) => `flex h-8 w-8 items-center justify-center rounded-full border text-sm font-bold ${isActive ? 'border-white bg-white text-ink' : 'border-white/40 text-white hover:bg-white/10'}`}>
              ?
            </NavLink>
          </div>
        </div>
        <div className="px-4 pb-3 md:hidden"><SearchBar /></div>
      </header>
      <main className="flex-1"><Outlet /></main>
      <footer className="border-t border-slate-200 bg-white py-6 text-center text-xs text-slate-400">
        BookKaro - a learning project (Spring Boot · Spring AI · React). Movie titles belong to their owners and are used for learning only; cinemas, shows and prices are made up. Posters (optional) come from TMDB - this product uses the TMDB API but is not endorsed or certified by TMDB.
        <span className="mx-2">·</span><Link className="hover:text-brand-600" to="/help">Help & scenarios</Link>
        <span className="mx-2">·</span><a className="hover:text-brand-600" href="/swagger/booking/swagger-ui.html">API docs</a>
        <div className="mt-2"><LiveVersion /></div>
      </footer>
      {!isAdminDemo && <SafeAssistantWidget />}
    </div>
  )
}
