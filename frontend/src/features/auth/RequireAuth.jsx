import { Navigate, useLocation } from 'react-router'
import { Spinner } from '../../shared/components/ui'
import { useAuth } from './AuthContext'

/** Route guard: send anonymous users to /login and bring them back afterwards. */
export function RequireAuth({ children, admin = false }) {
  const { user, ready, isAdmin, isAdminDemo } = useAuth()
  const location = useLocation()
  if (!ready) return <Spinner />
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  if (admin && !isAdmin && !isAdminDemo) return <Navigate to="/" replace />
  return children
}
