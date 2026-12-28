// Demo data for the later stages (D-75): enquiries from quotation onwards, customer quotations, orders, vendor POs,
// production, QAPs, inspections and NCRs, QC packs, payments, dispatch and delivery, two examples of each status
// where the workflow allows. Runs after tools/seed-test-data.mjs, which makes the customers, vendors, staff and the
// early enquiry statuses. Everything goes through the real API, as the users would.
//
// Developer machines only: needs the local profile (developer tokens) and the local Docker containers.
//
//   node tools/seed-demo-flow.mjs
//
// Not idempotent: each run adds another set. Check first with --dry-run, which only lists what would be made.
import { execFileSync } from 'node:child_process'
import { createHash, randomUUID } from 'node:crypto'
import { deflateSync } from 'node:zlib'

const API = process.env.FACTORYHUB_API ?? 'http://localhost:8080/api/v1'
const PG = 'alpineslate-postgres-1'
const PASSWORD_FROM = '%@customer.example'
const DRY = process.argv.includes('--dry-run')
// --only <TARGET>: just the first deal with that target, to try one flow.
const ONLY = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : null

// Staff the later stages need, besides those tools/seed-test-data.mjs makes.
const STAFF = [
  { email: 'operations@staff.example', name: 'Manoj Kulkarni', role: 'FACTORY_HUB_OPERATIONS' },
  { email: 'quality@staff.example', name: 'Anita Pawar', role: 'FACTORY_HUB_QUALITY' },
  { email: 'quality2@staff.example', name: 'Suresh Nair', role: 'FACTORY_HUB_QUALITY' },
  { email: 'finance@staff.example', name: 'Meena Iyer', role: 'FACTORY_HUB_FINANCE' },
  { email: 'logistics@staff.example', name: 'Imran Shaikh', role: 'FACTORY_HUB_LOGISTICS' },
  { email: 'backoffice-admin@staff.example', name: 'Deepa Menon', role: 'FACTORY_HUB_ADMIN' },
]

// One part per deal: material and process are cascading selection codes (rfq-selections.yml).
const PARTS = {
  shaft: { name: 'Drive shaft', material: ['METAL', 'FERROUS', 'ALLOY_STEEL', 'AS_EN24'], process: ['MACHINING', 'MCH_TURNING'], tol: '±0.02 mm', qty: 200, cost: 780 },
  flange: { name: 'Mounting flange', material: ['METAL', 'FERROUS', 'CARBON_STEEL', 'CS_EN8'], process: ['MACHINING', 'MCH_MILLING'], tol: '±0.05 mm', qty: 500, cost: 240 },
  housing: { name: 'Bearing housing', material: ['METAL', 'FERROUS', 'CARBON_STEEL', 'CS_C45'], process: ['MACHINING', 'MCH_HMC'], tol: '±0.03 mm', qty: 120, cost: 1450 },
  bracket: { name: 'Sensor bracket', material: ['METAL', 'NON_FERROUS', 'ALUMINIUM', 'AL_6061T6'], process: ['MACHINING', 'MCH_MILLING'], tol: '±0.1 mm', qty: 800, cost: 165 },
  bush: { name: 'Guide bush', material: ['METAL', 'NON_FERROUS', 'BRASS', 'BR_CW614N'], process: ['MACHINING', 'MCH_TURNING'], tol: '±0.01 mm', qty: 1000, cost: 95 },
  plate: { name: 'Cover plate', material: ['METAL', 'FERROUS', 'STAINLESS_STEEL', 'SS_SS304'], process: ['SHEET_METAL', 'SHM_LASER'], tol: '±0.2 mm', qty: 350, cost: 310 },
  gear: { name: 'Spur gear', material: ['METAL', 'FERROUS', 'ALLOY_STEEL', 'AS_EN19'], process: ['MACHINING', 'MCH_TURNING'], tol: '±0.015 mm', qty: 250, cost: 920 },
  pulley: { name: 'Pulley', material: ['METAL', 'NON_FERROUS', 'ALUMINIUM', 'AL_6082T6'], process: ['MACHINING', 'MCH_TURNING'], tol: '±0.05 mm', qty: 400, cost: 210 },
  frame: { name: 'Welded base frame', material: ['METAL', 'FERROUS', 'CARBON_STEEL', 'CS_EN8'], process: ['FABRICATION', 'FAB_MIG'], tol: '±0.5 mm', qty: 40, cost: 6800 },
  spacer: { name: 'Insulating spacer', material: ['NON_METAL', 'PLASTIC', 'POM', 'POM_POMC'], process: ['MACHINING', 'MCH_TURNING'], tol: '±0.05 mm', qty: 2000, cost: 28 },
}

