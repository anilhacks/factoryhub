import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useFieldArray, useForm } from 'react-hook-form'
import { z } from 'zod'
import { mobileSchema } from '../../auth/validation'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { Field, FormError, IdField, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { claimStatus, formatSize, vendorStatusTone } from '../../lib/statuses'
import { parseMachineRows } from '../../lib/machines'
import { MissingList } from '../shared/MissingList'

type Application = Schemas['ApplicationView']

const optional = (schema: z.ZodString) => z.union([z.literal(''), schema])
const profileSchema = z.object({
  legalName: z.string().trim().max(200),
  pan: optional(z.string().trim().toUpperCase().regex(/^[A-Z]{5}[0-9]{4}[A-Z]$/, 'A PAN looks like ABCDE1234F')),
  udyamNumber: optional(
    z.string().trim().toUpperCase().regex(/^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$/, 'Looks like UDYAM-MH-26-0012345'),
  ),
  factoryAddress: z.string().trim().max(500),
  factoryCity: z.string().trim().max(100),
  factoryState: z.string().trim().max(100),
  factoryPincode: optional(z.string().trim().regex(/^[1-9][0-9]{5}$/, 'Six-digit PIN code')),
  bankAccountName: z.string().trim().max(200),
  bankAccountNumber: optional(z.string().trim().regex(/^[0-9 ]{6,20}$/, 'Digits only')),
  bankIfsc: optional(z.string().trim().toUpperCase().regex(/^[A-Z]{4}0[A-Z0-9]{6}$/, 'An IFSC looks like SBIN0001234')),
  bankName: z.string().trim().max(120),
})
type ProfileValues = z.infer<typeof profileSchema>

const machineSchema = z.object({
  machineType: z.string().trim().min(2, 'Enter the machine type'),
  make: z.string().trim().min(1, 'Enter the make'),
  model: z.string().trim().max(100),
  quantity: z.coerce.number<number>().int().min(1, 'At least 1').max(999),
  bedSize: z.string().trim().max(100),
  precision: z.string().trim().max(100),
})
type MachineValues = z.infer<typeof machineSchema>

const MACHINE_TYPES = ['CNC lathe', 'VMC', 'HMC', 'Turning centre', 'Milling', 'Grinding', 'EDM', 'Laser cutting',
  'Plasma cutting', 'Press brake', 'Welding', 'Boring', 'Gear hobbing']

/** The full vendor application (ST-09.6, ST-09.2) and its submission with a completeness check (ST-09.3). */
export function ApplicationPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const application = useQuery({
    queryKey: ['my-application'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/me/application')),
  })
  const update = (data: Application) => queryClient.setQueryData(['my-application'], data)
  const submit = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/me/application/submit')),
    onSuccess: (data) => {
      update(data)
      setNotice(
        data.status === 'DOCUMENTS_INCOMPLETE'
          ? 'Your application is incomplete. See what is still needed below; we have also emailed you the list.'
          : 'Submitted. factoryHub Vendor Management will review your application.',
      )
    },
  })

  if (application.isPending) return <p className="text-sm text-muted">Loading your application…</p>
  if (application.isError) return <FormError message={errorMessage(application.error)} />
  const data = application.data

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">Vendor application</h1>
          <p className="page-sub">
            {data.companyName} · GSTIN {data.gstin}. Tell us about your factory, machines and bank account.
          </p>
        </div>
        <StatusChip label={data.statusName} tone={vendorStatusTone(data.status)} />
      </div>

      {data.returnReason && data.editable && (
        <div className="card border-[#F1DFA6] bg-[#FFF4D6]/50">
          <h2 className="section-title text-[#7A5600]">factoryHub asked for changes</h2>
          <p className="mt-2 whitespace-pre-line text-sm text-body">{data.returnReason}</p>
        </div>
      )}
      {data.rejectionReason && (
        <div className="card border-[#F3C9C9]">
          <h2 className="section-title text-[#8E1F1F]">Application not taken forward</h2>
          <p className="mt-2 text-sm text-body">{data.rejectionReason}</p>
        </div>
      )}
      {!data.editable && data.status === 'APPLIED' && data.submittedAt && (
        <Notice message="Your application is with factoryHub for desk screening. You will hear from us by email." />
      )}
      <Notice message={notice} />

      <ProfileForm key={`${data.status}-${data.submittedAt ?? ''}`} data={data} onSaved={update} />
      <Contacts data={data} onSaved={update} />
      <Machines data={data} onSaved={update} />

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Documents</h2>
          <p className="mt-1 text-xs text-muted">PDF, JPG or PNG, up to 20 MB each.</p>
        </div>
        <table className="data-table min-w-[640px]">
          <thead>
            <tr>
              <th scope="col">Document</th>
              <th scope="col">File</th>
              <th scope="col">
                <span className="sr-only">Upload</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.documents.map((item) => (
              <tr key={item.code}>
                <td>
                  <div className="font-semibold">
                    {item.name}
                    {!item.mandatory && <span className="ml-1 text-xs font-normal text-muted">(optional)</span>}
                  </div>
                  {item.description && <div className="text-xs text-muted">{item.description}</div>}
                </td>
                <td className="max-w-[260px]">
                  {item.document ? (
                    <>
                      <FileLink fileId={item.document.fileId} fileName={item.document.fileName} />
                      <div className="text-xs text-muted">{formatSize(item.document.sizeBytes)}</div>
                    </>
                  ) : (
                    <StatusChip label={item.mandatory ? 'Missing' : 'Not uploaded'} tone={item.mandatory ? 'warning' : 'neutral'} />
                  )}
                </td>
                <td className="text-right">
                  {item.canUpload && (
                    <FileUpload
                      purpose="VENDOR_DOCUMENT"
                      label={item.document ? 'Replace' : 'Upload'}
                      onUploaded={async (file) =>
                        update(
                          unwrap(
                            await api.PUT('/api/v1/vendors/me/application/documents/{code}', {
                              params: { path: { code: item.code } },
                              body: { fileId: file.id },
                            }),
                          ),
                        )
                      }
                    />
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {data.editable && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Submit application</h2>
          <MissingList items={data.missing} />
          <FormError message={submit.error ? errorMessage(submit.error) : null} />
          <Button className="self-start" disabled={submit.isPending} onClick={() => submit.mutate()}>
            Submit application
          </Button>
        </div>
      )}
    </section>
  )
}

function ProfileForm({ data, onSaved }: { data: Application; onSaved: (data: Application) => void }) {
  const [saved, setSaved] = useState(false)
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isDirty },
  } = useForm<ProfileValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: {
      legalName: data.legalName ?? '',
      pan: data.pan ?? '',
      udyamNumber: data.udyamNumber ?? '',
      factoryAddress: data.factoryAddress ?? '',
      factoryCity: data.factoryCity ?? '',
      factoryState: data.factoryState ?? '',
      factoryPincode: data.factoryPincode ?? '',
      bankAccountName: data.bankAccountName ?? '',
      bankAccountNumber: data.bankAccountNumber ?? '',
      bankIfsc: data.bankIfsc ?? '',
      bankName: data.bankName ?? '',
    },
  })
  const save = useMutation({
    mutationFn: async (values: ProfileValues) => unwrap(await api.PUT('/api/v1/vendors/me/application', { body: values })),
    onSuccess: (result, values) => {
      onSaved(result)
      reset(values)
      setSaved(true)
    },
  })
  const readOnly = !data.editable
  return (
    <form
      className="card flex flex-col gap-5"
      onSubmit={handleSubmit((values) => {
        setSaved(false)
        save.mutate(values)
      })}
      noValidate
    >
      <fieldset disabled={readOnly} className="grid gap-4 md:grid-cols-3">
        <legend className="section-title mb-3">Company</legend>
        <IdField label="Vendor ID" value={data.vendorNumber} pending="Given when factoryHub activates your company" />
        <Field label="Legal company name" error={errors.legalName?.message} {...register('legalName')} />
        <Field label="PAN" maxLength={10} className="uppercase" error={errors.pan?.message} {...register('pan')} />
        <Field label="Udyam (MSME) number, if any" className="uppercase" error={errors.udyamNumber?.message} {...register('udyamNumber')} />
      </fieldset>
      <fieldset disabled={readOnly} className="grid gap-4 md:grid-cols-[2fr_1fr_1fr_120px]">
        <legend className="section-title mb-3">Factory address</legend>
        <Field label="Address" error={errors.factoryAddress?.message} {...register('factoryAddress')} />
        <Field label="City" error={errors.factoryCity?.message} {...register('factoryCity')} />
        <Field label="State" error={errors.factoryState?.message} {...register('factoryState')} />
        <Field label="PIN code" inputMode="numeric" maxLength={6} error={errors.factoryPincode?.message} {...register('factoryPincode')} />
      </fieldset>
      <fieldset disabled={readOnly} className="grid gap-4 md:grid-cols-2">
        <legend className="section-title mb-3">Bank account (for your payments)</legend>
        <Field label="Account name" error={errors.bankAccountName?.message} {...register('bankAccountName')} />
        <Field label="Account number" inputMode="numeric" error={errors.bankAccountNumber?.message} {...register('bankAccountNumber')} />
        <Field label="IFSC" maxLength={11} className="uppercase" error={errors.bankIfsc?.message} {...register('bankIfsc')} />
        <Field label="Bank name" error={errors.bankName?.message} {...register('bankName')} />
      </fieldset>
      {!readOnly && (
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" variant="dark" disabled={save.isPending}>
            Save details
          </Button>
          {saved && !isDirty && <span className="text-sm text-[#22602D]">Saved</span>}
          <FormError message={save.error ? errorMessage(save.error) : null} />
        </div>
      )}
    </form>
  )
}

