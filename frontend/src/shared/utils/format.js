const rupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 2 })

export const money = (value) => rupees.format(Number(value ?? 0))

/** "2026-12-08T20:30:00" -> "8:30 PM" (show times are cinema local time, no time zone) */
export const time = (iso) =>
  new Date(iso).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit', hour12: true }).toUpperCase()

export const dateLong = (iso) =>
  new Date(iso).toLocaleDateString('en-IN', { weekday: 'short', day: 'numeric', month: 'short' })

export const dateTime = (iso) => `${dateLong(iso)}, ${time(iso)}`

export const duration = (minutes) => `${Math.floor(minutes / 60)}h ${minutes % 60}m`

/** "2026-12-08" -> { day: "TUE", date: 8, month: "DEC" } for the date strip */
export const dayChip = (isoDate) => {
  const d = new Date(`${isoDate}T00:00:00`)
  return {
    day: d.toLocaleDateString('en-IN', { weekday: 'short' }).toUpperCase(),
    date: d.getDate(),
    month: d.toLocaleDateString('en-IN', { month: 'short' }).toUpperCase(),
  }
}

export const titleCase = (s) => (s ? s.charAt(0) + s.slice(1).toLowerCase().replaceAll('_', ' ') : '')