// What each deal is taken to. The order matters only for the printed list.
const DEALS = [
  // Enquiries and quotations
  ['ARCHIVED', 'Pump base plates (withdrawn)', 'plate'],
  ['ARCHIVED', 'Valve stems, trial lot (withdrawn)', 'shaft'],
  ['QUERIES_OPEN', 'Gear blanks for gearbox', 'gear'],
  ['SENT_TO_VENDORS', 'Conveyor pulleys', 'pulley'],
  ['NOT_QUOTED', 'Ceramic-coated shafts', 'shaft'],
  ['QUOTE_DRAFT', 'Brass guide bushes', 'bush'],
  ['QUOTE_APPROVAL', 'Welded base frames', 'frame'],
  ['QUOTE_APPROVAL', 'Pump mounting flanges', 'flange'],
  ['QUOTED', 'Aluminium sensor brackets', 'bracket'],
  ['QUOTED', 'POM insulating spacers', 'spacer'],
  ['FOLLOW_UP', 'Bearing housings, pilot lot', 'housing'],
  ['FOLLOW_UP', 'Gearbox spur gears', 'gear'],
  ['REVISION_REQUESTED', 'Stainless cover plates', 'plate'],
  ['REVISION_REQUESTED', 'Motor shafts', 'shaft'],
  ['LOST', 'Idler pulleys', 'pulley'],
  ['LOST', 'Flanges for export', 'flange'],
  ['REJECTED', 'Guide bushes, second source', 'bush'],
  ['REJECTED', 'Machine base frames', 'frame'],
  // Orders
  ['PO_RECEIVED', 'Hydraulic drive shafts', 'shaft'],
  ['PO_RECEIVED', 'Sensor brackets, batch 2', 'bracket'],
  ['PO_RETURNED', 'Cover plates, PO mismatch', 'plate'],
  ['PO_RETURNED', 'Spacers, wrong PO value', 'spacer'],
  ['CANCELLED', 'Pulleys, project on hold', 'pulley'],
  ['CANCELLED', 'Bushes, design changed', 'bush'],
  ['CONFIRMED', 'Bearing housings, batch 1', 'housing'],
  ['CONFIRMED', 'Mounting flanges, batch 1', 'flange'],
  ['ACCEPTED', 'Spur gears, batch 1', 'gear'],
  ['ACCEPTED', 'Drive shafts, batch 1', 'shaft'],
  ['VPO_ISSUED', 'Sensor brackets, batch 3', 'bracket'],
  ['VPO_QUERIED', 'Cover plates, batch 1', 'plate'],
  ['QAP_SENT', 'Guide bushes, batch 1', 'bush'],
  ['QAP_RETURNED', 'Pulleys, batch 1', 'pulley'],
  ['PRODUCTION', 'Spacers, batch 1', 'spacer'],
  ['PRODUCTION', 'Base frames, batch 1', 'frame'],
  ['INSPECTION_OPEN', 'Bearing housings, batch 2', 'housing'],
  ['INSPECTION_SCHEDULED', 'Mounting flanges, batch 2', 'flange'],
  ['INSPECTION_SCHEDULED', 'Spur gears, batch 2', 'gear'],
  ['NCR_OPEN', 'Drive shafts, batch 2', 'shaft'],
  ['CONCESSION', 'Guide bushes, batch 2', 'bush'],
  ['QC_SENT', 'Sensor brackets, batch 4', 'bracket'],
  ['QC_SENT', 'Pulleys, batch 2', 'pulley'],
  ['READY', 'Cover plates, batch 2', 'plate'],
  ['PAID', 'Spacers, batch 2', 'spacer'],
  ['DISPATCHED', 'Bearing housings, batch 3', 'housing'],
  ['DISPATCHED', 'Spur gears, batch 3', 'gear'],
  ['DELIVERED', 'Drive shafts, batch 3', 'shaft'],
  ['DELIVERED', 'Mounting flanges, batch 3', 'flange'],
]
const STEPS = ['ARCHIVED', 'QUERIES_OPEN', 'SENT_TO_VENDORS', 'NOT_QUOTED', 'QUOTE_DRAFT', 'QUOTE_APPROVAL', 'QUOTED',
  'FOLLOW_UP', 'REVISION_REQUESTED', 'LOST', 'REJECTED', 'PO_RECEIVED', 'PO_RETURNED', 'CANCELLED', 'CONFIRMED',
  'ACCEPTED', 'VPO_ISSUED', 'VPO_QUERIED', 'QAP_SENT', 'QAP_RETURNED', 'PRODUCTION', 'INSPECTION_OPEN',
  'INSPECTION_SCHEDULED', 'NCR_OPEN', 'CONCESSION', 'QC_SENT', 'READY', 'PAID', 'DISPATCHED', 'DELIVERED']
