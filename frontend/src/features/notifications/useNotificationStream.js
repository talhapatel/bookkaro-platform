import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { tokenStore } from '../../shared/api/http'
import { keys } from '../../shared/api/queryClient'
import { useToast } from '../../shared/components/Toaster'
import { parseSse } from './sse'

/**
 * Keeps ONE live connection to GET /api/v1/notifications/stream (Server-Sent Events) while the user is logged in.
 * When an event arrives: refresh the bell's data and show a toast. Returns true while connected.
 *
 * Why fetch() and not the browser's EventSource? EventSource cannot send headers, and our API needs
 * "Authorization: Bearer <jwt>". Putting the token in the URL (?token=...) would leak it into access logs.
 * fetch() + a stream reader gives us the same thing with the header.
 *
 * If the connection drops (deploy, Wi-Fi, server timeout) we reconnect after 5 s, then 10, 20, max 30 s.
 */
export function useNotificationStream(enabled = true) {
  const queryClient = useQueryClient()
  const toast = useToast()
  const [connected, setConnected] = useState(false)

  useEffect(() => {
    if (!enabled) return undefined
    const abort = new AbortController()
    let retryDelay = 5_000
    let retryTimer

    const onEvent = ({ event, data }) => {
      if (event === 'connected') {
        setConnected(true)
        retryDelay = 5_000
        queryClient.invalidateQueries({ queryKey: keys.notifications })   // catch up on anything missed while offline
      } else if (event === 'notification') {
        const notification = JSON.parse(data)
        queryClient.invalidateQueries({ queryKey: keys.notifications })
        toast(`🔔 ${notification.title}`, notification.type?.includes('FAILED') ? 'error' : 'success')
      }
    }

    const connect = async () => {
      const token = tokenStore.get()
      if (!token) return
      try {
        const response = await fetch('/api/v1/notifications/stream', {
          headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
          signal: abort.signal,
        })
        if (response.status === 401) return            // logged out / expired: the normal 401 flow handles it
        if (!response.ok || !response.body) throw new Error(`stream failed: ${response.status}`)

        const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
        let buffer = ''
        for (;;) {
          const { value, done } = await reader.read()
          if (done) break
          const parsed = parseSse(buffer + value)
          buffer = parsed.rest
          parsed.events.forEach(onEvent)
        }
      } catch {
        if (abort.signal.aborted) return                // component unmounted: stop quietly
      }
      setConnected(false)
      retryTimer = setTimeout(connect, retryDelay)
      retryDelay = Math.min(retryDelay * 2, 30_000)
    }

    connect()
    return () => {                                      // cleanup: logout / unmount closes the stream
      abort.abort()
      clearTimeout(retryTimer)
      setConnected(false)
    }
  }, [enabled, queryClient, toast])

  return connected
}
