import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { logout } from '../api/client.js'
import { useUser } from '../auth/session.js'
import { label } from '../lib/format.js'
import { useAction } from '../lib/useAction.js'
import { useApi } from '../lib/useApi.js'
import { NOTIFICATIONS_READ } from '../lib/events.js'
import { Icon } from './Icon.jsx'
import { ErrorNote } from './ui.jsx'

const NOTIFICATION_CHECK_MS = 30_000

export function Layout({ pages }) {
  const user = useUser()
  const { pathname } = useLocation()
  const [openOn, setOpenOn] = useState(null) // the phone menu belongs to one page, so navigating closes it
  const menuOpen = openOn === pathname
  const signOut = useAction(logout)

  return (
    <div className="shell">
      <a className="skip-link" href="#content">Skip to content</a>
      <aside className={menuOpen ? 'sidebar open' : 'sidebar'}>
        <div className="brand"><img src="/favicon.svg" alt="" />FinEdge</div>
        <nav id="menu" aria-label="Main menu">
          {pages.filter((page) => page.menu).map((page) => (
            <NavLink key={page.path} to={page.path} end={page.path === '/'} onClick={() => setOpenOn(null)}>
              <Icon name={page.icon} />{page.menu}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-user">
          <div className="ellipsis" title={user.email}>{user.email}</div>
          <div className="role">{label(user.roles[0])}</div>
          <button type="button" onClick={signOut.run} disabled={signOut.busy}><Icon name="logout" />Log out</button>
        </div>
      </aside>
      {menuOpen && <button type="button" className="backdrop" aria-label="Close menu" onClick={() => setOpenOn(null)} />}

      <div className="main">
        <div className="topbar">
          <button
            type="button" className="icon-button menu-button" aria-label="Menu" aria-controls="menu"
            aria-expanded={menuOpen} onClick={() => setOpenOn(menuOpen ? null : pathname)}
          >
            <Icon name="menu" />
          </button>
          <span className="simulation">Simulation. No real money.</span>
          <NotificationBell key={pathname} />
        </div>
        <main id="content" tabIndex={-1}>
          {signOut.error && <ErrorNote>{signOut.error.message}</ErrorNote>}
          <Outlet />
        </main>
      </div>
    </div>
  )
}

/** Notifications come from Kafka a moment after the action, so ask again now and then. */
function NotificationBell() {
  const { data, reload } = useApi('/notifications/unread-count')
  useEffect(() => {
    const timer = setInterval(() => {
      if (!document.hidden) reload()
    }, NOTIFICATION_CHECK_MS)
    window.addEventListener(NOTIFICATIONS_READ, reload)
    return () => {
      clearInterval(timer)
      window.removeEventListener(NOTIFICATIONS_READ, reload)
    }
  }, [reload])
  const unread = data?.unread ?? 0
  return (
    <NavLink to="/notifications" className="icon-button bell" aria-label={`Notifications, ${unread} unread`}>
      <Icon name="bell" />
      {unread > 0 && <span className="count" aria-hidden="true">{unread > 99 ? '99+' : unread}</span>}
    </NavLink>
  )
}
