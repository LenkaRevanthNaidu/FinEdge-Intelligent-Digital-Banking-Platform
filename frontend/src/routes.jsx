import { AccountsPage } from './pages/customer/AccountsPage.jsx'
import { AddMoneyPage } from './pages/customer/AddMoneyPage.jsx'
import { AssistantPage } from './pages/customer/AssistantPage.jsx'
import { BeneficiariesPage } from './pages/customer/BeneficiariesPage.jsx'
import { CalculatorPage } from './pages/customer/CalculatorPage.jsx'
import { DashboardPage } from './pages/customer/DashboardPage.jsx'
import { LoanPage } from './pages/customer/LoanPage.jsx'
import { LoansPage } from './pages/customer/LoansPage.jsx'
import { ProfilePage } from './pages/customer/ProfilePage.jsx'
import { TransactionsPage } from './pages/customer/TransactionsPage.jsx'
import { TransferPage } from './pages/customer/TransferPage.jsx'
import { AdminDashboard } from './pages/admin/AdminDashboard.jsx'
import { AllCustomersPage } from './pages/admin/AllCustomersPage.jsx'
import { AuditPage } from './pages/admin/AuditPage.jsx'
import { DayEndPage } from './pages/admin/DayEndPage.jsx'
import { ReportsPage } from './pages/admin/ReportsPage.jsx'
import { UsersPage } from './pages/admin/UsersPage.jsx'
import { EmployeeDashboard } from './pages/employee/EmployeeDashboard.jsx'
import { CustomerPage } from './pages/employee/CustomerPage.jsx'
import { KycQueuePage } from './pages/employee/KycQueuePage.jsx'
import { KycReviewPage } from './pages/employee/KycReviewPage.jsx'
import { MyCustomersPage } from './pages/employee/MyCustomersPage.jsx'
import { FraudDashboard } from './pages/fraud/FraudDashboard.jsx'
import { FraudAlertPage } from './pages/fraud/FraudAlertPage.jsx'
import { FraudAlertsPage } from './pages/fraud/FraudAlertsPage.jsx'
import { LoanDashboard } from './pages/loan-officer/LoanDashboard.jsx'
import { LoanQueuePage } from './pages/loan-officer/LoanQueuePage.jsx'
import { LoanReviewPage } from './pages/loan-officer/LoanReviewPage.jsx'
import { NotificationsPage } from './pages/shared/NotificationsPage.jsx'

/** Every page of every role. A page with a menu text appears in the sidebar, under its group title if it has one. Every role has a dashboard at '/'. */
const PAGES = {
  CUSTOMER: [
    { path: '/', menu: 'Dashboard', icon: 'home', element: <DashboardPage /> },
    { path: '/accounts', menu: 'Accounts', icon: 'accounts', element: <AccountsPage /> },
    { path: '/transactions', menu: 'Transactions', icon: 'history', element: <TransactionsPage /> },
    { path: '/add-money', group: 'Payments', menu: 'Add money', icon: 'add', element: <AddMoneyPage /> },
    { path: '/transfer', group: 'Payments', menu: 'Transfer', icon: 'transfer', element: <TransferPage /> },
    { path: '/beneficiaries', group: 'Payments', menu: 'Beneficiaries', icon: 'people', element: <BeneficiariesPage /> },
    { path: '/loans', group: 'Borrowing', menu: 'Loans', icon: 'loan', element: <LoansPage /> },
    { path: '/loans/:id', element: <LoanPage /> },
    { path: '/calculator', group: 'Borrowing', menu: 'EMI calculator', icon: 'calculator', element: <CalculatorPage /> },
    { path: '/assistant', group: 'Service', menu: 'AI assistant', icon: 'chat', element: <AssistantPage /> },
    { path: '/profile', group: 'Service', menu: 'Profile and KYC', icon: 'profile', element: <ProfilePage /> },
  ],
  BANK_EMPLOYEE: [
    { path: '/', menu: 'Dashboard', icon: 'home', element: <EmployeeDashboard /> },
    { path: '/kyc', menu: 'KYC review', icon: 'check', element: <KycQueuePage /> },
    { path: '/kyc/:id', element: <KycReviewPage /> },
    { path: '/customers', menu: 'My customers', icon: 'people', element: <MyCustomersPage /> },
    { path: '/customers/:id', element: <CustomerPage /> },
  ],
  LOAN_OFFICER: [
    { path: '/', menu: 'Dashboard', icon: 'home', element: <LoanDashboard /> },
    { path: '/loan-review', menu: 'Loan review', icon: 'loan', element: <LoanQueuePage /> },
    { path: '/loan-review/:id', element: <LoanReviewPage /> },
    { path: '/calculator', menu: 'EMI calculator', icon: 'calculator', element: <CalculatorPage /> },
  ],
  FRAUD_ANALYST: [
    { path: '/', menu: 'Dashboard', icon: 'home', element: <FraudDashboard /> },
    { path: '/fraud', menu: 'Fraud alerts', icon: 'shield', element: <FraudAlertsPage /> },
    { path: '/fraud/:id', element: <FraudAlertPage /> },
  ],
  ADMIN: [
    { path: '/', menu: 'Dashboard', icon: 'home', element: <AdminDashboard /> },
    { path: '/reports', menu: 'Reports', icon: 'report', element: <ReportsPage /> },
    { path: '/day-end', menu: 'Day end', icon: 'calendar', element: <DayEndPage /> },
    { path: '/users', menu: 'Users', icon: 'people', element: <UsersPage /> },
    { path: '/customers', menu: 'Customers', icon: 'profile', element: <AllCustomersPage /> },
    { path: '/audit', menu: 'Audit records', icon: 'history', element: <AuditPage /> },
  ],
}

const SHARED = [{ path: '/notifications', element: <NotificationsPage /> }]

export const pagesFor = (user) => [...user.roles.flatMap((role) => PAGES[role] ?? []), ...SHARED]
