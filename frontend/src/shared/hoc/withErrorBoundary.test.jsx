import { render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { withErrorBoundary } from './withErrorBoundary'

function Broken() {
  throw new Error('boom')
}

function Fine({ name }) {
  return <p>Hello {name}</p>
}

describe('withErrorBoundary (a higher-order component)', () => {
  it('passes props through when nothing goes wrong', () => {
    const SafeFine = withErrorBoundary(Fine)
    render(<SafeFine name="Asha" />)
    expect(screen.getByText('Hello Asha')).toBeTruthy()
    expect(SafeFine.displayName).toBe('withErrorBoundary(Fine)')
  })

  it('shows the fallback instead of crashing the page', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})   // React logs caught render errors
    const SafeBroken = withErrorBoundary(Broken, <p>Chat is unavailable</p>)
    render(<SafeBroken />)
    expect(screen.getByText('Chat is unavailable')).toBeTruthy()
  })
})
