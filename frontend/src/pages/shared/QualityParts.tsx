import { StatusChip } from '../../components/ui/StatusChip'
import type { Schemas } from '../../lib/api/client'
import { limitsText, locationLabel, qualityStatusName, qualityTone } from '../../lib/quality'

type Qap = Schemas['QapView']
type Measurement = Schemas['CtqResultView']

/** The QAP's hold points with their CTQ parameters (ST-22.1), as staff, the client and the vendor see it. */
export function QapSummary({ qap, showReasons = false }: { qap: Qap; showReasons?: boolean }) {
  return (
    <div className="flex flex-col gap-3">
      {qap.notes && <p className="text-sm">{qap.notes}</p>}
      {qap.holdPoints.map((point) => {
        const ctqs = qap.ctqs.filter((ctq) => ctq.holdPoint === point.kind)
        return (
          <div key={point.kind} className="rounded-lg border border-line p-3">
            <p className="text-sm">
              <span className="font-semibold">{point.label} hold point</span> · {locationLabel(point.location, point.tpiaName)}
            </p>
            <p className="mt-1 text-sm text-muted">{point.criteria}</p>
            {showReasons && point.locationReason && <p className="mt-1 text-xs text-muted">Why at the production site: {point.locationReason}</p>}
            <div className="table-wrap mt-2">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">CTQ parameter</th>
                    <th scope="col">Specification</th>
                    <th scope="col">Limits</th>
                    <th scope="col">Method</th>
                  </tr>
                </thead>
                <tbody>
                  {ctqs.map((ctq) => (
                    <tr key={ctq.id}>
                      <td className="font-semibold">{ctq.name}</td>
                      <td>{ctq.specification ?? '—'}</td>
                      <td className="whitespace-nowrap">{limitsText(ctq.lowerLimit, ctq.upperLimit, ctq.unit)}</td>
                      <td>{ctq.method ?? '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )
      })}
    </div>
  )
}

/** Results per CTQ parameter of an inspection (ST-22.4). */
export function MeasurementTable({ rows }: { rows: Measurement[] }) {
  if (rows.length === 0) return null
  return (
    <div className="table-wrap">
      <table className="data-table">
        <thead>
          <tr>
            <th scope="col">CTQ parameter</th>
            <th scope="col">Limits</th>
            <th scope="col">Measured</th>
            <th scope="col">Result</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.position}>
              <td>
                <span className="font-semibold">{row.name}</span>
                {row.note && <span className="block text-xs text-muted">{row.note}</span>}
              </td>
              <td className="whitespace-nowrap">{limitsText(row.lowerLimit, row.upperLimit, row.unit)}</td>
              <td className="whitespace-nowrap">{row.measuredValue != null ? `${row.measuredValue}${row.unit ? ` ${row.unit}` : ''}` : '—'}</td>
              <td>
                <StatusChip label={row.conforming ? 'Conforms' : 'Does not conform'} tone={row.conforming ? 'success' : 'danger'} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function QualityChip({ status }: { status: string }) {
  return <StatusChip label={qualityStatusName(status)} tone={qualityTone(status)} />
}
