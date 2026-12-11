import { del, get, patch, post, put } from '../../shared/api/http'

/**
 * Every admin API call in one place (all under /api/v1/admin/**, ROLE_ADMIN).
 * Screens import these functions instead of writing URLs themselves.
 */
export const adminApi = {
  // dashboard
  stats: () => get('/admin/bookings/stats'),
  // cities & cinemas
  cities: () => get('/cities'),
  createCity: (body) => post('/admin/catalog/cities', body),
  venues: (city) => get('/venues', { city }),
  createVenue: (body) => post('/admin/catalog/venues', body),
  screens: (venueId) => get(`/admin/catalog/venues/${venueId}/screens`),
  createScreen: (venueId, body) => post(`/admin/catalog/venues/${venueId}/screens`, body),
  // movies
  movies: () => get('/admin/catalog/movies'),
  movie: (id) => get(`/movies/${id}`),
  createMovie: (body) => post('/admin/catalog/movies', body),
  updateMovie: (id, body) => put(`/admin/catalog/movies/${id}`, body),
  // shows
  showsOn: (date) => get('/admin/catalog/shows', { date }),
  scheduleShow: (body) => post('/admin/catalog/shows', body),
  cancelShow: (id, reason) => post(`/admin/catalog/shows/${id}/cancel`, { reason }),
  // AI & RAG
  documents: () => get('/admin/ai/documents'),
  document: (name) => get(`/admin/ai/documents/${name}`),
  saveDocument: (name, body) => put(`/admin/ai/documents/${name}`, body),
  deleteDocument: (name) => del(`/admin/ai/documents/${name}`),
  setDocumentEnabled: (name, enabled) => patch(`/admin/ai/documents/${name}`, { enabled }),
  reembedDocument: (name) => post(`/admin/ai/documents/${name}/embed`),
  ragStatus: () => get('/admin/ai/rag'),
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
  rag: ['admin-rag'],
  models: ['admin-models'],
}
