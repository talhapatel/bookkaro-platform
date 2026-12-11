import { ErrorBoundary } from '../components/ErrorBoundary'

/**
 * Wraps a component in an ErrorBoundary that renders `fallback` on error.
 *   const SafeAssistantWidget = withErrorBoundary(AssistantWidget)
 */
export function withErrorBoundary(Component, fallback = null) {
  function Safe(props) {
    return (
      <ErrorBoundary fallback={fallback}>
        <Component {...props} />
      </ErrorBoundary>
    )
  }
  Safe.displayName = `withErrorBoundary(${Component.displayName || Component.name || 'Component'})`
  return Safe
}
