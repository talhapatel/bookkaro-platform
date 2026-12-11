import { RequireAuth } from '../../features/auth/RequireAuth'

/**
 * Wraps a page with the RequireAuth check.
 *
 *   const AdminOnlyPage = withAuth(AdminPage, { admin: true })
 *   // anonymous -> /login, customer -> home, admin -> the page
 */
export function withAuth(Component, { admin = false } = {}) {
  function Protected(props) {
    return (
      <RequireAuth admin={admin}>
        <Component {...props} />
      </RequireAuth>
    )
  }
  Protected.displayName = `withAuth(${Component.displayName || Component.name || 'Component'})`   // nicer in React DevTools
  return Protected
}
