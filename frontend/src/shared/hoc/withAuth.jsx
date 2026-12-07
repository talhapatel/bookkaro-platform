import { RequireAuth } from '../../features/auth/RequireAuth'

/**
 * HIGHER-ORDER COMPONENT (HOC): a function that takes a component and returns a NEW component with extra behaviour.
 *
 *   const AdminOnlyPage = withAuth(AdminPage, { admin: true })
 *   <AdminOnlyPage />            // anonymous -> /login, customer -> home, admin -> the page
 *
 * Same idea as a Spring AOP aspect or a servlet filter around a controller: the page itself has no login code.
 * Modern React mostly uses hooks or wrapper components (RequireAuth) for this; HOCs still appear in many
 * codebases and interviews, so here both exist: withAuth is just RequireAuth packaged as a HOC.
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
