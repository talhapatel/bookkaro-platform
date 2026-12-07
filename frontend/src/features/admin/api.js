import { del, get, post, put } from '../../shared/api/http'

/**
 * Every admin API call in one place (all under /api/v1/admin/**, ROLE_ADMIN).
 * Screens import these functions instead of writing URLs themselves.
 */
export const adminApi = {
  // dashboard
  stats: () => get('/admin/bookings/stats'),
  // cities & cinemas
  cities: () => get('/cities'),
  createCity: (body) => post('/admin/cities', body),
  venues: (city) => get('/venues', { city }),
  createVenue: (body) => post('/admin/venues', body),
  screens: (venueId) => get(`/admin/venues/${venueId}/screens`),
  createScreen: (venueId, body) => post(`/admin/venues/${venueId}/screens`, body),
  // movies
  movies: () => get('/admin/movies'),
  movie: (id) => get(`/movies/${id}`),
  createMovie: (body) => post('/admin/movies', body),
  updateMovie: (id, body) => put(`/admin/movies/${id}`, body),
  // shows
  showsOn: (date) => get('/admin/shows', { date }),
  scheduleShow: (body) => post('/admin/shows', body),
  cancelShow: (id, reason) => post(`/admin/shows/${id}/cancel`, { reason }),
  // AI & RAG
  documents: () => get('/admin/ai/documents'),
  document: (name) => get(`/admin/ai/documents/${name}`),
  saveDocument: (name, body) => put(`/admin/ai/documents/${name}`, body),
  deleteDocument: (name) => del(`/admin/ai/documents/${name}`),
  models: () => get('/admin/ai/models'),
  downloadModel: (model) => post('/admin/ai/models/download', { model }),
}

/** React Query keys for the admin screens. */
export const adminKeys = {
  stats: ['admin-stats'],
  cities: ['cities'],
  venues: (city) => ['venues', city],
  screens: (venueId) => ['screens', venueId],
  movies: ['admin-movies'],
  shows: (date) => ['admin-shows', date],
  documents: ['admin-documents'],
  document: (name) => ['admin-document', name],
  models: ['admin-models'],
}
