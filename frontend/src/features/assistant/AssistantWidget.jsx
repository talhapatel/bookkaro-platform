import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { get, post } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { useLocalStorage } from '../../shared/hooks/useLocalStorage'
import { useAuth } from '../auth/AuthContext'
import { useCity } from '../city/CityContext'

const SUGGESTIONS = [
  'What can I watch tonight?',
  'Book 2 seats for RRR tomorrow evening',
  'How much refund if I cancel 5 hours before?',
  'Cancel my latest booking',
]

/** Other screens (e.g. the Help page) can open the chat with a question: askAssistant('...') */
export function askAssistant(question) {
  window.dispatchEvent(new CustomEvent('bookkaro:ask', { detail: question }))
}

/**
 * Floating chat with "BookKaro Buddy" (Spring AI on the backend).
 * - The server keeps the conversation memory; we only send a conversationId.
 * - Show cards come from the TOOLS the model called (click -> seat map).
 * - Action cards are things the AI PREPARED (seats on hold, a cancellation). Only the customer's
 *   click (or a typed "yes") executes them - the AI never pays or cancels by itself.
 */
export function AssistantWidget() {
  const { user } = useAuth()
  const { city } = useCity()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [input, setInput] = useState('')
  const [messages, setMessages] = useState([])
  const [conversationId, setConversationId] = useState(null)
  const [settled, setSettled] = useState({}) // actionId -> result message
  const bottom = useRef(null)
  const { data: status } = useQuery({ queryKey: keys.assistantStatus, queryFn: () => get('/assistant/status'), staleTime: 30_000 })
  const ai = status?.ai
  const [model, setModel] = useLocalStorage('bookkaro.aiModel', '') // '' = server default
  const [mode, setMode] = useLocalStorage('bookkaro.aiMode', 'auto')

  const addBot = (reply) => setMessages((m) => [...m, { role: 'bot', shows: [], sources: [], actions: [], ...reply }])

  const send = useMutation({
    mutationFn: (message) => post('/assistant/chat', { conversationId, message, city, model: model || null, mode }),
    onSuccess: (reply) => {
      setConversationId(reply.conversationId)
      addBot(reply)
      if (reply.mode === 'action') queryClient.invalidateQueries({ queryKey: keys.bookings })
    },
    onError: (error) => {
      if (error.message?.includes('not downloaded') || error.message?.includes('not offered')) setModel('') // stale choice
      addBot({ answer: error.message, mode: 'error' })
    },
  })

  const decide = useMutation({
    mutationFn: ({ id, confirm }) => post(`/assistant/actions/${id}/${confirm ? 'confirm' : 'reject'}`),
    onSuccess: (result) => {
      setSettled((s) => ({ ...s, [result.actionId]: result }))
      addBot({ answer: result.message, mode: 'action', bookingId: result.status === 'DONE' ? result.bookingId : null })
      queryClient.invalidateQueries({ queryKey: keys.bookings })
    },
    onError: (error) => addBot({ answer: error.message, mode: 'error' }),
  })

  const ask = (text) => {
    const message = text.trim()
    if (!message || send.isPending) return
    setMessages((m) => [...m, { role: 'user', answer: message }])
    setInput('')
    send.mutate(message)
  }

  // "Try it in chat" buttons elsewhere in the app
  useEffect(() => {
    const onAsk = (event) => {
      setOpen(true)
      setInput(event.detail)
    }
    window.addEventListener('bookkaro:ask', onAsk)
    return () => window.removeEventListener('bookkaro:ask', onAsk)
  }, [])

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: 'smooth' })
  }, [messages, send.isPending])

  return (
    <>
      <button onClick={() => setOpen(!open)} aria-label="Open BookKaro assistant"
              className="fixed bottom-5 right-5 z-40 flex h-14 w-14 items-center justify-center rounded-full bg-brand-600 text-2xl text-white shadow-xl hover:bg-brand-700">
        {open ? '✕' : '✨'}
      </button>
      {open && (
        <div className="fixed bottom-24 right-5 z-40 flex h-[34rem] w-[23rem] max-w-[calc(100vw-2.5rem)] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl">
          <div className="bg-ink px-4 py-3 text-white">
            <div className="flex items-center justify-between">
              <p className="font-semibold">BookKaro Buddy</p>
              {messages.length > 0 && (
                <button className="text-xs text-slate-300 hover:text-white" onClick={() => { setMessages([]); setConversationId(null) }}>New chat</button>
              )}
            </div>
            <p className="text-xs text-slate-300" title={ai?.hint}>
              {ai?.aiEnabled
                ? `${ai.chatProvider} · RAG: ${status.ragStrategy} ${ai.modelReady ? '🟢' : '🟡'}`
                : 'Basic mode (no AI model)'}
            </p>
            {ai?.aiEnabled && (
              <div className="flex flex-wrap items-center gap-3">
                <ModelPicker value={model} onChange={setModel} />
                <label className="mt-1 flex items-center gap-2 text-[11px] text-slate-300"
                       title="Auto: the AI answers first; if it needs more than a minute a smaller model tries, then quick rules. Agent: AI only. Guided: quick rules first (fastest on a laptop).">
                  Mode
                  <select className="rounded bg-white/10 px-1 py-0.5 text-[11px] text-white" value={mode} onChange={(e) => setMode(e.target.value)}>
                    <option value="auto" className="text-ink">auto (AI first{status?.fallbackModel ? `, then ${status.fallbackModel}` : ''})</option>
                    <option value="agent" className="text-ink">agent</option>
                    <option value="guided" className="text-ink">guided (fast)</option>
                  </select>
                </label>
              </div>
            )}
            {ai && !(ai.modelReady && ai.warmedUp) && <p className="mt-1 text-[11px] text-amber-300">{ai.hint}</p>}
          </div>
          {!user ? (
            <div className="flex flex-1 flex-col items-center justify-center gap-3 p-6 text-center text-sm text-slate-600">
              <p>Sign in to chat - I can find shows, hold seats and book them for you after you confirm.</p>
              <Link to="/login" className="btn-primary" onClick={() => setOpen(false)}>Sign in</Link>
            </div>
          ) : (
            <>
              <div className="flex-1 space-y-3 overflow-y-auto p-4 text-sm">
                {messages.length === 0 && (
                  <div className="space-y-2">
                    <p className="text-slate-500">Hi {user.name.split(' ')[0]}! Ask about movies, book seats, or ask about refunds.</p>
                    {SUGGESTIONS.map((s) => (
                      <button key={s} className="block w-full rounded-lg border border-slate-200 px-3 py-2 text-left hover:border-brand-500" onClick={() => ask(s)}>{s}</button>
                    ))}
                  </div>
                )}
                {messages.map((m, i) => (
                  <Bubble key={i} message={m} settled={settled} busy={decide.isPending}
                          onDecide={(id, confirm) => decide.mutate({ id, confirm })} onNavigate={() => setOpen(false)} />
                ))}
                {send.isPending && <p className="animate-pulse text-slate-400">Buddy is thinking... (a local model can take up to a minute; a smaller one takes over if needed)</p>}
                <div ref={bottom} />
              </div>
              <form className="flex gap-2 border-t border-slate-200 p-3" onSubmit={(e) => { e.preventDefault(); ask(input) }}>
                <input className="input" placeholder="Ask anything..." value={input} maxLength={400} onChange={(e) => setInput(e.target.value)} />
                <button className="btn-primary" disabled={send.isPending}>Send</button>
              </form>
            </>
          )}
        </div>
      )}
    </>
  )
}

