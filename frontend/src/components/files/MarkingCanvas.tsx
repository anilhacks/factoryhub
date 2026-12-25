import { useRef, useState, type PointerEvent } from 'react'

/** A rectangle as fractions of the page from its top left (0..1), so it fits any rendering size. */
export interface Rect {
  x: number
  y: number
  width: number
  height: number
}

export interface MarkedArea {
  rect: Rect
  label: string
  /** Border and fill classes of the box. */
  className: string
  /** Shows a × on the box when given. */
  onRemove?: () => void
}

/**
 * A page image with rectangles on it (D-46: anonymisation areas and query mark-ups). Dragging draws a new
 * rectangle when {@link onDraw} is given; without it the page is read-only.
 */
export function MarkingCanvas({
  imageUrl,
  aspect,
  areas,
  onDraw,
}: {
  imageUrl: string
  aspect: number
  areas: MarkedArea[]
  onDraw?: (rect: Rect) => void
}) {
  const box = useRef<HTMLDivElement>(null)
  const [start, setStart] = useState<{ x: number; y: number } | null>(null)
  const [current, setCurrent] = useState<{ x: number; y: number } | null>(null)

  const point = (event: PointerEvent) => {
    const bounds = box.current!.getBoundingClientRect()
    return {
      x: Math.min(Math.max((event.clientX - bounds.left) / bounds.width, 0), 1),
      y: Math.min(Math.max((event.clientY - bounds.top) / bounds.height, 0), 1),
    }
  }
  const drawing = start && current ? toRect(start, current) : null

  return (
    <div className="overflow-auto rounded-lg border border-line bg-page p-2">
      <div
        ref={box}
        className={`relative mx-auto w-full max-w-[1100px] touch-none select-none ${onDraw ? 'cursor-crosshair' : ''}`}
        style={{ aspectRatio: String(aspect) }}
        onPointerDown={(event) => {
          if (!onDraw || (event.target as HTMLElement).dataset.remove) return
          event.currentTarget.setPointerCapture(event.pointerId)
          setStart(point(event))
          setCurrent(point(event))
        }}
        onPointerMove={(event) => start && setCurrent(point(event))}
        onPointerUp={() => {
          if (onDraw && drawing && drawing.width > 0.005 && drawing.height > 0.005) onDraw(drawing)
          setStart(null)
          setCurrent(null)
        }}
      >
        <img src={imageUrl} alt="Page preview" className="pointer-events-none absolute inset-0 h-full w-full" draggable={false} />
        {areas.map((area, index) => (
          <div key={index} className={`absolute border-2 ${area.className}`} style={position(area.rect)}>
            <span className="absolute left-0 top-0 flex items-center gap-1 bg-white/90 px-1 text-[10px] font-semibold">
              {area.label}
              {area.onRemove && (
                <button
                  type="button"
                  data-remove="1"
                  aria-label={`Remove ${area.label.toLowerCase()}`}
                  className="cursor-pointer px-0.5"
                  onClick={area.onRemove}
                >
                  ×
                </button>
              )}
            </span>
          </div>
        ))}
        {drawing && <div className="absolute border-2 border-dashed border-ink" style={position(drawing)} />}
      </div>
    </div>
  )
}

function toRect(a: { x: number; y: number }, b: { x: number; y: number }): Rect {
  return { x: Math.min(a.x, b.x), y: Math.min(a.y, b.y), width: Math.abs(a.x - b.x), height: Math.abs(a.y - b.y) }
}

function position(rect: Rect) {
  return { left: `${rect.x * 100}%`, top: `${rect.y * 100}%`, width: `${rect.width * 100}%`, height: `${rect.height * 100}%` }
}
