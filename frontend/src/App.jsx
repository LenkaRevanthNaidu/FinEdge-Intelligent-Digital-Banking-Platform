import { Link, Navigate, Route, Routes } from 'react-router'
import { useUser } from './auth/session.js'
import { Layout } from './components/Layout.jsx'
import { Empty, PageHeader } from './components/ui.jsx'
import { LoginPage } from './pages/LoginPage.jsx'
import { RegisterPage } from './pages/RegisterPage.jsx'
import { pagesFor } from './routes.jsx'

/**
 * Only the pages of the user's role exist. This is for a clear menu, not for security:
 * anyone can change JavaScript in their own browser, so the backend checks every request again.
 */
export function App() {
  const user = useUser()
  if (!user) {
    return (
      <Routes>
        <Route path="/register" element={<RegisterPage />} />
        {/* Any other address shows the login form and keeps the address, so the page opens after login. */}
        <Route path="*" element={<LoginPage />} />
      </Routes>
    )
  }
  const pages = pagesFor(user)
  return (
    <Routes>
      {/* The key throws away everything on screen when another user logs in. */}
      <Route key={user.id} element={<Layout key={user.id} pages={pages} />}>
        {pages.map((page) => <Route key={page.path} path={page.path} element={page.element} />)}
        {!pages.some((page) => page.path === '/') && <Route path="/" element={<Navigate to={pages[0].path} replace />} />}
        <Route path="/login" element={<Navigate to="/" replace />} />
        <Route path="/register" element={<Navigate to="/" replace />} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  )
}

function NotFound() {
  return (
    <>
      <PageHeader title="Page not found" />
      <Empty title="This page does not exist, or it is not for your role."><Link to="/">Go to your start page</Link></Empty>
    </>
  )
}