/** Pick a smaller model when answers are too slow (only downloaded models can be chosen). */
function ModelPicker({ value, onChange }) {
  const { data } = useQuery({ queryKey: ['assistant-models'], queryFn: () => get('/assistant/models'), staleTime: 30_000 })
  const models = data?.models ?? []
  if (models.length === 0) return null
  const current = models.some((m) => m.name === value && m.installed) ? value : data.defaultModel
  return (
    <label className="mt-1 flex items-center gap-2 text-[11px] text-slate-300">
      Model
      <select className="rounded bg-white/10 px-1 py-0.5 text-[11px] text-white" value={current}
              onChange={(e) => onChange(e.target.value === data.defaultModel ? '' : e.target.value)}
              title="Smaller models answer faster but follow instructions less reliably">
        {models.map((m) => (
          <option key={m.name} value={m.name} disabled={!m.installed} className="text-ink">
            {m.name}{m.isDefault ? ' (default)' : ''}{m.installed ? '' : ' - not downloaded'}
          </option>
        ))}
      </select>
    </label>
  )
}

function Bubble({ message, settled, busy, onDecide, onNavigate }) {
  if (message.role === 'user') {
    return <div className="ml-8 rounded-2xl rounded-br-sm bg-brand-600 px-3 py-2 text-white">{message.answer}</div>
  }
  const tone = message.mode === 'error' ? 'bg-red-50 text-red-700' : message.mode === 'action' ? 'bg-emerald-50 text-emerald-900' : 'bg-slate-100 text-slate-800'
  return (
    <div className="mr-4 space-y-2">
      <div className={`whitespace-pre-wrap break-words rounded-2xl rounded-bl-sm px-3 py-2 ${tone}`}>{message.answer}</div>
      {message.bookingId && (
        <Link to={`/bookings/${message.bookingId}`} onClick={onNavigate} className="text-xs font-semibold text-emerald-700">View ticket →</Link>
      )}
      {message.actions?.map((a) => (
        <ActionCard key={a.id} action={a} result={settled[a.id]} busy={busy} onDecide={onDecide} onNavigate={onNavigate} />
      ))}
      {message.shows?.map((s) => (
        <Link key={s.showId} to={`/shows/${s.showId}/seats`} onClick={onNavigate}
              className="block rounded-lg border border-emerald-500 px-3 py-2 hover:bg-emerald-50">
          <span className="font-semibold">{s.movie}</span>
          <span className="block text-xs text-slate-500">{s.venue} · {s.startsAt} · {s.language} {s.format}</span>
          <span className="text-xs font-semibold text-emerald-700">Select seats yourself →</span>
        </Link>
      ))}
      {(message.sources?.length > 0 || message.toolsUsed?.length > 0 || ['basic', 'guided', 'ai'].includes(message.mode)) && (
        <p className="text-[10px] text-slate-400">
          {{ basic: 'basic mode (no AI)', guided: 'guided', ai: 'agent' }[message.mode]}
          {message.sources?.length > 0 && ` · RAG sources: ${message.sources.join('; ')}`}
          {message.toolsUsed?.length > 0 && ` · tools: ${message.toolsUsed.join(', ')}`}
        </p>
      )}
    </div>
  )
}

