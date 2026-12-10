import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Alert, Badge } from '../../../shared/components/ui'
import { useToast } from '../../../shared/components/Toaster'
import { adminApi, adminKeys } from '../api'

/**
 * AI & RAG admin:
 *  - Documents: the knowledge the assistant answers from. Upload Markdown -> it is split into chunks on "## "
 *    headings -> indexed (keywords or pgvector) -> the chat can cite it within seconds.
 *  - Models: download extra local models (Ollama) that users can pick in the chat.
 */
export function AiTab() {
  const [selected, setSelected] = useState(null)
  return (
    <>
      <div className="grid gap-6 lg:grid-cols-[1fr_1fr]">
        <Documents selected={selected} onSelect={setSelected} />
        {selected ? <DocumentView name={selected} onClose={() => setSelected(null)} /> : <UploadDocument onSaved={setSelected} />}
      </div>
      <Models />
    </>
  )
}

function Documents({ selected, onSelect }) {
  const { data: docs = [] } = useQuery({ queryKey: adminKeys.documents, queryFn: adminApi.documents })
  return (
    <div className="card p-5">
      <div className="flex items-center justify-between">
        <h2 className="font-bold text-ink">RAG documents ({docs.length})</h2>
        <button className="btn-outline py-1 text-xs" onClick={() => onSelect(null)}>+ Upload document</button>
      </div>
      <p className="mt-1 text-xs text-slate-500">Built-in ones ship with the app; uploaded ones are stored in Postgres.</p>
      <table className="mt-3 w-full text-left text-sm">
        <thead className="text-xs uppercase text-slate-400"><tr><th className="py-2">Document</th><th>Source</th><th>Chunks</th></tr></thead>
        <tbody className="divide-y divide-slate-100">
          {docs.map((d) => (
            <tr key={d.name} className={`cursor-pointer hover:bg-slate-50 ${selected === d.name ? 'bg-brand-50' : ''}`} onClick={() => onSelect(d.name)}>
              <td className="py-2"><p className="font-semibold text-ink">{d.title}</p><p className="font-mono text-[11px] text-slate-400">{d.name}</p></td>
              <td><Badge tone={d.source === 'UPLOADED' ? 'green' : 'slate'}>{d.source === 'UPLOADED' ? 'uploaded' : 'built-in'}</Badge></td>
              <td>{d.chunks}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function DocumentView({ name, onClose }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const { data: doc } = useQuery({ queryKey: adminKeys.document(name), queryFn: () => adminApi.document(name) })
  const remove = useMutation({
    mutationFn: () => adminApi.deleteDocument(name),
    onSuccess: () => {
      toast(`Deleted ${name}`, 'success')
      queryClient.invalidateQueries({ queryKey: adminKeys.documents })
      onClose()
    },
    onError: (e) => toast(e.message, 'error'),
  })
  if (!doc) return <div className="card p-5 text-sm text-slate-400">Loading...</div>
  return (
    <div className="card max-h-[36rem] space-y-3 overflow-y-auto p-5">
      <div className="flex items-start justify-between gap-2">
        <div><h2 className="font-bold text-ink">{doc.title}</h2><p className="font-mono text-xs text-slate-400">bookkaro://policies/{doc.name}</p></div>
        <div className="flex gap-2">
          {doc.source === 'UPLOADED' && <button className="btn-ghost text-xs text-red-600" onClick={() => remove.mutate()}>Delete</button>}
          <button className="btn-ghost text-xs" onClick={onClose}>Close</button>
        </div>
      </div>
      <p className="text-xs text-slate-500">How RAG sees it: {doc.chunks.length} chunks (one per "## " section). The best 1-2 are put into the prompt.</p>
      {doc.chunks.map((c) => (
        <div key={c.id} className="rounded-lg border border-slate-200 p-3">
          <p className="text-xs font-bold text-brand-600">{c.section}</p>
          <p className="mt-1 whitespace-pre-wrap text-sm text-slate-700">{c.content}</p>
        </div>
      ))}
    </div>
  )
}

const SAMPLE = `# Food and Beverages

## Can I bring outside food?
Outside food is not allowed. Sealed water bottles are fine.

## Popcorn combos
The large popcorn combo costs Rs 450 and includes two soft drinks.`

function UploadDocument({ onSaved }) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const [form, setForm] = useState({ name: '', title: '', content: '' })
  const save = useMutation({
    mutationFn: () => adminApi.saveDocument(form.name, { title: form.title || null, content: form.content }),
    onSuccess: (d) => {
      toast(`Indexed ${d.title}: ${d.chunks} chunks`, 'success')
      queryClient.invalidateQueries({ queryKey: adminKeys.documents })
      queryClient.invalidateQueries({ queryKey: adminKeys.document(d.name) })
      onSaved(d.name)
    },
  })
  const readFile = async (file) => {
    if (!file) return
    const content = await file.text()
    const name = file.name.replace(/\.(md|markdown|txt)$/i, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
    setForm({ ...form, name, content })
  }
  return (
    <form className="card space-y-3 p-5" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
      <h2 className="font-bold text-ink">Upload a document</h2>
      <p className="text-xs text-slate-500">Markdown works best: a "# Title" and one "## Question or topic" per section. Same name again = replace.</p>
      {save.error && <Alert>{save.error.message}</Alert>}
      <input className="input" type="file" accept=".md,.markdown,.txt" onChange={(e) => readFile(e.target.files[0])} />
      <div className="grid grid-cols-2 gap-3">
        <input className="input" placeholder="name, e.g. food-and-beverages" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
        <input className="input" placeholder="Title (optional)" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />
      </div>
      <textarea className="input font-mono text-xs" rows={10} placeholder={SAMPLE} value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} required />
      <div className="flex gap-2">
        <button className="btn-primary flex-1" disabled={save.isPending}>Upload & index</button>
        <button type="button" className="btn-outline" onClick={() => setForm({ name: 'food-and-beverages', title: '', content: SAMPLE })}>Use sample</button>
      </div>
      <p className="text-xs text-slate-400">Then ask the chat: "How much is the popcorn combo?" - the answer cites this document.</p>
    </form>
  )
}

function Models() {
  const toast = useToast()
  const [custom, setCustom] = useState('')
  const { data: models = [], refetch } = useQuery({
    queryKey: adminKeys.models, queryFn: adminApi.models,
    refetchInterval: (q) => (q.state.data?.some((m) => m.downloading) ? 5000 : false),
  })
  const download = useMutation({
    mutationFn: adminApi.downloadModel,
    onSuccess: (_, model) => { toast(`Downloading ${model} in the background...`, 'success'); refetch() },
    onError: (e) => toast(e.message, 'error'),
  })
  return (
    <div className="card p-5">
      <h2 className="font-bold text-ink">AI models</h2>
      <p className="mt-1 text-xs text-slate-500">Users pick a model in the chat header. Smaller = faster but less reliable with tools. Download needs Ollama (docker compose --profile ollama).</p>
      {models.length === 0 && <p className="mt-3 text-sm text-slate-400">AI is off - add a Groq key to .env, or use the Ollama profile (see .env.example).</p>}
      <table className="mt-3 w-full text-left text-sm">
        <tbody className="divide-y divide-slate-100">
          {models.map((m) => (
            <tr key={m.name}>
              <td className="py-2 font-mono text-xs">{m.name}{m.isDefault && <Badge tone="green">default</Badge>}</td>
              <td className="text-xs text-slate-500">{m.note}{m.sizeGb ? ` · ${m.sizeGb} GB` : ''}</td>
              <td className="text-right">
                {m.installed ? <span className="text-xs text-emerald-700">ready</span>
                  : m.downloading ? <span className="animate-pulse text-xs text-amber-600">downloading...</span>
                    : <button className="btn-outline py-1 text-xs" onClick={() => download.mutate(m.name)}>Download</button>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {models.length > 0 && (
        <form className="mt-3 flex gap-2" onSubmit={(e) => { e.preventDefault(); download.mutate(custom); setCustom('') }}>
          <input className="input" placeholder="Any Ollama model, e.g. gemma3:1b" value={custom} onChange={(e) => setCustom(e.target.value)} />
          <button className="btn-outline">Download</button>
        </form>
      )}
    </div>
  )
}