const past = (target, step) => STEPS.indexOf(target) > STEPS.indexOf(step)

if (DRY) {
  for (const [target, title] of DEALS) console.log(`${target.padEnd(22)} ${title}`)
  process.exit(0)
}

seedStaff()
setStaffPasswords()
const customers = idsWithStatus('customer.customer', ['ACTIVE_VERIFIED_PARTNER', 'FIRST_ORDER_IN_PROGRESS'])
const vendors = idsWithStatus('vendor.vendor', ['APPROVED_ACTIVE_VENDOR', 'ACTIVE'])
if (customers.length < 2 || vendors.length < 2) fail('Run tools/seed-test-data.mjs first: needs active customers and vendors')
const inspectors = userIds('FACTORY_HUB_QUALITY')

const t = {
  sales: await devToken('FACTORY_HUB_SALES'),
  engineer: await devToken('FACTORY_HUB_ENGINEER'),
  checker: await devToken('FACTORY_HUB_ENGINEER'),
  management: await devToken('FACTORY_HUB_MANAGEMENT'),
  operations: await devToken('FACTORY_HUB_OPERATIONS'),
  quality: await devToken('FACTORY_HUB_QUALITY'),
  finance: await devToken('FACTORY_HUB_FINANCE'),
  logistics: await devToken('FACTORY_HUB_LOGISTICS'),
}
const lostReason = (await call('GET', '/settings/lost-reasons', t.sales)).find((r) => r.active)?.code

for (const [i, [target, title, partKey]] of DEALS.entries()) {
  if (ONLY && (target !== ONLY || DEALS.findIndex((d) => d[0] === ONLY) !== i)) continue
  const customerId = customers[i % customers.length]
  const pair = [vendors[i % vendors.length], vendors[(i + 1) % vendors.length]]
  try {
    const result = await deal(target, title, PARTS[partKey], customerId, pair, i)
    console.log(`${target.padEnd(22)} ${result}`)
  } catch (error) {
    console.log(`${target.padEnd(22)} FAILED ${title}: ${error.message}`); if (ONLY) console.log(error.stack)
  }
}
console.log('\nDone.')

// ---- One deal, from the customer's RFQ to the target --------------------------------------------------------

