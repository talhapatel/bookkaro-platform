import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { get, post, setUnauthorizedHandler, tokenStore } from '../../shared/api/http'

const AuthContext = createContext(null)

/**
 * Holds "who is signed in". The JWT lives in localStorage (simple for a learning project;
 * production apps often prefer an httpOnly cookie to protect the token from XSS).
 */
export function AuthProvider({ children }) {
  const queryClient = useQueryClient()
  const [user, setUser] = useState(null)
  const [ready, setReady] = useState(() => !tokenStore.get()) // nothing to restore -> ready at once

  const signOut = useCallback(() => {
    tokenStore.clear()
    setUser(null)
    queryClient.removeQueries({ queryKey: ['bookings'] })
    queryClient.removeQueries({ queryKey: ['notifications'] })
  }, [queryClient])

  useEffect(() => {
    setUnauthorizedHandler(signOut)
    if (!tokenStore.get()) return
    get('/users/me')
      .then(setUser)
      .catch(() => tokenStore.clear())
      .finally(() => setReady(true))
  }, [signOut])

  const startSession = useCallback((session) => {
    tokenStore.set(session.token)
    setUser(session.user)
    return session.user
  }, [])

  const value = useMemo(() => ({
    user,
    ready,
    isAdmin: user?.role === 'ADMIN',
    signIn: (email, password) => post('/auth/login', { email, password }).then(startSession),
    register: (form) => post('/auth/register', form).then(startSession),
    signOut,
  }), [user, ready, signOut, startSession])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export const useAuth = () => useContext(AuthContext)
