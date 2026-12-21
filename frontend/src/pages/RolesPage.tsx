import { useQuery } from '@tanstack/react-query'
import { FormError } from '../components/ui/Field'
import { StatusChip } from '../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../lib/api/client'

const audienceLabel = { FACTORY_HUB: 'factoryHub staff', CUSTOMER: 'Customer', VENDOR: 'Vendor', EXTERNAL: 'Partner' } as const

/** Read-only view of the static role catalogue (GET /api/v1/roles). */
export function RolesPage() {
  const roles = useQuery({
    queryKey: ['roles'],
    queryFn: async () => unwrap(await api.GET('/api/v1/roles')),
  })

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Roles</h1>
        <p className="page-sub">Defined in configuration (roles.yml) and changed only through a release.</p>
      </div>
      {roles.isPending && <p className="text-sm text-muted">Loading roles…</p>}
      {roles.isError && <FormError message={errorMessage(roles.error)} />}
      {roles.data && (
        <div className="table-wrap">
          <table className="data-table min-w-[640px]">
            <thead>
              <tr>
                <th scope="col">Role</th>
                <th scope="col">Code</th>
                <th scope="col">For</th>
                <th scope="col">
                  <span className="sr-only">Notes</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {roles.data.map((role) => (
                <tr key={role.code}>
                  <td className="font-semibold">{role.name}</td>
                  <td>
                    <code className="text-xs text-muted">{role.code}</code>
                  </td>
                  <td>{audienceLabel[role.audience]}</td>
                  <td>
                    <div className="flex justify-end gap-1">
                      {role.proposed && <StatusChip label="Proposed" tone="warning" />}
                      {role.grantable && <StatusChip label="You can assign" tone="info" />}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
