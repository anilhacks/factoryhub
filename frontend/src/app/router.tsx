import { createBrowserRouter, Navigate } from 'react-router'
import { RequirePortal } from '../auth/RequirePortal'
import { Placeholder } from '../components/layout/Placeholder'
import { PortalLayout, type NavItem } from '../components/layout/PortalLayout'
import { ForgotPasswordPage } from '../pages/auth/ForgotPasswordPage'
import { RegisterPage } from '../pages/auth/RegisterPage'
import { ResetPasswordPage } from '../pages/auth/ResetPasswordPage'
import { SignInPage } from '../pages/auth/SignInPage'
import { InvitationsPage } from '../pages/backoffice/InvitationsPage'
import { StaffUsersPage } from '../pages/backoffice/StaffUsersPage'
import { DevSignInPage } from '../pages/DevSignInPage'
import { HomeRedirect } from '../pages/HomeRedirect'
import { RolesPage } from '../pages/RolesPage'

// Menu entries limited to roles with the matching permission in roles.yml; the API enforces it.
const INVITERS = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN', 'FACTORY_HUB_SALES', 'FACTORY_HUB_VENDOR_MANAGER']
const STAFF_MANAGERS = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN']

// Menus follow the UI mock (docs/factoryHubMockScreen.html) and the architecture's portal screen lists.
const customerNav: NavItem[] = [
  { to: '/customer', label: 'Dashboard', icon: 'grid' },
  { to: '/customer/rfqs', label: 'RFQs & quotes', icon: 'list' },
  { to: '/customer/orders', label: 'Orders & tracking', icon: 'bag' },
  { to: '/customer/documents', label: 'Documents', icon: 'doc' },
  { to: '/customer/team', label: 'Team', icon: 'users' },
]
const vendorNav: NavItem[] = [
  { to: '/vendor', label: 'Dashboard', icon: 'grid' },
  { to: '/vendor/rfqs', label: 'RFQs to quote', icon: 'list' },
  { to: '/vendor/purchase-orders', label: 'Purchase orders', icon: 'bag' },
  { to: '/vendor/payments', label: 'Payments', icon: 'card' },
  { to: '/vendor/team', label: 'Team', icon: 'users' },
]
const backOfficeNav: NavItem[] = [
  { to: '/backoffice', label: 'Dashboard', icon: 'grid' },
  { to: '/backoffice/leads', label: 'Leads & RFQs', icon: 'list' },
  { to: '/backoffice/customers', label: 'Customers', icon: 'user' },
  { to: '/backoffice/vendors', label: 'Vendors', icon: 'plant' },
  { to: '/backoffice/invitations', label: 'Invitations', icon: 'mail', roles: INVITERS },
  { to: '/backoffice/quotations', label: 'Quotations', icon: 'doc' },
  { to: '/backoffice/orders', label: 'Orders', icon: 'bag' },
  { to: '/backoffice/inspections', label: 'Inspections', icon: 'search' },
  { to: '/backoffice/dispatch', label: 'Dispatch & logistics', icon: 'truck' },
  { to: '/backoffice/finance', label: 'Finance', icon: 'card' },
  { to: '/backoffice/reports', label: 'Reports', icon: 'chart' },
  { to: '/backoffice/staff-users', label: 'Staff users', icon: 'users', roles: STAFF_MANAGERS },
  { to: '/backoffice/roles', label: 'Roles', icon: 'shield' },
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
          { index: true, element: <Placeholder title="Dashboard" story="ST-26.1" /> },
          { path: 'rfqs', element: <Placeholder title="RFQs & quotes" story="EP-14, EP-18" /> },
          { path: 'orders', element: <Placeholder title="Orders & tracking" story="EP-19, EP-21" /> },
          { path: 'documents', element: <Placeholder title="Documents" story="EP-03" /> },
          { path: 'team', element: <Placeholder title="Team" story="ST-01.4" /> },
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
          { index: true, element: <Placeholder title="Dashboard" story="ST-26.2" /> },
          { path: 'rfqs', element: <Placeholder title="RFQs to quote" story="EP-17" /> },
          { path: 'purchase-orders', element: <Placeholder title="Purchase orders" story="EP-20, EP-21" /> },
          { path: 'payments', element: <Placeholder title="Payments" story="EP-23" /> },
          { path: 'team', element: <Placeholder title="Team" story="ST-01.4" /> },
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
          { index: true, element: <Placeholder title="Operations dashboard" story="EP-26" /> },
          { path: 'leads', element: <Placeholder title="Leads & RFQs" story="EP-14" /> },
          { path: 'customers', element: <Placeholder title="Customers" story="EP-06, EP-07" /> },
          { path: 'vendors', element: <Placeholder title="Vendors" story="EP-09" /> },
          { path: 'invitations', element: <InvitationsPage /> },
          { path: 'quotations', element: <Placeholder title="Quotations" story="EP-18" /> },
          { path: 'orders', element: <Placeholder title="Orders" story="EP-19" /> },
          { path: 'inspections', element: <Placeholder title="Inspections" story="EP-22" /> },
          { path: 'dispatch', element: <Placeholder title="Dispatch & logistics" story="EP-24" /> },
          { path: 'finance', element: <Placeholder title="Finance" story="EP-23" /> },
          { path: 'reports', element: <Placeholder title="Reports" story="EP-26" /> },
          { path: 'staff-users', element: <StaffUsersPage /> },
          { path: 'roles', element: <RolesPage /> },
        ],
      },
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
])
