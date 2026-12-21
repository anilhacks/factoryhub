import lockupUrl from '../../assets/brand/logo-lockup.png'
import markUrl from '../../assets/brand/logo-mark.png'

// factoryHub logo (images/2d125b37-8b09-4fed-a9e4-bb96693ae95d.webp), cut into cream artwork on a
// transparent background: the gear-and-FH mark alone, and the mark with the wordmark below it.

/**
 * The gear-and-FH mark. On teal backgrounds it sits directly on the page; elsewhere set
 * {@code tile} to place it on a teal rounded square.
 */
export function LogoMark({ size = 40, tile = false }: { size?: number; tile?: boolean }) {
  if (!tile) {
    return <img src={markUrl} alt="" width={size} height={Math.round(size * 0.76)} className="flex-none" />
  }
  return (
    <div
      className="flex flex-none items-center justify-center rounded-[22%] bg-ink"
      style={{ width: size, height: size }}
      aria-hidden="true"
    >
      <img src={markUrl} alt="" width={Math.round(size * 0.78)} />
    </div>
  )
}

/** Mark above the "factoryHub" wordmark, for teal backgrounds. */
export function LogoLockup({ width = 200 }: { width?: number }) {
  return <img src={lockupUrl} alt="factoryHub" width={width} height={Math.round(width * 0.75)} />
}

export function Wordmark({ className = '' }: { className?: string }) {
  return <span className={`font-display font-bold ${className}`}>factoryHub</span>
}