async function deal(target, title, part, customerId, [vendorA, vendorB], i) {
  const customer = await devToken('CUSTOMER_SUPER_ADMIN', customerId)
  const company = sql(`select company_name from customer.customer where id = '${customerId}'`)
  const partNumber = `${part.name.split(' ').map((w) => w[0]).join('').toUpperCase()}-${100 + i}`
  let rfq = await call('POST', '/rfqs', customer)
  await call('PUT', `/rfqs/${rfq.id}/details`, customer, { title,
    requirements: 'Machined as per drawing, deburred, rust-preventive oil, packed in wooden boxes. Delivery to our plant.' })
  const fileId = await uploadBytes(customer, 'RFQ_FILE', `${partNumber}-rev-A.pdf`, 'application/pdf', drawingPdf(company, part, partNumber))
  await call('POST', `/rfqs/${rfq.id}/parts`, customer, {
    name: part.name, customerPartNumber: partNumber, quantity: part.qty, tolerance: part.tol,
    files: [{ kind: 'DRAWING_2D', fileId }],
    selections: [{ key: 'MATERIAL', codes: part.material }, { key: 'PROCESS', codes: part.process }],
  })
  await call('POST', `/rfqs/${rfq.id}/actions`, customer, { action: 'submit' })
  rfq = await call('GET', `/rfqs/${rfq.id}`, t.engineer)
  const label = `${rfq.leadNumber} ${company}: ${title}`

  if (target === 'ARCHIVED') {
    await call('POST', `/rfqs/${rfq.id}/actions`, t.sales, { action: 'archive', reason: 'Client postponed the project to next year.' })
    return label
  }
  await review(rfq)
  if (target === 'QUERIES_OPEN') {
    const drawing = rfq.parts[0].current.files.find((f) => f.kind === 'DRAWING_2D').file.id
    await call('POST', `/rfqs/${rfq.id}/queries`, t.engineer, { partId: rfq.parts[0].id, subject: 'Surface finish',
      message: { body: 'The drawing gives no surface finish for the bores. Is Ra 1.6 acceptable?',
        markup: { fileId: drawing, page: 1, areas: [{ x: 0.2, y: 0.35, width: 0.3, height: 0.25 }] } } })
    return label
  }
  await release(rfq)
  await call('POST', `/rfqs/${rfq.id}/vendor-invites`, t.engineer, { vendorIds: [vendorA, vendorB], dueDate: isoDate(7),
    instructions: 'Quote ex-works per unit, including deburring and packing.' })
  if (target === 'NOT_QUOTED') {
    await call('POST', `/rfqs/${rfq.id}/no-quote`, t.engineer, { reason: 'Neither vendor can hold the tolerance at this quantity.' })
    return label
  }
  const panel0 = await call('GET', `/rfqs/${rfq.id}/vendors`, t.engineer)
  const quotes = [[vendorA, 1.0, 21], [vendorB, 1.06, 28]]
  for (const [index, [vendorId, factor, days]] of quotes.entries()) {
    if (target === 'SENT_TO_VENDORS' && index === 1) break // one vendor still to quote
    const token = await devToken('VENDOR_SUPER_ADMIN', vendorId)
    const detail = await call('GET', `/vendor-rfqs/${panel0.refNo}`, token)
    await call('PUT', `/vendor-rfqs/${panel0.refNo}/quote`, token, {
      remarks: index === 0 ? 'Ex-works, packing included.' : 'Includes stress relieving.',
      lines: detail.parts.map((p) => ({ partId: p.partId, feasibility: 'CAN_MAKE', unitPrice: Math.round(part.cost * factor),
        leadTimeDays: days })),
    })
  }
  if (target === 'SENT_TO_VENDORS') return `${label} (1 of 2 vendors quoted)`

  const panel = await call('GET', `/rfqs/${rfq.id}/vendors`, t.engineer)
  const cheapest = panel.invites.find((invite) => invite.vendorId === vendorA)
  await call('PUT', `/rfqs/${rfq.id}/vendor-selections`, t.engineer,
    { parts: panel.parts.map((p) => ({ partId: p.partId, inviteId: cheapest.id, note: 'Lowest price, lead time within need.' })) })

  // Customer quotation: 15 % margin, or 8 % for those that need Management's approval.
  const margin = target === 'QUOTE_APPROVAL' ? 8 : 15
  let quotation = (await call('POST', `/rfqs/${rfq.id}/quotations`, t.sales)).quotations.find((q) => q.editable)
  quotation = (await call('PUT', `/rfqs/${rfq.id}/quotations/${quotation.id}`, t.sales, {
    validUntil: isoDate(30), paymentTerms: '100% before dispatch', deliveryTerms: 'Delivered to your plant, freight included',
    notes: 'Prices per unit, excluding GST.', logisticsCharge: 2500,
    lines: quotation.lines.map((line) => ({ lineId: line.id, description: line.description, materialPerUnit: 0,
      inspectionPerUnit: 5, marginPercent: margin, gstPercent: 18, leadTimeDays: (line.vendorLeadTimeDays ?? 21) + 5 })),
  })).quotations.find((q) => q.id === quotation.id)
  if (target === 'QUOTE_DRAFT') return `${label} (quotation draft)`
  await call('POST', `/rfqs/${rfq.id}/quotations/${quotation.id}/send`, t.sales)
  quotation = (await call('GET', `/rfqs/${rfq.id}/quotations`, t.sales)).quotations.find((q) => q.id === quotation.id)
  if (target === 'QUOTE_APPROVAL') return `${label} (quotation waiting for Management, margin ${margin}%)`
  if (target === 'QUOTED') return `${label} (${quotation.number} sent)`
  if (target === 'FOLLOW_UP') {
    await call('POST', `/rfqs/${rfq.id}/quote-activities`, t.sales,
      { kind: 'CALL', note: 'Spoke to purchase; they are comparing with their current supplier, decision next week.' })
    return `${label} (${quotation.number} followed up)`
  }
  if (target === 'LOST') {
    await call('POST', `/rfqs/${rfq.id}/mark-lost`, t.sales, { reasonCode: lostReason, note: 'Client chose a local supplier on price.' })
    return label
  }
  if (target === 'REVISION_REQUESTED') {
    await call('POST', `/rfqs/${rfq.id}/client-quotations/${quotation.id}/request-revision`, customer,
      { note: 'Please quote for 2 delivery lots and confirm the lead time for the first lot.' })
    return `${label} (${quotation.number} revision asked)`
  }
  if (target === 'REJECTED') {
    await call('POST', `/rfqs/${rfq.id}/client-quotations/${quotation.id}/reject`, customer,
      { note: 'Price is above our budget for this year.' })
    return `${label} (${quotation.number} rejected)`
  }
  await call('POST', `/rfqs/${rfq.id}/client-quotations/${quotation.id}/accept`, customer, { note: 'Accepted. PO follows.' })
  const accepted = (await call('GET', `/rfqs/${rfq.id}/client-quotations`, customer)).quotes.find((q) => q.id === quotation.id)

  // Order: the client's PO against the accepted quotation.
  const poValue = target === 'PO_RETURNED' ? Math.round(accepted.total * 0.9) : accepted.total
  const poFile = await uploadBytes(customer, 'CUSTOMER_PO', `PO-${partNumber}.pdf`, 'application/pdf', simplePdf(`Purchase order ${partNumber}`))
  let order = await call('POST', `/rfqs/${rfq.id}/orders`, customer, { poNumber: `PO/${new Date().getFullYear()}/${4100 + i}`,
    poDate: isoDate(0), poValue, poFileId: poFile, note: 'As per your quotation.' })
  order = await call('GET', `/orders/${order.id}`, t.sales)
  let orderLabel = `${order.poNumber} ${label}`
  if (target === 'PO_RECEIVED') return orderLabel
  if (target === 'PO_RETURNED') {
    await call('POST', `/orders/${order.id}/return`, t.sales, { reason: 'PO value is 10% below the accepted quotation. Please send a corrected PO.' })
    return `${orderLabel} (PO value off by 10%)`
  }
  if (target === 'CANCELLED') {
    await call('POST', `/orders/${order.id}/cancel`, t.sales, { reason: 'Client put the project on hold and withdrew the PO.' })
    return orderLabel
  }
  await call('POST', `/orders/${order.id}/confirm`, t.sales, { note: 'PO matches the quotation.' })
  order = await call('GET', `/orders/${order.id}`, t.sales)
  orderLabel = `${order.orderNumber} ${label}`
  if (target === 'CONFIRMED') return orderLabel
  await call('POST', `/orders/${order.id}/accept`, t.operations, { note: 'Capacity checked with the vendor.' })
  if (target === 'ACCEPTED') return orderLabel
  order = await call('GET', `/orders/${order.id}`, t.operations)
  for (const draft of order.drafts) {
    await call('POST', `/orders/${order.id}/vendor-pos`, t.operations, { vendorId: draft.vendorId,
      dueDate: draft.suggestedDueDate ?? isoDate(30), instructions: 'Report each stage on the portal. Hold at final inspection.' })
  }
  order = await call('GET', `/orders/${order.id}`, t.operations)
  const po = order.vendorPos[0]
  const vendor = await devToken('VENDOR_SUPER_ADMIN', po.vendorId)
  if (target === 'VPO_ISSUED') return `${orderLabel} (${po.poNumber} not yet acknowledged)`
  if (target === 'VPO_QUERIED') {
    await call('POST', `/vendor-pos/${po.poNumber}/query`, vendor, { text: 'Can the due date move by one week? Material arrives late.' })
    return `${orderLabel} (${po.poNumber} queried by the vendor)`
  }
  await call('POST', `/vendor-pos/${po.poNumber}/acknowledge`, vendor)

  // QAP with a final inspection on two critical dimensions.
  await call('PUT', `/orders/${order.id}/quality/qap`, t.quality, {
    notes: 'Final inspection at the factoryHub Hub before dispatch.',
    holdPoints: [{ kind: 'FINAL', criteria: 'All CTQ within limits; visual free of burrs and dents.', location: 'HUB' }],
    ctqs: [
      { holdPoint: 'FINAL', name: 'Outside diameter', specification: 'Ø40 h7', lowerLimit: 39.975, upperLimit: 40.0, unit: 'mm', method: 'Micrometer' },
      { holdPoint: 'FINAL', name: 'Overall length', specification: '120 ±0.1', lowerLimit: 119.9, upperLimit: 120.1, unit: 'mm', method: 'Height gauge' },
    ],
  })
  await call('POST', `/orders/${order.id}/quality/qap/send`, t.quality)
  if (target === 'QAP_SENT') return `${orderLabel} (QAP waiting for the client)`
  if (target === 'QAP_RETURNED') {
    await call('POST', `/my-orders/${order.id}/quality/qap/return`, customer, { comment: 'Please add a hardness check at final inspection.' })
    return `${orderLabel} (QAP returned with comments)`
  }
  await call('POST', `/my-orders/${order.id}/quality/qap/approve`, customer)

  const stages = ['MATERIAL_RECEIVED', 'MACHINING_STARTED', 'HOLD_POINT_REACHED', 'FINISHED', 'READY_FOR_PICKUP']
  const report = (stage, note) => call('POST', `/vendor-pos/${po.poNumber}/production`, vendor, { stage, note })
  await report('MATERIAL_RECEIVED', 'Bar stock received with mill certificates.')
  await report('MACHINING_STARTED', 'First-off approved, batch running.')
  if (target === 'PRODUCTION') {
    if (i % 2) await report('HOLD_POINT_REACHED', 'In-process check done; 60% machined.')
    return `${orderLabel} (${po.poNumber} in production)`
  }
  await report('HOLD_POINT_REACHED', 'In-process check done.')
  await report('FINISHED', 'Batch finished, ready for final inspection.')
  const inspection = () => call('GET', `/orders/${order.id}/quality`, t.quality).then((q) => ({ q, insp: q.inspections.at(-1) }))
  let { q, insp } = await inspection()
  if (target === 'INSPECTION_OPEN') return `${orderLabel} (final inspection to schedule)`
  await call('POST', `/inspections/${insp.id}/schedule`, t.quality, { location: 'HUB', scheduledOn: isoDate(target === 'INSPECTION_SCHEDULED' ? 2 : 0),
    inspectorId: inspectors[i % inspectors.length] })
  if (target === 'INSPECTION_SCHEDULED') return `${orderLabel} (final inspection scheduled)`
  const fail = target === 'NCR_OPEN' || target === 'CONCESSION'
  await call('POST', `/inspections/${insp.id}/results`, t.quality, {
    note: fail ? '3 of 20 samples over length.' : 'All samples within limits.',
    measurements: q.qap.ctqs.map((ctq, k) => ({ ctqParameterId: ctq.id,
      value: fail && k === 1 ? Number(ctq.upperLimit) + 0.05 : (Number(ctq.lowerLimit) + Number(ctq.upperLimit)) / 2,
      conforming: !(fail && k === 1) })),
  })
  if (fail) {
    ({ q } = await inspection())
    const ncr = q.ncrs.at(-1)
    if (target === 'NCR_OPEN') return `${orderLabel} (inspection failed, ${ncr.ncrNumber} to decide)`
    await call('POST', `/ncrs/${ncr.id}/disposition`, t.quality, { disposition: 'USE_AS_IS',
      reason: 'Length 0.05 mm over on 3 parts; no effect on fit. Asking the client to accept as is.' })
    return `${orderLabel} (concession waiting for the client)`
  }

  // QC pack: the vendor's material certificate and factoryHub's inspection report.
  const mtc = await uploadBytes(vendor, 'QC_DOCUMENT', `MTC-${po.poNumber}.pdf`, 'application/pdf', simplePdf(`Material test certificate ${po.refNo}`))
  await call('POST', `/vendor-pos/${po.poNumber}/quality/documents`, vendor, { kind: 'MATERIAL_TEST_CERTIFICATE', title: 'Material test certificate', fileId: mtc })
  const report2 = await uploadBytes(t.quality, 'QC_REPORT', `Final-inspection-${order.orderNumber}.pdf`, 'application/pdf', simplePdf(`Final inspection report ${order.orderNumber}`))
  await call('POST', `/orders/${order.id}/quality/documents`, t.quality, { kind: 'INSPECTION_REPORT', title: 'Final inspection report', fileId: report2 })
  ;({ q } = await inspection())
  for (const doc of q.documents.filter((d) => d.status !== 'VERIFIED')) {
    await call('POST', `/qc-documents/${doc.id}/verify`, t.quality, { noVendorIdentity: true })
  }
  await call('POST', `/orders/${order.id}/quality/pack/send`, t.quality)
  await report('READY_FOR_PICKUP', 'Packed in wooden boxes, ready for pick-up.')
  if (target === 'QC_SENT') return `${orderLabel} (QC documents waiting for the client)`
  await call('POST', `/my-orders/${order.id}/quality/pack/approve`, customer)
  if (target === 'READY') return `${orderLabel} (waiting for payment and clearance)`

  const payments = await call('GET', `/orders/${order.id}/payments`, t.finance)
  await call('POST', `/orders/${order.id}/receipts`, t.finance, { amount: payments.position.outstanding, receivedOn: isoDate(0),
    method: 'BANK_TRANSFER', reference: `UTR${Date.now().toString().slice(-10)}`, note: 'Full payment before dispatch.' })
  const invoiceFile = await uploadBytes(vendor, 'VENDOR_INVOICE', `INV-${po.poNumber}.pdf`, 'application/pdf', simplePdf(`Invoice ${po.poNumber}`))
  const taxable = Number(po.total)
  await call('POST', `/vendor-pos/${po.poNumber}/invoice`, vendor, { invoiceNumber: `INV-${2600 + i}`, invoiceDate: isoDate(0),
    taxableAmount: taxable, gstAmount: Math.round(taxable * 0.18 * 100) / 100, fileId: invoiceFile })
  if (target === 'PAID') return `${orderLabel} (paid; waiting for the client's clearance)`
  await call('POST', `/my-orders/${order.id}/dispatch/clearance`, customer, { note: 'Please deliver to Gate 2, stores.' })
  await call('POST', `/orders/${order.id}/dispatch/shipment`, t.logistics, { scope: 'FACTORY_HUB', partnerName: 'Safexpress',
    docketNumber: `SX${700000 + i}`, ewayBillNumber: `3210${100000 + i}`, deliveryAddress: 'Stores, Gate 2, client plant',
    pickupOn: isoDate(0), transitDays: 3, note: '2 wooden boxes, 180 kg.' })
  await call('POST', `/orders/${order.id}/dispatch/shipment/tracking`, t.logistics, { status: 'PICKED_UP', note: 'Picked up from the Hub.' })
  await call('POST', `/orders/${order.id}/dispatch/shipment/tracking`, t.logistics, { status: 'IN_TRANSIT', note: 'Left Pune hub.' })
  if (target === 'DISPATCHED') return `${orderLabel} (in transit)`
  const pod = await uploadBytes(t.logistics, 'PROOF_OF_DELIVERY', `POD-${order.orderNumber}.png`, 'image/png', png())
  await call('POST', `/orders/${order.id}/dispatch/shipment/delivery`, t.logistics, { recipientName: 'R. Patil (Stores)',
    deliveredAt: new Date().toISOString(), grnNumber: `GRN-${8800 + i}`, note: 'Received in good condition.',
    files: [{ kind: 'SIGNATURE', fileId: pod }] })
  return `${orderLabel} (delivered)`
}

