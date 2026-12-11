import { lazy, Suspense } from 'react'
import { createBrowserRouter, Link } from 'react-router'
import { LoginPage, RegisterPage } from '../features/auth/AuthPages'
import { BookingDetailsPage, MyBookingsPage } from '../features/booking/BookingPages'
import { SeatSelectionPage } from '../features/booking/SeatSelectionPage'
import { HomePage } from '../features/movies/HomePage'
import { MovieDetailsPage } from '../features/movies/MovieDetailsPage'
import { CheckoutPage } from '../features/payment/CheckoutPage'
import { SearchPage } from '../features/search/SearchPage'
import { ShowtimesPage } from '../features/shows/ShowtimesPage'
import { EmptyState, Spinner } from '../shared/components/ui'
import { withAuth } from '../shared/hoc/withAuth'
import { Layout } from './Layout'

// lazy-loaded: only downloaded when opened
const AdminPage = lazy(() => import('../features/admin/AdminPage').then((m) => ({ default: m.AdminPage })))
const HelpPage = lazy(() => import('../features/help/HelpPage').then((m) => ({ default: m.HelpPage })))
const lazyPage = (element) => <Suspense fallback={<Spinner />}>{element}</Suspense>

// pages that require login
const ProtectedCheckout = withAuth(CheckoutPage)
const ProtectedMyBookings = withAuth(MyBookingsPage)
const ProtectedBookingDetails = withAuth(BookingDetailsPage)
const ProtectedAdmin = withAuth(AdminPage, { admin: true })

export const router = createBrowserRouter([
  {
    element: <Layout />,
    children: [
      { path: '/', element: <HomePage /> },
      { path: '/search', element: <SearchPage /> },
      { path: '/movies/:movieId', element: <MovieDetailsPage /> },
      { path: '/movies/:movieId/showtimes', element: <ShowtimesPage /> },
      { path: '/shows/:showId/seats', element: <SeatSelectionPage /> },
      { path: '/help', element: lazyPage(<HelpPage />) },
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
      { path: '/checkout/:bookingId', element: <ProtectedCheckout /> },
      { path: '/bookings', element: <ProtectedMyBookings /> },
      { path: '/bookings/:bookingId', element: <ProtectedBookingDetails /> },
      { path: '/admin', element: lazyPage(<ProtectedAdmin />) },
      { path: '*', element: <EmptyState icon="🧭" title="Page not found"><Link className="text-brand-600" to="/">Go home</Link></EmptyState> },
    ],
  },
])