/** Human-in-the-loop: what the AI prepared, waiting for the customer's decision. */
function ActionCard({ action, result, busy, onDecide, onNavigate }) {
  const pay = action.type === 'PAY_BOOKING'
  return (
    <div className="rounded-xl border-2 border-amber-400 bg-amber-50 p-3">
      <p className="text-xs font-bold uppercase tracking-wide text-amber-700">{pay ? 'Seats on hold - confirm to pay' : 'Confirm cancellation'}</p>
      <p className="mt-1 text-slate-800">{action.summary}</p>
      {result ? (
        <p className="mt-2 text-xs font-semibold text-slate-600">{result.status === 'DONE' ? '✅ Done' : result.status}</p>
      ) : (
        <div className="mt-2 flex flex-wrap gap-2">
          <button className="btn-primary py-1 text-xs" disabled={busy} onClick={() => onDecide(action.id, true)}>{action.confirmLabel}</button>
          <button className="rounded-lg border border-slate-300 px-3 py-1 text-xs hover:bg-white" disabled={busy} onClick={() => onDecide(action.id, false)}>{action.rejectLabel}</button>
          {pay && <Link to={`/checkout/${action.bookingId}`} onClick={onNavigate} className="px-1 py-1 text-xs text-brand-600 underline">Other payment methods</Link>}
        </div>
      )}
      {pay && !result && <p className="mt-1 text-[10px] text-slate-500">Sandbox card 4111 1111 1111 1111 - no real money. Hold expires {new Date(action.expiresAt).toLocaleTimeString()}.</p>}
    </div>
  )
}