async function review(rfq) {
  for (const part of rfq.parts) {
    const p = part.current
    await call('PUT', `/rfqs/${rfq.id}/parts/${part.id}/review`, t.engineer, {
      feasibility: 'FEASIBLE', dfmNotes: 'Standard process; no changes needed.', requiredSkills: ['CNC', 'VMC'],
      vendorDescription: `${p.name}, ${p.quantity} pcs, tolerance ${p.tolerance ?? 'general'}. As per drawing.`,
    })
  }
}

async function release(rfq) {
  const view = await call('GET', `/rfqs/${rfq.id}/anonymisation`, t.engineer)
  for (const source of view.sources) {
    await call('POST', `/rfqs/${rfq.id}/anonymisation/sources/${source.file.id}/flatten`, t.engineer, {
      titleBlock: { x: 0.66, y: 0.76, width: 0.31, height: 0.2 },
      masks: [{ x: 0.06, y: 0.08, width: 0.7, height: 0.07, page: 1 }],
    })
  }
  const prepared = await call('POST', `/rfqs/${rfq.id}/anonymisation/release`, t.engineer,
    { checklist: ['NAME_LOGO', 'ADDRESS_CONTACT', 'PART_NUMBERS', 'TITLE_BLOCK', 'METADATA'] })
  if (prepared.awaitingCheck) {
    await call('POST', `/rfqs/${rfq.id}/anonymisation/releases/${prepared.awaitingCheck.id}/approve`, t.checker,
      { note: 'Checked: no client name, logo or part numbers left.' })
  }
}

