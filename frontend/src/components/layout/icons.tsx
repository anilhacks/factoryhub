// Nav icon paths (24x24, stroked) from the UI mock.
const icons = {
  grid: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  list: 'M4 4h16v16H4zM8 9h8M8 13h8M8 17h5',
  user: 'M5 20c0-4 3-6 7-6s7 2 7 6M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8',
  users: 'M3 20c0-3.5 2.5-5.5 6-5.5s6 2 6 5.5M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7M16 4.5a3.5 3.5 0 0 1 0 7M18 14.5c2 .6 3 2.4 3 5.5',
  plant: 'M3 21V10l6 4V10l6 4V4h6v17z',
  doc: 'M6 2h9l5 5v15H6zM14 2v6h6',
  bag: 'M3 7h18l-2 13H5zM8 7V4h8v3',
  search: 'M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14M21 21l-5-5',
  truck: 'M1 6h13v10H1zM14 10h5l3 3v3h-8z',
  card: 'M2 5h20v14H2zM2 10h20',
  chart: 'M4 20V10M10 20V4M16 20v-7M22 20H2',
  gear: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2',
  mail: 'M3 5h18v14H3zM3 6l9 7 9-7',
  shield: 'M12 2l8 3v6c0 5-3.5 9-8 11-4.5-2-8-6-8-11V5z',
} as const

export type IconName = keyof typeof icons

export function Icon({ name, size = 18 }: { name: IconName; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
      <path d={icons[name]} />
    </svg>
  )
}
