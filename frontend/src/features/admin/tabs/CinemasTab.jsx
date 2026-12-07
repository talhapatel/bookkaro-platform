import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Alert } from '../../../shared/components/ui'
import { useToast } from '../../../shared/components/Toaster'
import { adminApi, adminKeys } from '../api'

/** Ready-made seat layouts, so an admin does not have to type rows by hand. */
const LAYOUTS = {
  'Small (60 seats)': [
    { category: 'CLASSIC', labels: ['A', 'B', 'C'], seatsPerRow: 10, aisleAfter: [5] },
    { category: 'PRIME', labels: ['D', 'E'], seatsPerRow: 10, aisleAfter: [5] },
    { category: 'RECLINER', labels: ['F'], seatsPerRow: 10, aisleAfter: [5] },
  ],
  'Standard (120 seats)': [
    { category: 'CLASSIC', labels: ['A', 'B', 'C', 'D'], seatsPerRow: 14, aisleAfter: [3, 11] },
    { category: 'PRIME', labels: ['E', 'F', 'G', 'H'], seatsPerRow: 14, aisleAfter: [3, 11] },
    { category: 'RECLINER', labels: ['J'], seatsPerRow: 8, aisleAfter: [4] },
  ],
}

/** City -> cinema (venue) -> screen: the catalog hierarchy, created top-down. */
export function CinemasTab() {
  const { data: cities = [] } = useQuery({ queryKey: adminKeys.cities, queryFn: adminApi.cities })
  const [city, setCity] = useState('')
  const selectedCity = city || cities[0]?.name || ''
  return (
    <div className="grid gap-6 lg:grid-cols-3">
      <AddCity onCreated={setCity} />
      <AddCinema cities={cities} city={selectedCity} onCity={setCity} />
      <AddScreen city={selectedCity} />
    </div>
  )
}

function AddCity({ onCreated }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const [form, setForm] = useState({ name: '', state: '' })
  const create = useMutation({
    mutationFn: () => adminApi.createCity(form),
    onSuccess: (c) => {
      toast(`Added ${c.name}`, 'success')
      setForm({ name: '', state: '' })
      queryClient.invalidateQueries({ queryKey: adminKeys.cities })
      onCreated(c.name)
    },
  })
  return (
    <form className="card h-fit space-y-3 p-5" onSubmit={(e) => { e.preventDefault(); create.mutate() }}>
      <h2 className="font-bold text-ink">1. Add a city</h2>
      {create.error && <Alert>{create.error.message}</Alert>}
      <input className="input" placeholder="City, e.g. Chennai" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
      <input className="input" placeholder="State, e.g. Tamil Nadu" value={form.state} onChange={(e) => setForm({ ...form, state: e.target.value })} required />
      <button className="btn-primary w-full" disabled={create.isPending}>Add city</button>
    </form>
  )
}

function AddCinema({ cities, city, onCity }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const [form, setForm] = useState({ name: '', address: '', amenities: 'Parking, Food Court' })
  const { data: venues = [] } = useQuery({ queryKey: adminKeys.venues(city), queryFn: () => adminApi.venues(city), enabled: !!city })
  const cityId = cities.find((c) => c.name === city)?.id
  const create = useMutation({
    mutationFn: () => adminApi.createVenue({
      cityId, name: form.name, address: form.address,
      amenities: form.amenities.split(',').map((s) => s.trim()).filter(Boolean),
    }),
    onSuccess: (v) => {
      toast(`Added ${v.name}`, 'success')
      setForm({ ...form, name: '', address: '' })
      queryClient.invalidateQueries({ queryKey: adminKeys.venues(city) })
    },
  })
  return (
    <form className="card h-fit space-y-3 p-5" onSubmit={(e) => { e.preventDefault(); create.mutate() }}>
      <h2 className="font-bold text-ink">2. Add a cinema</h2>
      {create.error && <Alert>{create.error.message}</Alert>}
      <select className="input" value={city} onChange={(e) => onCity(e.target.value)}>
        {cities.map((c) => <option key={c.id}>{c.name}</option>)}
      </select>
      <input className="input" placeholder="Name, e.g. Cineverse: Velachery" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
      <input className="input" placeholder="Address" value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} required />
      <input className="input" placeholder="Amenities (comma separated)" value={form.amenities} onChange={(e) => setForm({ ...form, amenities: e.target.value })} />
      <button className="btn-primary w-full" disabled={create.isPending || !cityId}>Add cinema</button>
      <p className="text-xs text-slate-500">Cinemas in {city}: {venues.map((v) => v.name).join(' · ') || 'none yet'}</p>
    </form>
  )
}

function AddScreen({ city }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const [venueId, setVenueId] = useState('')
  const [form, setForm] = useState({ name: 'Audi 3', screenType: 'STANDARD', layout: 'Small (60 seats)' })
  const { data: venues = [] } = useQuery({ queryKey: adminKeys.venues(city), queryFn: () => adminApi.venues(city), enabled: !!city })
  const { data: screens = [] } = useQuery({ queryKey: adminKeys.screens(venueId), queryFn: () => adminApi.screens(venueId), enabled: !!venueId })
  const create = useMutation({
    mutationFn: () => adminApi.createScreen(venueId, { name: form.name, screenType: form.screenType, rows: LAYOUTS[form.layout] }),
    onSuccess: (s) => {
      toast(`Added ${s.name} (${s.seatCount} seats)`, 'success')
      queryClient.invalidateQueries({ queryKey: adminKeys.screens(venueId) })
    },
  })
  return (
    <form className="card h-fit space-y-3 p-5" onSubmit={(e) => { e.preventDefault(); create.mutate() }}>
      <h2 className="font-bold text-ink">3. Add a screen</h2>
      {create.error && <Alert>{create.error.message}</Alert>}
      <select className="input" value={venueId} onChange={(e) => setVenueId(e.target.value)} required>
        <option value="">Cinema in {city}...</option>
        {venues.map((v) => <option key={v.id} value={v.id}>{v.name}</option>)}
      </select>
      <input className="input" placeholder="Screen name" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
      <div className="grid grid-cols-2 gap-3">
        <select className="input" value={form.screenType} onChange={(e) => setForm({ ...form, screenType: e.target.value })}>
          {['STANDARD', 'IMAX', 'DOLBY_ATMOS'].map((t) => <option key={t}>{t}</option>)}
        </select>
        <select className="input" value={form.layout} onChange={(e) => setForm({ ...form, layout: e.target.value })}>
          {Object.keys(LAYOUTS).map((l) => <option key={l}>{l}</option>)}
        </select>
      </div>
      <button className="btn-primary w-full" disabled={create.isPending}>Add screen</button>
      {venueId && <p className="text-xs text-slate-500">Screens: {screens.map((s) => `${s.name} (${s.seatCount})`).join(' · ') || 'none yet'}</p>}
      <p className="text-xs text-slate-400">Then schedule shows on it in the Shows tab.</p>
    </form>
  )
}
