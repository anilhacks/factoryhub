import { useEffect, useRef, useState } from 'react'
import { DxfViewer } from 'dxf-viewer'
import { Color } from 'three'

/** A DXF drawing in the browser with dxf-viewer (D-40): pan and zoom with mouse or touch. */
export default function DxfView({ url }: { url: string }) {
  const container = useRef<HTMLDivElement>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading')

  useEffect(() => {
    if (!container.current) return
    // dxf-viewer bundles its own three.js; its Color reads r, g and b only.
    const viewer = new DxfViewer(container.current, { clearColor: new Color('#ffffff') as never, autoResize: true })
    let live = true
    viewer
      .Load({ url, fonts: null, progressCbk: null, workerFactory: null })
      .then(() => live && setState('ready'))
      .catch(() => live && setState('failed'))
    return () => {
      live = false
      viewer.Destroy()
    }
  }, [url])

  return (
    <div className="relative h-full w-full">
      <div ref={container} className="h-full w-full" />
      {state !== 'ready' && (
        <p className="absolute inset-0 flex items-center justify-center text-sm text-muted">
          {state === 'loading' ? 'Loading drawing…' : 'This DXF could not be shown. Download it instead.'}
        </p>
      )}
    </div>
  )
}
