import { lazy, Suspense } from 'react'
import { createBrowserRouter, Link } from 'react-router'
import { LoginPage, RegisterPage } from '../features/auth/AuthPages'
import { RequireAuth } from '../features/auth/RequireAuth'
import { BookingDetailsPage, MyBookingsPage } from '../features/booking/BookingPages'
import { SeatSelectionPage } from '../features/booking/SeatSelectionPage'
import { HomePage } from '../features/movies/HomePage'
import { MovieDetailsPage } from '../features/movies/MovieDetailsPage'
import { HelpPage } from '../features/help/HelpPage'
import { CheckoutPage } from '../features/payment/CheckoutPage'
import { SearchPage } from '../features/search/SearchPage'
import { ShowtimesPage } from '../features/shows/ShowtimesPage'
import { EmptyState, Spinner } from '../shared/components/ui'
import { Layout } from './Layout'

// Code splitting: the admin bundle is only downloaded by admins.
const AdminPage = lazy(() => import('../features/admin/AdminPage').then((m) => ({ default: m.AdminPage })))

const protectedRoute = (element, admin = false) => <RequireAuth admin={admin}>{element}</RequireAuth>

export const router = createBrowserRouter([
  {
    element: <Layout />,
    children: [
      { path: '/', element: <HomePage /> },
      { path: '/search', element: <SearchPage /> },
      { path: '/movies/:movieId', element: <MovieDetailsPage /> },
      { path: '/movies/:movieId/showtimes', element: <ShowtimesPage /> },
      { path: '/shows/:showId/seats', element: <SeatSelectionPage /> },
      { path: '/help', element: <HelpPage /> },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/checkout/:bookingId', element: protectedRoute(<CheckoutPage />) },
      { path: '/bookings', element: protectedRoute(<MyBookingsPage />) },
      { path: '/bookings/:bookingId', element: protectedRoute(<BookingDetailsPage />) },
      { path: '/admin', element: protectedRoute(<Suspense fallback={<Spinner />}><AdminPage /></Suspense>, true) },
      { path: '*', element: <EmptyState icon="🧭" title="Page not found"><Link className="text-brand-600" to="/">Go home</Link></EmptyState> },
    ],
  },
])
