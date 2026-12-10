import { useState } from 'react'
import { Link } from 'react-router'
import { askAssistant } from '../assistant/AssistantWidget'
import { DEMO_ACCOUNTS, LOCAL_URLS, PUBLIC_DEMO, SCENARIOS, SCREEN_CONCEPTS, TEST_PAYMENTS } from './helpContent'

const TABS = [
  { id: 'start', label: 'Quick start' },
  { id: 'scenarios', label: 'Play scenarios' },
  { id: 'concepts', label: 'Screen → system design' },
  { id: 'architecture', label: 'How it fits together' },
]

/** "How do I use this app and what can I learn from it?" - one page for first-time visitors. */
export function HelpPage() {
  const [tab, setTab] = useState('start')
  return (
    <div className="mx-auto max-w-5xl px-4 py-8">
      <h1 className="text-3xl font-black text-ink">Help & learning guide</h1>
      <p className="mt-1 text-slate-600">
        BookKaro is a BookMyShow-style app built to learn full-stack Java + Gen AI. Use it like a customer, then see what happens behind each screen.
      </p>
      <div className="mt-6 flex flex-wrap gap-2 border-b border-slate-200" role="tablist">
        {TABS.map((t) => (
          <button key={t.id} role="tab" aria-selected={tab === t.id} onClick={() => setTab(t.id)}
                  className={`-mb-px border-b-2 px-4 py-2 text-sm font-semibold ${tab === t.id ? 'border-brand-600 text-brand-600' : 'border-transparent text-slate-500 hover:text-ink'}`}>
            {t.label}
          </button>
        ))}
      </div>
      <div className="mt-6">
        {tab === 'start' && <QuickStart />}
        {tab === 'scenarios' && <Scenarios />}
        {tab === 'concepts' && <Concepts />}
        {tab === 'architecture' && <Architecture />}
      </div>
    </div>
  )
}

