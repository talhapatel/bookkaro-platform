import { ErrorBoundary } from '../components/ErrorBoundary'

/**
 * HOC: if this component crashes while rendering, show `fallback` instead of breaking the whole page.
 *   const SafeAssistantWidget = withErrorBoundary(AssistantWidget)   // a broken chat widget just disappears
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