// ---- Staff ---------------------------------------------------------------------------------------------------

function seedStaff() {
  for (const staff of STAFF) {
    if (sql(`select count(*) from iam.user_account where lower(email) = lower('${staff.email}')`) !== '0') continue
    const id = randomUUID()
    sql(`insert into iam.user_account (id, email, display_name, audience, status, password_hash, email_verified_at,
           preferred_otp_channel, created_at, updated_at, version)
         values ('${id}', '${staff.email}', '${staff.name}', 'FACTORY_HUB', 'ACTIVE', null, now(), 'EMAIL', now(), now(), 0);
         insert into iam.user_role (user_id, role_code, granted_at) values ('${id}', '${staff.role}', now());`)
    console.log(`staff    ${staff.role.padEnd(24)} ${staff.email}`)
  }
}

function setStaffPasswords() {
  const hash = sql(`select password_hash from iam.user_account where email like '${PASSWORD_FROM}' and password_hash is not null limit 1`)
  if (!hash) fail('No seeded account to copy the password hash from: run tools/seed-test-data.mjs first')
  const emails = STAFF.map((s) => `'${s.email}'`).join(', ')
  sql(`update iam.user_account set password_hash = '${hash}' where email in (${emails}) and password_hash is null`)
}

// ---- Helpers -------------------------------------------------------------------------------------------------