function QuickStart() {
  return (
    <div className="grid gap-6 md:grid-cols-2">
      <section className="card p-5">
        <h2 className="font-bold text-ink">1. Sign in with a demo account</h2>
        <table className="mt-3 w-full text-sm">
          <tbody>
            {DEMO_ACCOUNTS.map((a) => (
              <tr key={a.email} className="border-t border-slate-100">
                <td className="py-1.5 pr-2 text-slate-500">{a.role}</td>
                <td className="font-mono text-xs">{a.email}</td>
                <td className="font-mono text-xs">{a.password}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <Link to="/login" className="btn-primary mt-3">Sign in</Link>
      </section>
      <section className="card p-5">
        <h2 className="font-bold text-ink">2. Pay with sandbox details (no real money)</h2>
        <ul className="mt-3 space-y-1 text-sm">
          {TEST_PAYMENTS.map((p) => (
            <li key={p.what} className="flex justify-between gap-2 border-t border-slate-100 pt-1">
              <span className="text-slate-500">{p.what}</span><span className="font-mono text-xs">{p.value}</span>
            </li>
          ))}
        </ul>
      </section>
      <section className="card p-5">
        <h2 className="font-bold text-ink">3. A 2-minute tour</h2>
        <ol className="mt-3 list-decimal space-y-1 pl-5 text-sm text-slate-700">
          <li>Pick your city (top right) and open a movie.</li>
          <li>Choose a showtime, tap seats, try coupon <b>FIRST50</b>.</li>
          <li>Pay with the sandbox card - watch the bell 🔔 for your e-ticket.</li>
          <li>Open the ✨ chat: ask "What can I watch tonight?" or "Book 2 seats for RRR tomorrow".</li>
          {!PUBLIC_DEMO && <li>Sign in as admin and open <b>Admin</b>: add cinemas, edit movies and posters, schedule shows, upload RAG documents.</li>}
          <li>Chat feels slow? Pick a smaller model in the chat header.</li>
        </ol>
      </section>
      {PUBLIC_DEMO ? (
        <section className="card p-5">
          <h2 className="font-bold text-ink">4. Run it yourself</h2>
          <p className="mt-3 text-sm text-slate-700">
            This is a live demo of an open learning project. The code, the docs and the admin console are yours to explore
            locally: <a className="text-brand-600 hover:underline" href="https://github.com/talhapatel/bookkaro-platform" target="_blank" rel="noreferrer">github.com/talhapatel/bookkaro-platform</a>
            {' '}→ <code>docker compose up -d --build</code>. Demo data may be reset at any time.
          </p>
        </section>
      ) : (
      <section className="card p-5">
        <h2 className="font-bold text-ink">4. Useful local links</h2>
        <ul className="mt-3 space-y-1 text-sm">
          {LOCAL_URLS.map((u) => (
            <li key={u.url} className="flex justify-between gap-2 border-t border-slate-100 pt-1">
              <span className="text-slate-500">{u.name}</span>
              <a className="font-mono text-xs text-brand-600 hover:underline" href={u.url} target="_blank" rel="noreferrer">{u.url.replace('http://', '')}</a>
            </li>
          ))}
        </ul>
        <p className="mt-3 text-xs text-slate-500">
          Start: <code>docker compose up -d --build</code> (everything, Grafana and Kafka UI included) · AI: free Groq key in <code>.env</code>, or local: <code>docker compose --profile ollama up -d --build</code> · fresh demo data: <code>./run.sh reset && ./run.sh</code>
        </p>
      </section>
      )}
    </div>
  )
}

function Scenarios() {
  return (
    <div className="grid gap-4 md:grid-cols-2">
      {SCENARIOS.map((s) => (
        <section key={s.id} className="card flex flex-col p-5">
          <div className="flex items-start justify-between gap-2">
            <h2 className="font-bold text-ink">{s.title}</h2>
            <span className="chip border-brand-200 text-brand-600">{s.level}</span>
          </div>
          {s.needs && <p className="mt-1 text-xs text-amber-700">Needs: <code>{s.needs}</code></p>}
          <ol className="mt-3 list-decimal space-y-1 pl-5 text-sm text-slate-700">
            {s.steps.map((step) => <li key={step}>{step}</li>)}
          </ol>
          <p className="mt-3 text-sm"><b className="text-slate-500">Watch: </b>{s.observe}</p>
          <p className="mt-1 text-sm"><b className="text-slate-500">Idea: </b>{s.concept}</p>
          {s.ask && (
            <button className="btn-outline mt-auto self-start" style={{ marginTop: '0.75rem' }} onClick={() => askAssistant(s.ask)}>
              ✨ Try in chat: “{s.ask}”
            </button>
          )}
        </section>
      ))}
    </div>
  )
}

function Concepts() {
  return (
    <div className="card overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500">
          <tr><th className="p-3">Screen</th><th className="p-3">System design concepts</th><th className="p-3">Read the code</th></tr>
        </thead>
        <tbody>
          {SCREEN_CONCEPTS.map((row) => (
            <tr key={row.screen} className="border-t border-slate-100 align-top">
              <td className="p-3 font-semibold text-ink">{row.screen}</td>
              <td className="p-3">
                <div className="flex flex-wrap gap-1">
                  {row.concepts.map((c) => <span key={c} className="chip border-slate-200 text-slate-700">{c}</span>)}
                </div>
              </td>
              <td className="p-3 font-mono text-xs text-slate-500">{row.where}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Architecture() {
  return (
    <div className="space-y-4 text-sm text-slate-700">
      <section className="card p-5">
        <h2 className="font-bold text-ink">Six microservices behind one API gateway</h2>
        <pre className="mt-3 overflow-x-auto rounded-lg bg-ink p-4 text-xs leading-relaxed text-slate-100">{`React (Vite) ──HTTP/JWT──► API gateway (nginx) ──/api/v1/<area>──► the owning service
                                ├─ identity-service      :8081  users, login, JWT
                                ├─ catalog-service       :8082  cities, cinemas, movies, shows
                                ├─ booking-service       :8083  seats, holds, pricing, refunds
                                ├─ payment-service       :8084  gateways, webhooks, reconciliation
                                ├─ notification-service  :8085  email / SMS / in-app
                                └─ assistant-service     :8086  Spring AI: RAG, tools, MCP server
   ask = HTTP /internal/** (service token)   ·   tell = Kafka events (outbox -> topic per service)
   one database per service · Redis (cache, rate limits) · Kafka · Ollama / Groq / Gemini`}</pre>
      </section>
      <section className="card p-5">
        <h2 className="font-bold text-ink">How the AI books safely</h2>
        <pre className="mt-3 overflow-x-auto rounded-lg bg-ink p-4 text-xs leading-relaxed text-slate-100">{`you: "book 2 seats for RRR tomorrow"
  LLM ─► findShowtimes(city, "RRR", "tomorrow")     read tool
  LLM ─► holdSeats(showId, 2)                        prepare tool: seats HELD 8 min, PendingAction created
  UI  ◄─ yellow card  [Confirm & pay]  [Release seats]
you: click Confirm (or type "yes")  ─► ActionService ─► payment-service ─► Kafka saga confirms booking
The LLM never calls the payment - plain Java does, after your click.`}</pre>
      </section>
      <section className="card p-5">
        <h2 className="font-bold text-ink">Read next (in the repo)</h2>
        <ul className="mt-2 list-disc space-y-1 pl-5">
          <li><code>docs/START_HERE.md</code> - run it, then read the code in this order</li>
          <li><code>docs/ARCHITECTURE.md</code>, <code>docs/DESIGN_PATTERNS.md</code> - every pattern with the file that uses it</li>
          <li><code>docs/GEN_AI.md</code> - RAG, tools, MCP, memory, evaluation</li>
          <li><code>docs/MICROSERVICES.md</code>, <code>docs/KAFKA.md</code> - gateway, discovery, events, resilience</li>
          <li><code>docs/INTERVIEW_GUIDE.md</code> - explain all of this in an interview</li>
        </ul>
      </section>
    </div>
  )
}
