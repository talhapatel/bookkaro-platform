import { useEffect, useState } from 'react'

/** Seconds left until `isoInstant` (updates every second). */
export function useCountdown(isoInstant) {
  const target = isoInstant ? new Date(isoInstant).getTime() : 0
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    if (!target) return undefined
    const id = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(id)
  }, [target])
  return target ? Math.max(0, Math.floor((target - now) / 1000)) : 0
}
