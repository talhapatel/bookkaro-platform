import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from 'react-router'
import { queryClient } from './shared/api/queryClient'
import { ErrorBoundary } from './shared/components/ErrorBoundary'
import { ToastProvider } from './shared/components/Toaster'
import { AuthProvider } from './features/auth/AuthContext'
import { CityProvider } from './features/city/CityContext'
import { router } from './app/router'
import './styles.css'

// Providers wrap the app once: server-state cache, auth, selected city, toasts.
createRoot(document.getElementById('root')).render(
  <StrictMode>
    <ErrorBoundary>
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <CityProvider>
            <ToastProvider>
              <RouterProvider router={router} />
            </ToastProvider>
          </CityProvider>
        </AuthProvider>
      </QueryClientProvider>
    </ErrorBoundary>
  </StrictMode>,
)
