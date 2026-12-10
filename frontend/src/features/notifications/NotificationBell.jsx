import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { get, post } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { useNotificationStream } from './useNotificationStream'

/**
 * In-app notifications written by notification-service when it consumes booking/payment events from Kafka.
 * New ones arrive LIVE over Server-Sent Events (useNotificationStream). The slow poll is only a safety net
 * for when the stream is down - while it is connected we don't poll at all.
 */
export function NotificationBell() {
  const [open, setOpen] = useState(false)
  const queryClient = useQueryClient()
  const live = useNotificationStream()
  const { data } = useQuery({
    queryKey: keys.notifications,
    queryFn: () => get('/notifications'),
    refetchInterval: live ? false : 60_000,
  })
  const markRead = useMutation({
    mutationFn: (id) => post(`/notifications/${id}/read`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.notifications }),
  })

  return (
    <div className="relative">
      <button className="relative rounded-full p-2 text-lg hover:bg-white/10" onClick={() => setOpen(!open)} aria-label="Notifications"
              title={live ? 'Live updates on' : 'Live updates reconnecting...'}>
        🔔
        {data?.unread > 0 && (
          <span className="absolute right-0 top-0 rounded-full bg-brand-600 px-1.5 text-[10px] font-bold text-white">{data.unread}</span>
        )}
      </button>
      {open && (
        <div className="absolute right-0 z-50 mt-2 max-h-96 w-80 overflow-y-auto rounded-xl border border-slate-200 bg-white text-ink shadow-xl">
          {(data?.items ?? []).length === 0 && <p className="p-4 text-sm text-slate-500">No notifications yet.</p>}
          {data?.items.map((n) => (
            <button key={n.id} onClick={() => !n.read && markRead.mutate(n.id)}
                    className={`block w-full border-b border-slate-100 p-3 text-left text-sm hover:bg-slate-50 ${n.read ? 'opacity-60' : ''}`}>
              <p className="font-semibold">{!n.read && <span className="mr-1 text-brand-600">●</span>}{n.title}</p>
              <p className="text-xs text-slate-500">{n.body}</p>
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
