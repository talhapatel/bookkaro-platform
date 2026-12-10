import { describe, expect, it } from 'vitest'
import { parseSse } from './sse'

describe('parseSse', () => {
  it('reads named events and ignores heartbeats', () => {
    const { events, rest } = parseSse('event:connected\ndata:ok\n\n: keep-alive\n\nid:42\nevent:notification\ndata:{"id":42}\n\n')
    expect(events).toEqual([
      { event: 'connected', data: 'ok' },
      { event: 'notification', id: '42', data: '{"id":42}' },
    ])
    expect(rest).toBe('')
  })

  it('keeps a block that was cut in the middle for the next chunk', () => {
    const first = parseSse('event:notification\ndata:{"id"')
    expect(first.events).toEqual([])
    const second = parseSse(first.rest + ':1}\n\n')
    expect(second.events).toEqual([{ event: 'notification', data: '{"id":1}' }])
  })

  it('joins multi-line data and handles CRLF', () => {
    expect(parseSse('data: a\r\ndata: b\r\n\r\n').events).toEqual([{ event: 'message', data: 'a\nb' }])
  })
})
