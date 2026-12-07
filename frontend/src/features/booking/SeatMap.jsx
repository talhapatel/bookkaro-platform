import { memo, useMemo } from 'react'
import { money, titleCase } from '../../shared/utils/format'

const seatStyle = (seat, selected) => {
  if (selected) return 'border-emerald-600 bg-emerald-500 text-white'
  if (seat.status === 'AVAILABLE') return 'border-emerald-500 bg-white text-emerald-700 hover:bg-emerald-50'
  return 'cursor-not-allowed border-slate-200 bg-slate-200 text-slate-400'
}

/** Rows next to each other with the same category form one priced block ("PRIME · Rs 260"). */
function groupRowsByCategory(rows) {
  const groups = []
  for (const row of rows) {
    const last = groups.at(-1)
    if (last && last.category === row.category) last.rows.push(row)
    else groups.push({ category: row.category, rows: [row] })
  }
  return groups
}

/**
 * ONE seat. React.memo = "only re-render me when my props change". A big hall has 200+ seats and the seat map
 * refreshes every 10 s; clicking one seat now re-renders ONE button instead of all of them.
 * memo only works because the parent passes stable props: a boolean, the same seat object, and an onToggle
 * created with useCallback (a new arrow function on every render would defeat memo).
 */
const Seat = memo(function Seat({ seat, selected, onToggle }) {
  return (
    <button type="button" disabled={seat.status !== 'AVAILABLE'}
            onClick={() => onToggle(seat)} style={{ gridColumn: seat.column + 1 }}
            aria-pressed={selected} aria-label={`Seat ${seat.label} ${seat.status.toLowerCase()}`}
            className={`h-7 rounded-t-md border text-[10px] font-semibold transition ${seatStyle(seat, selected)}`}>
      {seat.number}
    </button>
  )
})

/**
 * Draws the auditorium from data: each seat sits in its grid column (aisles = empty columns),
 * rows are grouped by category with the price as a header - just like a real cinema layout.
 */
export function SeatMap({ seatMap, selectedIds, onToggle }) {
  // useMemo: recompute only when the seat map data changes, not on every click
  const groups = useMemo(() => groupRowsByCategory(seatMap.rows), [seatMap.rows])
  const selected = useMemo(() => new Set(selectedIds), [selectedIds])   // O(1) lookups for 200+ seats
  const columns = `2rem repeat(${seatMap.maxColumns}, minmax(1.75rem, 2rem))`

  return (
    <div className="overflow-x-auto pb-4">
      <div className="mx-auto w-fit space-y-6">
        {groups.map((group) => (
          <div key={group.category}>
            <p className="mb-2 border-b border-slate-200 pb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">
              {titleCase(group.category)} · {money(seatMap.prices[group.category])}
            </p>
            <div className="space-y-1.5">
              {group.rows.map((row) => (
                <div key={row.label} className="grid items-center gap-1.5" style={{ gridTemplateColumns: columns }}>
                  <span className="text-xs font-semibold text-slate-400">{row.label}</span>
                  {row.seats.map((seat) => (
                    <Seat key={seat.id} seat={seat} selected={selected.has(seat.id)} onToggle={onToggle} />
                  ))}
                </div>
              ))}
            </div>
          </div>
        ))}
        <div className="pt-4 text-center">
          <div className="mx-auto h-2 w-3/4 rounded-full bg-gradient-to-r from-transparent via-sky-300 to-transparent" />
          <p className="mt-2 text-xs text-slate-400">All eyes this way please</p>
        </div>
        <div className="flex justify-center gap-5 text-xs text-slate-500">
          <span className="flex items-center gap-1"><i className="h-3 w-3 rounded border border-emerald-500" /> Available</span>
          <span className="flex items-center gap-1"><i className="h-3 w-3 rounded bg-emerald-500" /> Selected</span>
          <span className="flex items-center gap-1"><i className="h-3 w-3 rounded bg-slate-200" /> Sold / held</span>
        </div>
      </div>
    </div>
  )
}
