import { Component } from 'react'

/**
 * Catches render errors in its children and shows a fallback instead of a blank page.
 * Class component because there is no hook for getDerivedStateFromError/componentDidCatch.
 * Errors in event handlers and async code are not caught here.
 *
 *   <ErrorBoundary>...</ErrorBoundary>                    full-page error
 *   <ErrorBoundary fallback={null}>...</ErrorBoundary>    hide the failed part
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
