import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { Alert } from '../../shared/components/ui'
import { useAuth } from './AuthContext'

const DEMO_ACCOUNTS = [
  { label: 'Demo customer', email: 'demo@bookkaro.dev', password: 'Demo@1234' },
  { label: 'Admin', email: 'admin@bookkaro.dev', password: 'Admin@1234' },
]

function AuthShell({ title, subtitle, children }) {
  return (
    <div className="mx-auto max-w-md px-4 py-12">
      <div className="card p-8">
        <h1 className="text-2xl font-bold text-ink">{title}</h1>
        <p className="mt-1 text-sm text-slate-500">{subtitle}</p>
        <div className="mt-6">{children}</div>
      </div>
    </div>
  )
}

export function LoginPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const from = useLocation().state?.from ?? '/'
  const [form, setForm] = useState({ email: '', password: '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const submit = async (credentials) => {
    setBusy(true)
    setError(null)
    try {
      await signIn(credentials.email, credentials.password)
      navigate(from, { replace: true })
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Welcome back" subtitle="Sign in to book tickets and chat with BookKaro Buddy.">
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); submit(form) }}>
        {error && <Alert>{error}</Alert>}
        <div>
          <label className="label" htmlFor="email">Email</label>
          <input id="email" className="input" type="email" required value={form.email}
                 onChange={(e) => setForm({ ...form, email: e.target.value })} />
        </div>
        <div>
          <label className="label" htmlFor="password">Password</label>
          <input id="password" className="input" type="password" required value={form.password}
                 onChange={(e) => setForm({ ...form, password: e.target.value })} />
        </div>
        <button className="btn-primary w-full" disabled={busy}>{busy ? 'Signing in...' : 'Sign in'}</button>
      </form>
      <div className="mt-6 rounded-xl bg-slate-50 p-4">
        <p className="label">One-click demo accounts</p>
        <div className="mt-2 flex flex-wrap gap-2">
          {DEMO_ACCOUNTS.map((a) => (
            <button key={a.email} className="btn-outline" disabled={busy} onClick={() => submit(a)}>{a.label}</button>
          ))}
        </div>
      </div>
      <p className="mt-6 text-center text-sm text-slate-500">
        New here? <Link className="font-semibold text-brand-600" to="/register" state={{ from }}>Create an account</Link>
      </p>
    </AuthShell>
  )
}

export function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const from = useLocation().state?.from ?? '/'
  const [form, setForm] = useState({ name: '', email: '', phone: '', password: '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const field = (name, label, type = 'text') => (
    <div>
      <label className="label" htmlFor={name}>{label}</label>
      <input id={name} className="input" type={type} value={form[name]} required={name !== 'phone'}
             onChange={(e) => setForm({ ...form, [name]: e.target.value })} />
      {error?.fieldErrors?.[name] && <p className="mt-1 text-xs text-red-600">{error.fieldErrors[name]}</p>}
    </div>
  )

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await register(form)
      navigate(from, { replace: true })
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Create your account" subtitle="Get FIRST50 - 50% off your first booking.">
      <form className="space-y-4" onSubmit={submit}>
        {error && <Alert>{error.message}</Alert>}
        {field('name', 'Full name')}
        {field('email', 'Email', 'email')}
        {field('phone', 'Phone (optional, for SMS tickets)')}
        {field('password', 'Password (min 8 characters)', 'password')}
        <button className="btn-primary w-full" disabled={busy}>{busy ? 'Creating...' : 'Create account'}</button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-500">
        Already registered? <Link className="font-semibold text-brand-600" to="/login">Sign in</Link>
      </p>
    </AuthShell>
  )
}
