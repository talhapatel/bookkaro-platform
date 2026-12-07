import { createContext, useCallback, useContext, useState } from 'react'
import { createPortal } from 'react-dom'

const ToastContext = createContext(() => {})

/**
 * Minimal toast notifications: const toast = useToast(); toast('Saved!', 'success')
 *
 * CONTEXT: any component can call useToast() without passing a prop through every level ("prop drilling").
 * useCallback: the toast function keeps the same identity between renders, so consumers do not re-render.
 * PORTAL: the toasts are rendered into <body>, outside the app's DOM tree, so no parent's overflow/z-index
 * can hide them - while they still live in the React tree (context and events work as usual).
 */
export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([])
  const toast = useCallback((message, tone = 'info') => {
    const id = crypto.randomUUID()
    setToasts((all) => [...all, { id, message, tone }])
    setTimeout(() => setToasts((all) => all.filter((t) => t.id !== id)), 4000)
  }, [])
  const colors = { info: 'bg-ink', success: 'bg-emerald-600', error: 'bg-red-600' }
  return (
    <ToastContext.Provider value={toast}>
      {children}
      {createPortal(
        <div className="fixed bottom-24 left-1/2 z-50 flex -translate-x-1/2 flex-col gap-2" role="status">
          {toasts.map((t) => (
            <div key={t.id} className={`rounded-lg px-4 py-2 text-sm text-white shadow-lg ${colors[t.tone]}`}>{t.message}</div>
          ))}
        </div>,
        document.body,
      )}
    </ToastContext.Provider>
  )
}

export const useToast = () => useContext(ToastContext)
