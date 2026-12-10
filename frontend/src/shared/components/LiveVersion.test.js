import { describe, expect, it } from 'vitest'
import { timeAgo } from './LiveVersion'

describe('timeAgo', () => {
  const now = Date.parse('2026-12-10T12:00:00Z')
  it('reads like a person would say it', () => {
    expect(timeAgo('2026-12-10T11:59:30Z', now)).toBe('just now')
    expect(timeAgo('2026-12-10T11:59:00Z', now)).toBe('1 minute ago')
    expect(timeAgo('2026-12-10T11:15:00Z', now)).toBe('45 minutes ago')
    expect(timeAgo('2026-12-10T09:00:00Z', now)).toBe('3 hours ago')
    expect(timeAgo('2026-12-08T12:00:00Z', now)).toBe('2 days ago')
  })
})
