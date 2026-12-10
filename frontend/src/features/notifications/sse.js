/**
 * Tiny parser for the Server-Sent Events text format. The server writes blocks separated by a blank line:
 *
 *   event: notification
 *   id: 42
 *   data: {"id":42,"title":"Booking confirmed"}
 *
 *   : keep-alive              <- a comment (heartbeat), ignored
 *
 * Network chunks can cut a block anywhere, so we keep the unfinished tail and wait for more text.
 * Pure function (no React, no fetch) -> easy to unit test.
 *
 * @returns {{ events: {event: string, id?: string, data: string}[], rest: string }}
 */
export function parseSse(buffer) {
  const text = buffer.replace(/\r\n/g, '\n')
  const blocks = text.split('\n\n')
  const rest = blocks.pop()          // last piece may be incomplete
  const events = []
  for (const block of blocks) {
    const event = { event: 'message', data: '' }
    const data = []
    for (const line of block.split('\n')) {
      if (line === '' || line.startsWith(':')) continue    // comment / heartbeat
      const colon = line.indexOf(':')
      const field = colon === -1 ? line : line.slice(0, colon)
      const value = colon === -1 ? '' : line.slice(colon + 1).replace(/^ /, '')
      if (field === 'event') event.event = value
      else if (field === 'id') event.id = value
      else if (field === 'data') data.push(value)
    }
    if (data.length > 0) events.push({ ...event, data: data.join('\n') })
  }
  return { events, rest }
}
