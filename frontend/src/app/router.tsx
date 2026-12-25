import { createBrowserRouter, Navigate } from 'react-router'
import { RequirePortal } from '../auth/RequirePortal'
import { Placeholder } from '../components/layout/Placeholder'
import { PortalLayout, type NavItem } from '../components/layout/PortalLayout'
import { ForgotPasswordPage } from '../pages/auth/ForgotPasswordPage'
import { RegisterPage } from '../pages/auth/RegisterPage'
import { ResetPasswordPage } from '../pages/auth/ResetPasswordPage'
import { SignInPage } from '../pages/auth/SignInPage'
import { AuditPage, AuditsPage } from '../pages/backoffice/AuditsPage'
import { CustomerReviewPage, CustomersPage } from '../pages/backoffice/CustomersPage'
import { BackOfficeHomePage } from '../pages/backoffice/HomePage'
import { InvitationsPage } from '../pages/backoffice/InvitationsPage'
import { LeadPage, LeadsPage } from '../pages/backoffice/LeadsPage'
import { OrderPage, OrdersPage } from '../pages/backoffice/OrdersPage'
import { DispatchPage, FinancePage } from '../pages/backoffice/FinancePages'
import { InspectionsPage } from '../pages/backoffice/QualityPages'
import { QuotationsPage } from '../pages/backoffice/QuotationsPage'
import { SettingsPage } from '../pages/backoffice/SettingsPage'
import { StaffUsersPage } from '../pages/backoffice/StaffUsersPage'
import { TasksPage } from '../pages/backoffice/TasksPage'
import { VendorScreeningPage, VendorsPage } from '../pages/backoffice/VendorsPage'
import { CustomerAgreementsPage, CustomerDashboardPage } from '../pages/customer/AccountPages'
import { CustomerOrderPage, CustomerOrdersPage } from '../pages/customer/OrderPages'
import { CustomerRfqPage, CustomerRfqsPage } from '../pages/customer/RfqPages'
import { KycPage } from '../pages/customer/KycPage'
import { DevSignInPage } from '../pages/DevSignInPage'
import { HomeRedirect } from '../pages/HomeRedirect'
import { RolesPage } from '../pages/RolesPage'
import { TeamPage } from '../pages/shared/TeamPage'
import { ApplicationPage } from '../pages/vendor/ApplicationPage'
import { VendorAgreementsPage, VendorDashboardPage } from '../pages/vendor/VendorHomePages'
import { VendorPaymentsPage } from '../pages/vendor/PaymentPages'
import { VendorPurchaseOrderPage, VendorPurchaseOrdersPage } from '../pages/vendor/PurchaseOrderPages'
import { VendorRfqPage, VendorRfqsPage } from '../pages/vendor/VendorRfqPages'

// Menu entries limited to roles with the matching permission in roles.yml; the API enforces it.
const INVITERS = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN', 'FACTORY_HUB_SALES', 'FACTORY_HUB_VENDOR_MANAGER']
const STAFF_MANAGERS = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN']
const CUSTOMER_VIEWERS = [...STAFF_MANAGERS, 'FACTORY_HUB_SALES', 'FACTORY_HUB_MANAGEMENT']
const VENDOR_VIEWERS = [
  ...STAFF_MANAGERS,
  'FACTORY_HUB_VENDOR_MANAGER',
  'FACTORY_HUB_MANAGEMENT',
  'FACTORY_HUB_AUDITOR',
  'FACTORY_HUB_FINANCE',
]
const RFQ_VIEWERS = [
  ...STAFF_MANAGERS,
  'FACTORY_HUB_SALES',
  'FACTORY_HUB_TECH_SALES',
  'FACTORY_HUB_ENGINEER',
  'FACTORY_HUB_MANAGEMENT',
]
const FINANCE_VIEWERS = [...STAFF_MANAGERS, 'FACTORY_HUB_FINANCE', 'FACTORY_HUB_MANAGEMENT']
const ORDER_VIEWERS = [
  ...STAFF_MANAGERS,
  'FACTORY_HUB_SALES',
  'FACTORY_HUB_OPERATIONS',
  'FACTORY_HUB_QUALITY',
  'FACTORY_HUB_VENDOR_MANAGER',
  'FACTORY_HUB_FINANCE',
  'FACTORY_HUB_MANAGEMENT',
]
const AUDITORS = [...STAFF_MANAGERS, 'FACTORY_HUB_VENDOR_MANAGER', 'FACTORY_HUB_AUDITOR']
const CUSTOMER_TEAM_ADMINS = ['CUSTOMER_SUPER_ADMIN', 'CUSTOMER_ADMIN']
const VENDOR_TEAM_ADMINS = ['VENDOR_SUPER_ADMIN', 'VENDOR_ADMIN']

