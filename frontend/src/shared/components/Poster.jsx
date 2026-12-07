import { useState } from 'react'

/**
 * Movie poster: the real image when the backend has one (TMDB, optional), otherwise - or if the image
 * fails to load - a generated gradient from the movie's colour + its title. The page never shows a broken image.
 */
export function Poster({ title, color = '#6d28d9', url, certificate, className = '', size = 'md' }) {
  const [failed, setFailed] = useState(false)
  const text = size === 'lg' ? 'text-3xl' : size === 'sm' ? 'text-sm' : 'text-xl'
  const badge = certificate && (
    <span className="absolute right-3 top-3 rounded border border-white/50 bg-black/40 px-1.5 text-[10px] font-bold text-white">{certificate}</span>
  )

  if (url && !failed) {
    return (
      <div className={`relative aspect-[2/3] overflow-hidden rounded-xl bg-slate-800 shadow-md ${className}`}>
        <img src={url} alt={`${title} poster`} loading="lazy" referrerPolicy="no-referrer"
             className="h-full w-full object-cover" onError={() => setFailed(true)} />
        {badge}
      </div>
    )
  }
  return (
    <div
      className={`relative flex aspect-[2/3] flex-col justify-end overflow-hidden rounded-xl p-3 text-white shadow-md ${className}`}
      style={{ background: `linear-gradient(160deg, ${color} 0%, #0f172a 95%)` }}
      aria-label={`${title} poster`}
    >
      <span className="absolute right-[-20%] top-[-10%] h-2/3 w-2/3 rounded-full bg-white/10 blur-2xl" />
      <span className="absolute left-3 top-3 text-2xl opacity-80">🎬</span>
      {badge}
      <span className={`relative font-black leading-tight drop-shadow ${text}`}>{title}</span>
    </div>
  )
}