const contactsSchema = z.object({
  contacts: z.array(
    z.object({
      name: z.string().trim().min(2, 'Enter the name'),
      designation: z.string().trim().max(120),
      email: z.string().trim().email('Enter an email address'),
      mobile: mobileSchema,
    }),
  ),
})
type ContactsValues = z.infer<typeof contactsSchema>

function Contacts({ data, onSaved }: { data: Application; onSaved: (data: Application) => void }) {
  const primary = data.contacts.find((contact) => contact.primary)
  const further = data.contacts.filter((contact) => !contact.primary)
  const {
    register,
    control,
    handleSubmit,
    reset,
    formState: { errors, isDirty },
  } = useForm<ContactsValues>({
    resolver: zodResolver(contactsSchema),
    defaultValues: {
      contacts: further.map((contact) => ({
        name: contact.name,
        designation: contact.designation ?? '',
        email: contact.email,
        mobile: contact.mobile.replace(/^\+91/, ''),
      })),
    },
  })
  const rows = useFieldArray({ control, name: 'contacts' })
  const save = useMutation({
    mutationFn: async (values: ContactsValues) =>
      unwrap(await api.PUT('/api/v1/vendors/me/application/contacts', { body: values })),
    onSuccess: (result, values) => {
      onSaved(result)
      reset(values)
    },
  })
  const readOnly = !data.editable
  return (
    <form className="card flex flex-col gap-3" onSubmit={handleSubmit((values) => save.mutate(values))} noValidate>
      <h2 className="section-title">Contacts</h2>
      {primary && (
        <p className="text-sm text-body">
          Primary contact: <strong>{primary.name}</strong> · {primary.email} · {primary.mobile}
        </p>
      )}
      <fieldset disabled={readOnly} className="flex flex-col gap-3">
        {rows.fields.map((field, index) => (
          <div key={field.id} className="grid gap-3 rounded-lg border border-line p-3 md:grid-cols-[1fr_1fr_1fr_1fr_auto]">
            <Field label="Name" error={errors.contacts?.[index]?.name?.message} {...register(`contacts.${index}.name`)} />
            <Field label="Role" placeholder="For example Quality head" {...register(`contacts.${index}.designation`)} />
            <Field label="Email" type="email" error={errors.contacts?.[index]?.email?.message} {...register(`contacts.${index}.email`)} />
            <Field label="Mobile" type="tel" error={errors.contacts?.[index]?.mobile?.message} {...register(`contacts.${index}.mobile`)} />
            {!readOnly && (
              <button type="button" className="link-button self-end pb-3" onClick={() => rows.remove(index)}>
                Remove
              </button>
            )}
          </div>
        ))}
      </fieldset>
      {!readOnly && (
        <div className="flex flex-wrap items-center gap-3">
          <button type="button" className="link-button" onClick={() => rows.append({ name: '', designation: '', email: '', mobile: '' })}>
            + Add a contact
          </button>
          {isDirty && (
            <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={save.isPending}>
              Save contacts
            </Button>
          )}
          <FormError message={save.error ? errorMessage(save.error) : null} />
        </div>
      )}
    </form>
  )
}

