// Local test data: 2 customers in every customer status, 2 vendors in every vendor status, 4 staff users.
// Every account gets the password below. Developer machines only: it needs the local profile
// (developer tokens, fake email in the API log) and the local Docker containers.
//
//   node tools/seed-test-data.mjs --log <path to the API log>
//
// Companies are created through the real API (registration link → sign-up → KYC or application →
// back office review → needs profile, team, terms, NDA/MSA, activation), as far as the workflow is built.
// Statuses after Account Active and Desk Screened have no actions yet; those records are moved on in the
// database with a status history row saying so. Safe to re-run: emails that already exist are skipped,
// except customers an earlier run moved past KYC Verified directly: they are set back to KYC Verified
// (with a history row) and taken through the account set-up for real.
import { execFileSync } from 'node:child_process'
import { createHash, randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'

const PASSWORD = 'Password123#'
const API = process.env.FACTORYHUB_API ?? 'http://localhost:8080/api/v1'
const LOG = arg('--log') ?? process.env.FACTORYHUB_API_LOG
const PG = 'alpineslate-postgres-1'
const REDIS = 'factoryhub-redis'
const FORCED_NOTE = 'Test data: status set directly; the workflow for this step is not built yet'
const RESET_NOTE = 'Test data: set back to KYC verified to run the account set-up workflow'
const ACCOUNT_STATUSES = ['PROFILED', 'AGREEMENTS_PENDING', 'ACCOUNT_ACTIVE', 'FIRST_ORDER_IN_PROGRESS', 'ACTIVE_VERIFIED_PARTNER',
  'SUSPENDED', 'BLACKLISTED']
if (!LOG) fail('Give the API log file with --log <path> (the fake email writes registration links there)')

const CUSTOMER_STATUSES = ['LEAD', 'KYC_SUBMITTED', 'KYC_REJECTED', 'KYC_VERIFIED', 'PROFILED', 'AGREEMENTS_PENDING',
  'ACCOUNT_ACTIVE', 'FIRST_ORDER_IN_PROGRESS', 'ACTIVE_VERIFIED_PARTNER', 'SUSPENDED', 'BLACKLISTED']
const VENDOR_STATUSES = ['APPLIED', 'DOCUMENTS_INCOMPLETE', 'DESK_SCREENED', 'SITE_VISIT_SCHEDULED', 'LOCATION_VERIFIED',
  'LOCATION_FLAGGED', 'REJECTED', 'PRE_QUALIFIED', 'TECHNICAL_AUDIT', 'CAPA_REQUESTED', 'TECHNICALLY_APPROVED',
  'COMMERCIALS_AGREED', 'AGREEMENTS_SIGNED', 'AGREEMENT_ON_HOLD', 'ACTIVE', 'PILOT_ORDER', 'APPROVED_ACTIVE_VENDOR',
  'SUSPENDED', 'BLACKLISTED']
const STAFF = [
  { email: 'sales@staff.example', name: 'Priya Deshmukh', role: 'FACTORY_HUB_SALES' },
  { email: 'vendor-manager@staff.example', name: 'Rahul Shinde', role: 'FACTORY_HUB_VENDOR_MANAGER' },
  { email: 'management@staff.example', name: 'Kavita Rao', role: 'FACTORY_HUB_MANAGEMENT' },
  { email: 'tech-sales@staff.example', name: 'Arvind Kulkarni', role: 'FACTORY_HUB_TECH_SALES' },
]
// Seeded earlier by hand; they get the common password too.
const EARLIER = ['buyer@precision-pumps.example', 'owner@shree-cnc.example']

const CUSTOMER_NAMES = ['Sahyadri Pumps', 'Deccan Valves', 'Kaveri Hydraulics', 'Narmada Gears', 'Vindhya Motors',
  'Konkan Compressors', 'Malwa Agro Equipment', 'Satpura Turbines', 'Nilgiri Instruments', 'Godavari Castings',
  'Tapi Conveyors']
const VENDOR_NAMES = ['Shiv Precision', 'Om Sai CNC', 'Laxmi Engineering', 'Ganesh Turning', 'Balaji Fabricators',
  'Mahalaxmi Tools', 'Jai Hind Machining', 'Sri Ram Components', 'Durga Forgings', 'Annapurna Engineering',
  'Venkatesh Precision', 'Siddhivinayak Works', 'Bharat Machine Tools', 'Kalpataru Engineering', 'Vishwakarma Industries',
  'Trimurti CNC', 'Sangam Fabrication', 'Navkar Precision', 'Shakti Machining']
const CITIES = [['Pune', 'Maharashtra', '411018'], ['Nashik', 'Maharashtra', '422007'], ['Aurangabad', 'Maharashtra', '431136'],
  ['Kolhapur', 'Maharashtra', '416122'], ['Rajkot', 'Gujarat', '360024'], ['Coimbatore', 'Tamil Nadu', '641021'],
  ['Bengaluru', 'Karnataka', '560058'], ['Faridabad', 'Haryana', '121003'], ['Ludhiana', 'Punjab', '141010']]
const INDUSTRIES = ['Pumps and valves', 'Automotive', 'Agricultural equipment', 'Power generation', 'Material handling']
const BASE36 = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ'

let mobileCounter = 0
const admin = await devToken('FACTORY_HUB_SUPER_ADMIN')
const tier = await testTier()
seedStaff()  // before customers: they are assigned a relationship manager and an engineer

for (const [index, status] of CUSTOMER_STATUSES.entries()) {
  for (const n of [1, 2]) await seedCustomer(status, n, index)
}
for (const [index, status] of VENDOR_STATUSES.entries()) {
  for (const n of [1, 2]) await seedVendor(status, n, index)
}
setPasswords()
console.log(`\nDone. Every test account's password is ${PASSWORD}`)

// ---- Customers ---------------------------------------------------------------------------------------

async function seedCustomer(target, n, index) {
  const email = `${slug(target)}-${n}@customer.example`
  if (exists(email)) return repairCustomer(email, target, n)
  const [city, state, pincode] = CITIES[(index * 2 + n) % CITIES.length]
  const companyName = `${CUSTOMER_NAMES[index]} ${n === 1 ? 'Pvt Ltd' : 'Industries'}`
  const contactName = person(index * 2 + n)
  await call('POST', '/auth/signup/customer', null, {
    token: await registrationLink(email, 'CUSTOMER'), companyName, contactName, mobile: nextMobile(),
    location: city, primaryIndustry: INDUSTRIES[(index + n) % INDUSTRIES.length], otpChannel: 'EMAIL', password: PASSWORD,
  })
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const reached = await customerWorkflow(id, target, n, { companyName, city, state, pincode })
  if (reached !== target) force('customer', id, reached, target)
  console.log(`customer ${target.padEnd(24)} ${email}`)
}

/** Takes the customer as far as the built workflow goes towards the target; returns the status reached. */
async function customerWorkflow(id, target, n, company) {
  if (target === 'LEAD') {
    if (n === 2) await customerProfile(await devToken('CUSTOMER_SUPER_ADMIN', id), company)  // partly filled in
    return 'LEAD'
  }
  const token = await devToken('CUSTOMER_SUPER_ADMIN', id)
  await customerProfile(token, company)
  for (const [code, file] of [['GST_CERTIFICATE', 'GST-certificate.pdf'], ['PAN_CARD', 'PAN-card.pdf'],
    ['INCORPORATION_CERTIFICATE', 'Certificate-of-incorporation.pdf'], ['BANK_PROOF', 'Cancelled-cheque.pdf']]) {
    await call('PUT', `/customers/me/kyc/documents/${code}`, token, { fileId: await upload(token, 'CUSTOMER_KYC', file) })
  }
  await call('POST', '/customers/me/kyc/submit', token)
  if (target === 'KYC_SUBMITTED') return target

  const detail = await call('GET', `/customers/${id}`, admin)
  for (const item of detail.kyc.checklist.filter((i) => i.document)) {
    const reject = target === 'KYC_REJECTED' && item.code === (n === 1 ? 'BANK_PROOF' : 'GST_CERTIFICATE')
    await call('POST', `/customers/${id}/kyc/documents/${item.document.id}/decision`, admin, reject
      ? { approve: false, reason: n === 1 ? 'The cheque is not cancelled and the IFSC is not readable.' : 'This certificate is for a different GSTIN.' }
      : { approve: true })
  }
  if (target === 'KYC_REJECTED') {
    await call('POST', `/customers/${id}/kyc/decision`, admin, { decision: 'RETURN', note: 'Please upload a corrected document; see the note on it.' })
    return target
  }
  await call('POST', `/customers/${id}/kyc/decision`, admin, { decision: 'VERIFY' })
  if (target === 'KYC_VERIFIED') return target
  return accountSetUp(id, target, n)
}

/** Needs profile, team, payment terms, NDA and MSA, activation (EP-07, EP-08), as far as the target needs. */
async function accountSetUp(id, target, n) {
  const token = await devToken('CUSTOMER_SUPER_ADMIN', id)
  await call('PUT', `/customers/${id}/needs-profile`, admin, n === 1
    ? { processes: ['CNC', 'VMC'], materials: 'EN8, EN24, SS304', monthlyVolume: '1,500 parts', batchSize: '100 to 300', tolerances: '±0.02 mm on bores' }
    : { processes: ['HEAVY_FABRICATION', 'CUTTING'], materials: 'IS 2062 plate, MS sections', monthlyVolume: '40 tonnes', batchSize: '5 to 20 assemblies', tolerances: '±1 mm' })
  const sales = sql(`select id from iam.user_account where email = '${STAFF[0].email}'`)
  await call('PUT', `/customers/${id}/assignment`, admin, { rmUserId: sales })
  await call('POST', `/customers/${id}/assignment/auto`, admin)
  await call('PUT', '/customers/me/payment-terms', token, { terms: n === 1 ? 'ADVANCE' : 'MILESTONE' })
  if (target === 'PROFILED') return target

  const sent = await call('POST', `/customers/${id}/agreements/send`, admin)
  const [nda, msa] = ['NDA', 'MSA'].map((kind) => sent.agreements.find((a) => a.kind === kind && a.current))
  if (target === 'AGREEMENTS_PENDING') {
    // 1: nothing signed yet; 2: NDA signed and waiting to be checked.
    if (n === 2) await signedCopy(token, nda)
    return target
  }
  for (const agreement of [nda, msa]) {
    await signedCopy(token, agreement)
    await call('POST', `/customers/${id}/agreements/${agreement.id}/decision`, admin, { approve: true })
  }
  await call('POST', `/customers/${id}/activate`, admin)
  return 'ACCOUNT_ACTIVE'
}

async function signedCopy(token, agreement) {
  const fileId = await upload(token, 'CUSTOMER_AGREEMENT', `${agreement.kind}-signed.pdf`)
  await call('PUT', `/customers/me/agreements/${agreement.id}/signed-copy`, token, { fileId })
}

/** A customer an earlier run moved past KYC Verified directly: set back and taken through the set-up. */
async function repairCustomer(email, target, n) {
  if (!ACCOUNT_STATUSES.includes(target)) return console.log(`skip ${email} (exists)`)
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const set = sql(`select (select count(*) from customer.needs_profile where customer_id = '${id}')
                        + (select count(*) from customer.agreement where customer_id = '${id}')`)
  if (set !== '0') return console.log(`skip ${email} (exists)`)
  const status = sql(`select status from customer.customer where id = '${id}'`)
  force('customer', id, status, 'KYC_VERIFIED', RESET_NOTE)
  const reached = await accountSetUp(id, target, n)
  if (reached !== target) force('customer', id, reached, target)
  console.log(`customer ${target.padEnd(24)} ${email} (account set up again)`)
}

async function customerProfile(token, { companyName, city, state, pincode }) {
  const { gstin, pan } = taxIds()
  await call('PUT', '/customers/me/kyc/profile', token, {
    legalName: companyName.replace('Pvt Ltd', 'Private Limited'), gstin, pan,
    addresses: [{ kind: 'REGISTERED', addressLine: `Plot ${10 + (mobileCounter % 80)}, MIDC Industrial Area`, city, state, pincode }],
    bankAccountName: companyName, bankAccountNumber: String(50200000000000 + mobileCounter), bankIfsc: 'HDFC0001234', bankName: 'HDFC Bank',
  })
}

// ---- Vendors -------------------------------------------------------------------------------------------

async function seedVendor(target, n, index) {
  const email = `${slug(target)}-${n}@vendor.example`
  if (exists(email)) return console.log(`skip ${email} (exists)`)
  const [city, state, pincode] = CITIES[(index + n) % CITIES.length]
  const companyName = `${VENDOR_NAMES[index]} ${n === 1 ? 'Works' : 'Engineering Co'}`
  const ids = taxIds()
  await call('POST', '/auth/signup/vendor', null, {
    token: await registrationLink(email, 'VENDOR'), companyName, contactName: person(index * 3 + n), mobile: nextMobile(),
    gstin: ids.gstin, factoryLocation: city, otpChannel: 'EMAIL', password: PASSWORD,
  })
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const reached = await vendorWorkflow(id, target, n, { companyName, city, state, pincode, pan: ids.pan })
  if (reached !== target) force('vendor', id, reached, target)
  console.log(`vendor   ${target.padEnd(24)} ${email}`)
}

async function vendorWorkflow(id, target, n, company) {
  const token = await devToken('VENDOR_SUPER_ADMIN', id)
  const incomplete = target === 'DOCUMENTS_INCOMPLETE' && n === 1  // submitted with things missing
  await call('PUT', '/vendors/me/application', token, {
    legalName: company.companyName, pan: company.pan, factoryAddress: `Gat ${100 + (mobileCounter % 300)}, MIDC`,
    factoryCity: company.city, factoryState: company.state, factoryPincode: company.pincode,
    bankAccountName: company.companyName, bankAccountNumber: incomplete ? '' : String(33440000000 + mobileCounter),
    bankIfsc: 'SBIN0001234', bankName: 'State Bank of India',
  })
  if (!incomplete) {
    await call('POST', '/vendors/me/application/machines', token, {
      machines: [
        { machineType: 'VMC', make: 'BFW', model: 'BMV 45', quantity: 1 + n, bedSize: '800 x 450 mm', precision: '±0.01 mm' },
        { machineType: 'CNC lathe', make: 'Ace Micromatic', model: 'LT-20', quantity: 2, bedSize: 'Ø400 x 600 mm', precision: '±0.02 mm' },
      ],
    })
  }
  const documents = [['GST_CERTIFICATE', 'GST-certificate.pdf'], ['PAN_CARD', 'PAN-card.pdf'], ['BANK_PROOF', 'Bank-letter.pdf']]
  for (const [code, file] of incomplete ? documents.slice(0, 1) : documents) {
    await call('PUT', `/vendors/me/application/documents/${code}`, token, { fileId: await upload(token, 'VENDOR_DOCUMENT', file) })
  }
  const submitted = await call('POST', '/vendors/me/application/submit', token)
  if (incomplete || target === 'APPLIED') return submitted.status
  if (target === 'DOCUMENTS_INCOMPLETE') {
    await call('POST', `/vendors/${id}/return`, admin, { reason: 'The bank letter is not signed. Please upload a signed copy.' })
    return target
  }
  if (target === 'REJECTED') {
    await call('POST', `/vendors/${id}/reject`, admin, {
      reason: n === 1 ? 'The machines listed do not match our current needs.' : 'The GST registration is for a trading business, not manufacturing.',
    })
    return target
  }
  // Desk screening, then the later statuses.
  await call('POST', `/vendors/${id}/screening/tax-id-check`, admin)
  const detail = await call('GET', `/vendors/${id}`, admin)
  for (const machine of detail.application.machines) {
    await call('POST', `/vendors/${id}/machines/${machine.id}/claim`, admin, { accept: true })
  }
  const skills = detail.screening.skills.filter((s) => ['CNC', 'VMC', 'TURNING'].includes(s.code)).map((s) => s.id)
  await call('PUT', `/vendors/${id}/screening`, admin, { skillIds: skills, tierId: tier, note: 'Test data: screened by the seed script.' })
  await call('POST', `/vendors/${id}/screening/complete`, admin)
  return 'DESK_SCREENED'
}

/** Desk screening needs a tier; real tiers wait for O-09, so test data uses a clearly named one. */
async function testTier() {
  const tiers = await call('GET', '/settings/tiers', admin)
  const existing = tiers.find((t) => t.name === 'Test tier')
  if (existing) return existing.id
  return (await call('POST', '/settings/tiers', admin, {
    name: 'Test tier', description: 'Local test data only; real tiers wait for O-09', active: true, sortOrder: 10,
  })).id
}

// ---- Staff and passwords ---------------------------------------------------------------------------------

function seedStaff() {
  for (const staff of STAFF) {
    if (exists(staff.email)) {
      console.log(`skip ${staff.email} (exists)`)
      continue
    }
    const id = randomUUID()
    sql(`insert into iam.user_account (id, email, display_name, audience, status, password_hash, email_verified_at,
           preferred_otp_channel, created_at, updated_at, version)
         values ('${id}', '${staff.email}', '${staff.name}', 'FACTORY_HUB', 'ACTIVE', null, now(), 'EMAIL', now(), now(), 0);
         insert into iam.user_role (user_id, role_code, granted_at) values ('${id}', '${staff.role}', now());`)
    console.log(`staff    ${staff.role.padEnd(24)} ${staff.email}`)
  }
}

function setPasswords() {
  const hash = sql(`select password_hash from iam.user_account where email like '%@customer.example' and password_hash is not null limit 1`)
  if (!hash) fail('No seeded account to copy the password hash from')
  // Sign-up leaves accounts waiting for the first email code; test accounts are verified straight away.
  const emails = [...EARLIER, ...STAFF.map((s) => s.email)].map((e) => `'${e}'`).join(', ')
  const changed = sql(`with updated as (
      update iam.user_account set password_hash = '${hash}', status = 'ACTIVE',
             email_verified_at = coalesce(email_verified_at, now()), failed_login_count = 0, locked_until = null, updated_at = now()
       where email like '%@customer.example' or email like '%@vendor.example' or email in (${emails})
      returning 1) select count(*) from updated`)
  console.log(`${changed} test accounts active with the common password`)
}

// ---- Helpers ---------------------------------------------------------------------------------------------

/** Moves a record on in the database, for statuses whose workflow actions do not exist yet. */
function force(kind, id, from, to, note = FORCED_NOTE) {
  const table = kind === 'customer' ? 'customer.customer' : 'vendor.vendor'
  const history = kind === 'customer' ? 'customer.customer_status_history' : 'vendor.vendor_status_history'
  sql(`update ${table} set status = '${to}', updated_at = now(), version = version + 1 where id = '${id}';
       insert into ${history} (id, ${kind}_id, from_status, to_status, reason, changed_at)
       values ('${randomUUID()}', '${id}', '${from}', '${to}', '${note}', now());`)
}

async function registrationLink(email, audience) {
  // Local only: clear the link rate-limit counters so 60 sign-ups fit in one run.
  execFileSync('docker', ['exec', REDIS, 'sh', '-c', "redis-cli --scan --pattern 'iam:rate:*' | xargs -r redis-cli del > /dev/null"])
  await call('POST', '/auth/registration-links', null, { email, audience })
  for (let attempt = 0; attempt < 40; attempt++) {
    const log = readFileSync(LOG, 'utf8')
    const at = log.lastIndexOf(`to=${email} `)
    const match = at >= 0 && /register\?token=([A-Za-z0-9_-]+)/.exec(log.slice(at))
    if (match) return match[1]
    await new Promise((resolve) => setTimeout(resolve, 250))
  }
  fail(`No registration link for ${email} in ${LOG}`)
}

async function upload(token, purpose, fileName) {
  const bytes = Buffer.from(`%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n% ${fileName} (test data)\n${'x'.repeat(2000)}\n%%EOF\n`)
  const session = await call('POST', '/files/uploads', token, { purpose, fileName, contentType: 'application/pdf', sizeBytes: bytes.length })
  const sha256 = createHash('sha256').update(bytes).digest('base64')
  const target = await call('POST', `/files/uploads/${session.fileId}/parts`, token, { partNumber: 1, sha256 })
  const put = await fetch(target.url, { method: 'PUT', headers: target.headers, body: bytes })
  if (!put.ok) fail(`Storage refused the upload: ${put.status} ${await put.text()}`)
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
  if (!response.ok) fail(`${method} ${path} → ${response.status} ${text}`)
  return text ? JSON.parse(text) : null
}

function sql(statement) {
  return execFileSync('docker', ['exec', '-i', PG, 'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d factoryhub -Atq'],
    { input: statement, encoding: 'utf8' }).trim()
}

function exists(email) {
  return sql(`select count(*) from iam.user_account where lower(email) = lower('${email}')`) !== '0'
}

/** A well-formed GSTIN (real check character) whose PAN the fake verifier reports as active. */
function taxIds() {
  const letters = () => String.fromCharCode(65 + Math.floor(Math.random() * 26))
  const pan = letters() + letters() + letters() + 'C' + letters() + String(1000 + Math.floor(Math.random() * 8000)) + letters()
  const first14 = '27' + pan + '1Z'
  let sum = 0
  for (let i = 0; i < 14; i++) {
    const product = BASE36.indexOf(first14[i]) * (i % 2 === 0 ? 1 : 2)
    sum += Math.floor(product / 36) + (product % 36)
  }
  return { gstin: first14 + BASE36[(36 - (sum % 36)) % 36], pan }
}

function person(i) {
  const first = ['Asha', 'Vikram', 'Neha', 'Sanjay', 'Pooja', 'Amit', 'Sneha', 'Rohan', 'Anjali', 'Manoj', 'Deepa', 'Suresh']
  const last = ['Kulkarni', 'Patil', 'Joshi', 'Iyer', 'Shah', 'Reddy', 'Nair', 'Gupta', 'Pawar', 'Menon', 'Bhat']
  return `${first[i % first.length]} ${last[(i * 7) % last.length]}`
}

function nextMobile() {
  mobileCounter += 1
  return `98${String(20000000 + mobileCounter * 7919).slice(-8)}`
}

function slug(status) {
  return status.toLowerCase().replaceAll('_', '-')
}

function arg(name) {
  const at = process.argv.indexOf(name)
  return at > 0 ? process.argv[at + 1] : undefined
}

function fail(message) {
  console.error(message)
  process.exit(1)
}
