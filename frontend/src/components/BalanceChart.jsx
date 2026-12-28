import { useEffect, useRef, useState } from 'react'
import { date, dateTime, money } from '../lib/format.js'

const HEIGHT = 220
const LEFT = 58
const RIGHT = 12
const TOP = 30
const BOTTOM = 24
const compact = new Intl.NumberFormat('en-IN', { notation: 'compact', maximumFractionDigits: 1 })

/**
 * Balance after each transaction, oldest first: [{at, balance}]. The balance jumps when money moves,
 * so this is a step line and not a slope. Numbers here only place pixels. The labels use the exact text.
 */
export function BalanceChart({ points }) {
  const [active, setActive] = useState(null)
  const [width, setWidth] = useState(640)
  const box = useRef(null)
  useEffect(() => {
    // Drawing at the real width keeps text and dots in shape on every screen.
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width))
    observer.observe(box.current)
    return () => observer.disconnect()
  }, [])

  const times = points.map((point) => new Date(point.at).getTime())
  const first = times[0]
  const span = Math.max(times.at(-1) - first, 1)
  const top = niceMaximum(Math.max(...points.map((point) => Number(point.balance))))
  const x = (time) => LEFT + ((time - first) / span) * (width - LEFT - RIGHT)
  const y = (value) => HEIGHT - BOTTOM - (value / top) * (HEIGHT - TOP - BOTTOM)
  const spots = points.map((point, index) => ({ ...point, x: x(times[index]), y: y(Number(point.balance)) }))
  const sameDay = date(points[0].at) === date(points.at(-1).at)
  const tick = sameDay ? dateTime : date
  const line = spots.map((spot, index) => (index === 0 ? `M${spot.x} ${spot.y}` : `H${spot.x}V${spot.y}`)).join('')
  const shown = active === null ? null : spots[active]

  function select(event) {
    const at = event.clientX - event.currentTarget.getBoundingClientRect().left
    let nearest = 0
    spots.forEach((spot, index) => {
      if (Math.abs(spot.x - at) <= Math.abs(spots[nearest].x - at)) nearest = index
    })
    setActive(nearest)
  }

  function step(event) {
    const move = { ArrowLeft: -1, ArrowRight: 1 }[event.key]
    if (!move) return
    event.preventDefault()
    setActive((current) => Math.min(Math.max((current ?? spots.length) + move, 0), spots.length - 1))
  }

  return (
    <div className="chart" ref={box}>
      <svg
        role="img" tabIndex={0}
        aria-label={`Balance from ${date(points[0].at)} to ${date(points.at(-1).at)}. Now ${money(points.at(-1).balance)}. The transactions page has every value.`}
        onPointerMove={select} onPointerDown={select} onPointerLeave={() => setActive(null)}
        onKeyDown={step} onBlur={() => setActive(null)}
      >
        {[0, top / 2, top].map((value) => (
          <g key={value}>
            <line className="grid-line" x1={LEFT} x2={width - RIGHT} y1={y(value)} y2={y(value)} />
            <text x={LEFT - 8} y={y(value) + 4} textAnchor="end">{compact.format(value)}</text>
          </g>
        ))}
        <path className="area" d={`${line}V${y(0)}H${LEFT}Z`} />
        <path className="line" d={line} />
        {shown && <line className="crosshair" x1={shown.x} x2={shown.x} y1={TOP} y2={y(0)} />}
        <circle className="dot" r="5" cx={(shown ?? spots.at(-1)).x} cy={(shown ?? spots.at(-1)).y} />
        <text x={LEFT} y={HEIGHT - 4}>{tick(points[0].at)}</text>
        <text x={width - RIGHT} y={HEIGHT - 4} textAnchor="end">{tick(points.at(-1).at)}</text>
      </svg>
      {shown && (
        <div className="tooltip" role="status" style={{ left: `clamp(130px, ${shown.x}px, calc(100% - 130px))` }}>
          <strong>{money(shown.balance)}</strong> · {dateTime(shown.at)}
        </div>
      )}
    </div>
  )
}

/** Rounds up to 1, 2 or 5 followed by zeros, so the axis has clean numbers. */
function niceMaximum(value) {
  if (value <= 0) return 1
  const power = 10 ** Math.floor(Math.log10(value))
  return [1, 2, 5, 10].map((step) => step * power).find((candidate) => candidate >= value)
}