function Machines({ data, onSaved }: { data: Application; onSaved: (data: Application) => void }) {
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [bulk, setBulk] = useState(false)
  const remove = useMutation({
    mutationFn: async (machineId: string) =>
      unwrap(await api.DELETE('/api/v1/vendors/me/application/machines/{machineId}', { params: { path: { machineId } } })),
    onSuccess: onSaved,
  })
  const readOnly = !data.editable
  const current = data.machines.find((machine) => machine.id === editing)

  return (
    <div className="table-wrap">
      <div className="flex flex-wrap items-center justify-between gap-2 px-5 py-4">
        <div>
          <h2 className="section-title">Machines</h2>
          <p className="mt-1 text-xs text-muted">Every machine you would use for factoryHub work. Our team checks these claims.</p>
        </div>
        {!readOnly && (
          <div className="flex gap-2">
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => { setBulk(true); setEditing(null) }}>
              Paste a list
            </Button>
            <Button variant="dark" className="h-9 min-h-9" onClick={() => { setEditing('new'); setBulk(false) }}>
              + Add machine
            </Button>
          </div>
        )}
      </div>
      {editing && (
        <div className="px-5 pb-4">
          <MachineForm
            key={editing}
            initial={current}
            machineId={current?.id}
            onDone={(result) => {
              if (result) onSaved(result)
              setEditing(null)
            }}
          />
        </div>
      )}
      {bulk && (
        <div className="px-5 pb-4">
          <BulkMachines
            onDone={(result) => {
              if (result) onSaved(result)
              setBulk(false)
            }}
          />
        </div>
      )}
      {data.machines.length === 0 ? (
        <p className="px-5 pb-5 text-sm text-muted">No machines added yet.</p>
      ) : (
        <table className="data-table min-w-[860px]">
          <thead>
            <tr>
              <th scope="col">Type</th>
              <th scope="col">Make and model</th>
              <th scope="col">Qty</th>
              <th scope="col">Bed size</th>
              <th scope="col">Precision</th>
              <th scope="col">Check</th>
              <th scope="col">
                <span className="sr-only">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.machines.map((machine) => {
              const status = claimStatus(machine.claimStatus)
              return (
                <tr key={machine.id}>
                  <td className="font-semibold">{machine.machineType}</td>
                  <td>
                    {machine.make} {machine.model}
                  </td>
                  <td>{machine.quantity}</td>
                  <td>{machine.bedSize ?? '—'}</td>
                  <td>{machine.precision ?? '—'}</td>
                  <td>
                    <StatusChip label={status.label} tone={status.tone} />
                    {machine.claimStatus === 'QUERIED' && machine.claimNote && (
                      <div className="mt-1 max-w-[220px] text-xs text-[#7A5600]">{machine.claimNote}</div>
                    )}
                  </td>
                  <td>
                    {!readOnly && (
                      <div className="flex justify-end gap-3">
                        <button type="button" className="link-button" onClick={() => { setEditing(machine.id); setBulk(false) }}>
                          Edit
                        </button>
                        <button type="button" className="link-button" disabled={remove.isPending} onClick={() => remove.mutate(machine.id)}>
                          Remove
                        </button>
                      </div>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
      {remove.error && (
        <div className="px-5 pb-4">
          <FormError message={errorMessage(remove.error)} />
        </div>
      )}
    </div>
  )
}

function MachineForm({
  initial,
  machineId,
  onDone,
}: {
  initial?: Schemas['MachineView']
  machineId?: string
  onDone: (result?: Application) => void
}) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<MachineValues>({
    resolver: zodResolver(machineSchema),
    defaultValues: {
      machineType: initial?.machineType ?? '',
      make: initial?.make ?? '',
      model: initial?.model ?? '',
      quantity: initial?.quantity ?? 1,
      bedSize: initial?.bedSize ?? '',
      precision: initial?.precision ?? '',
    },
  })
  const save = useMutation({
    mutationFn: async (values: MachineValues) =>
      machineId
        ? unwrap(
            await api.PUT('/api/v1/vendors/me/application/machines/{machineId}', {
              params: { path: { machineId } },
              body: values,
            }),
          )
        : unwrap(await api.POST('/api/v1/vendors/me/application/machines', { body: { machines: [values] } })),
    onSuccess: (result) => onDone(result),
  })
  return (
    <form className="rounded-lg border border-line bg-page p-4" onSubmit={handleSubmit((values) => save.mutate(values))} noValidate>
      <datalist id="machine-types">
        {MACHINE_TYPES.map((type) => (
          <option key={type} value={type} />
        ))}
      </datalist>
      <div className="grid gap-3 md:grid-cols-3">
        <Field label="Machine type" list="machine-types" error={errors.machineType?.message} {...register('machineType')} />
        <Field label="Make" error={errors.make?.message} {...register('make')} />
        <Field label="Model" {...register('model')} />
        <Field label="Quantity" type="number" min={1} error={errors.quantity?.message} {...register('quantity')} />
        <Field label="Bed size" placeholder="For example 800 x 450 mm" {...register('bedSize')} />
        <Field label="Precision" placeholder="For example ±0.01 mm" {...register('precision')} />
      </div>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={save.isPending}>
          {machineId ? 'Save machine' : 'Add machine'}
        </Button>
        <Button type="button" variant="secondary" className="h-9 min-h-9" onClick={() => onDone()}>
          Cancel
        </Button>
        <FormError message={save.error ? errorMessage(save.error) : null} />
      </div>
    </form>
  )
}

function BulkMachines({ onDone }: { onDone: (result?: Application) => void }) {
  const [text, setText] = useState('')
  const parsed = parseMachineRows(text)
  const save = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/me/application/machines', { body: { machines: parsed.machines } })),
    onSuccess: (result) => onDone(result),
  })
  return (
    <div className="rounded-lg border border-line bg-page p-4">
      <label className="block text-[13px] font-semibold text-label">
        One machine per line: type, make, model, quantity, bed size, precision
        <textarea
          className={`${inputClass} h-32 py-2 font-mono text-xs`}
          placeholder={'VMC, BFW, BMV 45, 2, 800 x 450 mm, ±0.01 mm\nCNC lathe, Ace Micromatic, LT-20, 3, Ø400 x 600 mm, ±0.02 mm'}
          value={text}
          onChange={(event) => setText(event.target.value)}
        />
      </label>
      <p className="mt-2 text-xs text-muted">
        You can paste straight from a spreadsheet. {parsed.machines.length} machine{parsed.machines.length === 1 ? '' : 's'} ready.
      </p>
      {parsed.problems.length > 0 && (
        <ul className="mt-1 list-disc pl-5 text-xs text-[#8E1F1F]">
          {parsed.problems.map((problem) => (
            <li key={problem}>{problem}</li>
          ))}
        </ul>
      )}
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <Button
          variant="dark"
          className="h-9 min-h-9"
          disabled={parsed.machines.length === 0 || parsed.problems.length > 0 || save.isPending}
          onClick={() => save.mutate()}
        >
          Add {parsed.machines.length || ''} machines
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={() => onDone()}>
          Cancel
        </Button>
        <FormError message={save.error ? errorMessage(save.error) : null} />
      </div>
    </div>
  )
}
