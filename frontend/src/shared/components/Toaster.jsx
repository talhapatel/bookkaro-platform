import { createContext, useCallback, useContext, useState } from 'react'

const ToastContext = createContext(() => {})

/** Minimal toast notifications: const toast = useToast(); toast('Saved!', 'success') */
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
      <div className="fixed bottom-24 left-1/2 z-50 flex -translate-x-1/2 flex-col gap-2">
        {toasts.map((t) => (
          <div key={t.id} className={`rounded-lg px-4 py-2 text-sm text-white shadow-lg ${colors[t.tone]}`}>{t.message}</div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export const useToast = () => useContext(ToastContext)
