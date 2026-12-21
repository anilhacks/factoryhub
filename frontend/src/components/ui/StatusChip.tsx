/** Status chip colours from the UI mock: blue in progress, amber needs action, green done, and so on. */
type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger' | 'teal' | 'orange'

const tones: Record<Tone, string> = {
  neutral: 'bg-[#EEF1F3] text-[#3C4B57]',
  info: 'bg-[#E6F0FA] text-[#1D4F80]',
  success: 'bg-[#E5F3E7] text-[#22602D]',
  warning: 'bg-[#FFF4D6] text-[#7A5600]',
  danger: 'bg-[#FBE4E4] text-[#8E1F1F]',
  teal: 'bg-[#E2F4F1] text-[#155E52]',
  orange: 'bg-[#FDEBDD] text-[#8A3A0A]',
}

export function StatusChip({ label, tone = 'neutral' }: { label: string; tone?: Tone }) {
  return (
    <span className={`inline-flex whitespace-nowrap rounded-full px-2.5 py-1 text-xs font-semibold ${tones[tone]}`}>
      {label}
    </span>
  )
}