// Menus follow the UI mock (docs/factoryHubMockScreen.html) and the architecture's portal screen lists.
const customerNav: NavItem[] = [
  { to: '/customer', label: 'Dashboard', icon: 'grid' },
  { to: '/customer/rfqs', label: 'RFQs & quotes', icon: 'list' },
  { to: '/customer/orders', label: 'Orders & tracking', icon: 'bag' },
  { to: '/customer/kyc', label: 'Company KYC', icon: 'shield' },
  { to: '/customer/agreements', label: 'Terms & agreements', icon: 'doc' },
  { to: '/customer/documents', label: 'Documents', icon: 'doc' },
  { to: '/customer/team', label: 'Team', icon: 'users', roles: CUSTOMER_TEAM_ADMINS },
]
const vendorNav: NavItem[] = [
  { to: '/vendor', label: 'Dashboard', icon: 'grid' },
  { to: '/vendor/application', label: 'Application', icon: 'doc' },
  { to: '/vendor/agreements', label: 'Agreements', icon: 'doc' },
  { to: '/vendor/rfqs', label: 'RFQs to quote', icon: 'list' },
  { to: '/vendor/purchase-orders', label: 'Purchase orders', icon: 'bag' },
  { to: '/vendor/payments', label: 'Payments', icon: 'card' },
  { to: '/vendor/team', label: 'Team', icon: 'users', roles: VENDOR_TEAM_ADMINS },
]
const backOfficeNav: NavItem[] = [
  { to: '/backoffice', label: 'Dashboard', icon: 'grid' },
  { to: '/backoffice/tasks', label: 'Tasks', icon: 'list' },
  { to: '/backoffice/leads', label: 'Leads & RFQs', icon: 'list', roles: RFQ_VIEWERS },
  { to: '/backoffice/customers', label: 'Customers', icon: 'user', roles: CUSTOMER_VIEWERS },
  { to: '/backoffice/vendors', label: 'Vendors', icon: 'plant', roles: VENDOR_VIEWERS },
  { to: '/backoffice/audits', label: 'Audits', icon: 'search', roles: AUDITORS },
  { to: '/backoffice/invitations', label: 'Invitations', icon: 'mail', roles: INVITERS },
  { to: '/backoffice/quotations', label: 'Quotations', icon: 'doc', roles: RFQ_VIEWERS },
  { to: '/backoffice/orders', label: 'Orders', icon: 'bag', roles: ORDER_VIEWERS },
  { to: '/backoffice/inspections', label: 'Inspections', icon: 'search', roles: ORDER_VIEWERS },
  { to: '/backoffice/dispatch', label: 'Dispatch & logistics', icon: 'truck', roles: [...ORDER_VIEWERS, 'FACTORY_HUB_LOGISTICS'] },
  { to: '/backoffice/finance', label: 'Finance', icon: 'card', roles: FINANCE_VIEWERS },
  { to: '/backoffice/reports', label: 'Reports', icon: 'chart' },
  { to: '/backoffice/staff-users', label: 'Staff users', icon: 'users', roles: STAFF_MANAGERS },
  { to: '/backoffice/roles', label: 'Roles', icon: 'shield' },
  { to: '/backoffice/settings', label: 'Settings', icon: 'gear', roles: STAFF_MANAGERS },
]

