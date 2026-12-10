import { useEffect, useState } from 'react'

const REPO = 'https://github.com/talhapatel/bookkaro-platform/commit/'

/** "2 minutes ago" from an ISO time. */
export function timeAgo(iso, now = Date.now()) {
  const seconds = Math.max(0, Math.round((now - new Date(iso).getTime()) / 1000))
  if (seconds < 60) return 'just now'
  const units = [['day', 86400], ['hour', 3600], ['minute', 60]]
  for (const [name, size] of units) {
    const n = Math.floor(seconds / size)
    if (n >= 1) return `${n} ${name}${n > 1 ? 's' : ''} ago`
  }
  return 'just now'
}

/**
 * Footer badge: which commit is live and when it was deployed.
 * Reads /version.json, written by the frontend container when it starts (frontend/version.sh).
 * Push a change, wait for CI + Argo CD, reload: the commit id and "deployed ... ago" change.
 */
export function LiveVersion() {
  const [version, setVersion] = useState(null)
  const [, tick] = useState(0)

  useEffect(() => {
    fetch('/version.json', { cache: 'no-store' })
      .then((r) => (r.ok ? r.json() : null))
      .then(setVersion)
      .catch(() => setVersion(null))   // e.g. "npm run dev": no version file, no badge
    const timer = setInterval(() => tick((n) => n + 1), 60_000)   // keep "x minutes ago" fresh
    return () => clearInterval(timer)
  }, [])

  if (!version?.deployedAt) return null
  const local = version.commit === 'local'
  const deployed = new Date(version.deployedAt)
  const title = `Deployed ${deployed.toLocaleString()}` + (version.builtAt ? ` · commit from ${new Date(version.builtAt).toLocaleString()}` : '')
  return (
    <span title={title} data-testid="live-version">
      <span className="mr-1 inline-block h-2 w-2 rounded-full bg-emerald-500 align-middle" aria-hidden="true" />
      {local ? 'Local build' : (
        <>Live version <a className="font-mono hover:text-brand-600" href={REPO + version.commit} target="_blank" rel="noreferrer">{version.commit.slice(0, 7)}</a></>
      )}
      {' · deployed '}{timeAgo(version.deployedAt)}
    </span>
  )
}