function idsWithStatus(table, statuses) {
  return sql(`select id from ${table} where status in (${statuses.map((s) => `'${s}'`).join(', ')}) order by created_at`)
    .split('\n').filter(Boolean)
}

function userIds(role) {
  return sql(`select u.id from iam.user_account u join iam.user_role r on r.user_id = u.id
    where r.role_code = '${role}' and u.status = 'ACTIVE' order by u.created_at`).split('\n').filter(Boolean)
}

async function uploadBytes(token, purpose, fileName, contentType, bytes) {
  const session = await call('POST', '/files/uploads', token, { purpose, fileName, contentType, sizeBytes: bytes.length })
  const sha256 = createHash('sha256').update(bytes).digest('base64')
  const target = await call('POST', `/files/uploads/${session.fileId}/parts`, token, { partNumber: 1, sha256 })
  const put = await fetch(target.url, { method: 'PUT', headers: target.headers, body: bytes })
  if (!put.ok) throw new Error(`Storage refused the upload: ${put.status} ${await put.text()}`)
  return (await call('POST', `/files/uploads/${session.fileId}/complete`, token)).id
}

async function devToken(role, tenantId) {
  return (await call('POST', '/auth/dev-token', null, { roles: [role], tenantId })).accessToken
}

async function call(method, path, token, body) {
  const response = await fetch(API + path, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await response.text()
  if (!response.ok) throw new Error(`${method} ${path} → ${response.status} ${text.slice(0, 400)}`)
  return text ? JSON.parse(text) : null
}

function sql(statement) {
  return execFileSync('docker', ['exec', '-i', PG, 'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d factoryhub -Atq'],
    { input: statement, encoding: 'utf8' }).trim()
}

function isoDate(days) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  return date.toISOString().slice(0, 10)
}