export const router = createBrowserRouter([
  { path: '/', element: <HomeRedirect /> },
  { path: '/sign-in', element: <SignInPage /> },
  { path: '/register', element: <RegisterPage /> },
  { path: '/forgot-password', element: <ForgotPasswordPage /> },
  { path: '/reset-password', element: <ResetPasswordPage /> },
  // Developer sign-in: dev server only, and the API offers it only with the local profile.
  ...(import.meta.env.DEV ? [{ path: '/dev-sign-in', element: <DevSignInPage /> }] : []),
  {
    element: <RequirePortal portal="customer" />,
    children: [
      {
        path: '/customer',
        element: (
          <PortalLayout
            portalName="CUSTOMER PORTAL"
            nav={customerNav}
            sideNote="Your drawings are protected by a mutual NDA. Questions? Message your relationship manager."
          />
        ),
        children: [
          { index: true, element: <CustomerDashboardPage /> },
          { path: 'rfqs', element: <CustomerRfqsPage /> },
          { path: 'rfqs/:id', element: <CustomerRfqPage /> },
          { path: 'agreements', element: <CustomerAgreementsPage /> },
          { path: 'orders', element: <CustomerOrdersPage /> },
          { path: 'orders/:id', element: <CustomerOrderPage /> },
          { path: 'kyc', element: <KycPage /> },
          { path: 'documents', element: <Placeholder title="Documents" story="EP-03" /> },
          { path: 'team', element: <TeamPage /> },
        ],
      },
    ],
  },
  {
    element: <RequirePortal portal="vendor" />,
    children: [
      {
        path: '/vendor',
        element: (
          <PortalLayout
            portalName="VENDOR PORTAL"
            nav={vendorNav}
            sideNote="You see RFQs by factoryHub Ref No. only. Do not contact end customers."
          />
        ),
        children: [
          { index: true, element: <VendorDashboardPage /> },
          { path: 'agreements', element: <VendorAgreementsPage /> },
          { path: 'rfqs', element: <VendorRfqsPage /> },
          { path: 'rfqs/:refNo', element: <VendorRfqPage /> },
          { path: 'purchase-orders', element: <VendorPurchaseOrdersPage /> },
          { path: 'purchase-orders/:poNumber', element: <VendorPurchaseOrderPage /> },
          { path: 'application', element: <ApplicationPage /> },
          { path: 'payments', element: <VendorPaymentsPage /> },
          { path: 'team', element: <TeamPage /> },
        ],
      },
    ],
  },
  {
    element: <RequirePortal portal="backoffice" />,
    children: [
      {
        path: '/backoffice',
        element: (
          <PortalLayout
            portalName="BACK OFFICE"
            nav={backOfficeNav}
            sideNote="Vendor identity is hidden from customers. Drawings go out by factoryHub Ref No. only."
          />
        ),
        children: [
          { index: true, element: <BackOfficeHomePage /> },
          { path: 'leads', element: <LeadsPage /> },
          { path: 'leads/:id', element: <LeadPage /> },
          { path: 'tasks', element: <TasksPage /> },
          { path: 'customers', element: <CustomersPage /> },
          { path: 'customers/:id', element: <CustomerReviewPage /> },
          { path: 'vendors', element: <VendorsPage /> },
          { path: 'vendors/:id', element: <VendorScreeningPage /> },
          { path: 'audits', element: <AuditsPage /> },
          { path: 'audits/:id', element: <AuditPage /> },
          { path: 'invitations', element: <InvitationsPage /> },
          { path: 'quotations', element: <QuotationsPage /> },
          { path: 'orders', element: <OrdersPage /> },
          { path: 'orders/:id', element: <OrderPage /> },
          { path: 'inspections', element: <InspectionsPage /> },
          { path: 'dispatch', element: <DispatchPage /> },
          { path: 'finance', element: <FinancePage /> },
          { path: 'reports', element: <Placeholder title="Reports" story="EP-26" /> },
          { path: 'staff-users', element: <StaffUsersPage /> },
          { path: 'roles', element: <RolesPage /> },
          { path: 'settings', element: <SettingsPage /> },
        ],
      },
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
])
