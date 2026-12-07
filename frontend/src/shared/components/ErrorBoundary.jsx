import { Component } from 'react'

/**
 * ERROR BOUNDARY: catches errors thrown while RENDERING its children, so one broken widget does not blank the app.
 * (Like a try/catch around part of the screen.) It must be a CLASS component: there is no hook for
 * getDerivedStateFromError / componentDidCatch yet. Does NOT catch errors in event handlers or async code -
 * those are handled where they happen (React Query's error state, try/catch in handlers).
 *
 *   <ErrorBoundary>...</ErrorBoundary>                    full "this screen hit a snag" page
 *   <ErrorBoundary fallback={null}>...</ErrorBoundary>    just hide the broken part (see withErrorBoundary)
 */
export class ErrorBoundary extends Component {
  state = { error: null }

  static getDerivedStateFromError(error) {
    return { error }
  }

  componentDidCatch(error, info) {
    console.error('UI crashed', error, info.componentStack)
  }

  render() {
    if (!this.state.error) return this.props.children
    if (this.props.fallback !== undefined) return this.props.fallback
    return (
      <div className="mx-auto max-w-lg p-10 text-center">
        <p className="text-4xl">🎞️</p>
        <h1 className="mt-3 text-xl font-bold">This screen hit a snag</h1>
        <p className="mt-1 text-sm text-slate-500">{String(this.state.error.message)}</p>
        <button className="btn-primary mt-5" onClick={() => window.location.assign('/')}>Back to home</button>
      </div>
    )
  }
}