function pdf(content, info = '') {
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>', '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>',
    `<< /Length ${content.length} >>\nstream\n${content}\nendstream`, '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    `<< ${info} >>`]
  let out = '%PDF-1.7\n'
  const offsets = []
  objects.forEach((object, i) => { offsets.push(out.length); out += `${i + 1} 0 obj\n${object}\nendobj\n` })
  const xref = out.length
  out += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n` + offsets.map((o) => `${String(o).padStart(10, '0')} 00000 n \n`).join('')
  out += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 6 0 R >>\nstartxref\n${xref}\n%%EOF\n`
  return Buffer.from(out, 'latin1')
}

function text(value) {
  return String(value ?? '').replace(/[()\\]/g, '').replace(/[^\x20-\x7E]/g, '+-')
}

function simplePdf(title) {
  return pdf([`BT /F1 22 Tf 60 520 Td (${text(title)}) Tj ET`, 'BT /F1 12 Tf 60 490 Td (Demo document generated for factoryHub test data.) Tj ET',
    '0.5 w 60 120 720 340 re S'].join('\n'))
}

/** A one-page drawing with the client's name in the header and title block, as a real one would have. */
function drawingPdf(company, part, partNumber) {
  return pdf([
    '0.2 w 30 30 782 535 re S 560 30 252 110 re S',
    `BT /F1 20 Tf 60 520 Td (${text(company).toUpperCase()} - CONFIDENTIAL) Tj ET`,
    `BT /F1 11 Tf 570 120 Td (${text(company)}) Tj ET`,
    `BT /F1 11 Tf 570 100 Td (Part No. ${text(partNumber)}  Rev A) Tj ET`,
    `BT /F1 11 Tf 570 80 Td (Material ${text(part.material.at(-1))}  Scale 1:2) Tj ET`,
    `BT /F1 11 Tf 570 60 Td (Tolerance ${text(part.tol)}) Tj ET`,
    '2 w 150 200 300 180 re S 270 260 m 330 260 l 330 320 l 270 320 l h S',
    `BT /F1 12 Tf 150 400 Td (${text(part.name).toUpperCase()}) Tj ET`,
  ].join('\n'), `/Author (${text(company)}) /Title (${text(partNumber)})`)
}

/** A small PNG standing in for a signed delivery note photo: a grey gradient, 240 × 160. */
function png() {
  const width = 240
  const height = 160
  const raw = Buffer.alloc((width * 3 + 1) * height)
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const shade = Math.round(150 + 80 * ((x + y) / (width + height)))
      raw.set([shade, shade, shade], y * (width * 3 + 1) + 1 + x * 3)
    }
  }
  const chunk = (type, data) => {
    const body = Buffer.concat([Buffer.from(type, 'ascii'), data])
    const length = Buffer.alloc(4)
    length.writeUInt32BE(data.length)
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(crc32(body))
    return Buffer.concat([length, body, crc])
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header.set([8, 2, 0, 0, 0], 8)
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', header),
    chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}

function crc32(bytes) {
  let crc = 0xffffffff
  for (const byte of bytes) {
    crc ^= byte
    for (let k = 0; k < 8; k++) crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1
  }
  return (crc ^ 0xffffffff) >>> 0
}

function fail(message) {
  console.error(message)
  process.exit(1)
}
