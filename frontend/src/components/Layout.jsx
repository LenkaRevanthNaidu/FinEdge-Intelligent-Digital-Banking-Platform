import { Fragment, useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { logout } from '../api/client.js'
import { useUser } from '../auth/session.js'
import { label } from '../lib/format.js'
import { useAction } from '../lib/useAction.js'
import { useApi } from '../lib/useApi.js'
import { NOTIFICATIONS_READ } from '../lib/events.js'
import { ChatProvider } from '../chat/ChatProvider.jsx'
import { ChatWidget } from '../chat/ChatWidget.jsx'
import { Icon } from './Icon.jsx'
import { Footer } from './Footer.jsx'
import { ErrorNote } from './ui.jsx'

const NOTIFICATION_CHECK_MS = 30_000
const ASSISTANT_PATH = '/assistant'

export function Layout({ pages }) {
  const user = useUser()
  const { pathname } = useLocation()
  const [openOn, setOpenOn] = useState(null) // the phone menu belongs to one page, so navigating closes it
  const menuOpen = openOn === pathname
  const signOut = useAction(logout)
  const role = user.roles[0]
  const menu = pages.filter((page) => page.menu)

  const shell = (
    <div className="shell">
      <a className="skip-link" href="#content">Skip to content</a>
      <header className="masthead">
        <button
          type="button" className="icon-button menu-button" aria-label="Menu" aria-controls="menu"
          aria-expanded={menuOpen} onClick={() => setOpenOn(menuOpen ? null : pathname)}
        >
          <Icon name="menu" />
        </button>
        <div className="brand"><img src="/favicon.svg" alt="" />FinEdge</div>
        <span className="channel">{role === 'CUSTOMER' ? 'Internet banking' : 'Staff banking'}</span>
        <span className="simulation">Simulation. No real money.</span>
        <NotificationBell key={pathname} />
        <div className="who">
          <span className="avatar" aria-hidden="true">{user.email[0].toUpperCase()}</span>
          <div className="who-text">
            <div className="ellipsis" title={user.email}>{user.email}</div>
            <div className="role">{label(role)}</div>
          </div>
        </div>
        <button type="button" className="log-out" aria-label="Log out" onClick={signOut.run} disabled={signOut.busy}>
          <Icon name="logout" /><span>Log out</span>
        </button>
      </header>

      <aside className={menuOpen ? 'sidebar open' : 'sidebar'}>
        <nav id="menu" aria-label="Main menu">
          {menu.map((page, index) => (
            <Fragment key={page.path}>
              {page.group && page.group !== menu[index - 1]?.group && <div className="menu-group">{page.group}</div>}
              <NavLink to={page.path} end={page.path === '/'} onClick={() => setOpenOn(null)}>
                <Icon name={page.icon} />{page.menu}
              </NavLink>
            </Fragment>
          ))}
        </nav>
      </aside>
      {menuOpen && <button type="button" className="backdrop" aria-label="Close menu" onClick={() => setOpenOn(null)} />}

      <div className="main">
        <main id="content" tabIndex={-1}>
          {signOut.error && <ErrorNote>{signOut.error.message}</ErrorNote>}
          <Outlet />
        </main>
        <Footer />
      </div>
      {role === 'CUSTOMER' && pathname !== ASSISTANT_PATH && <ChatWidget />}
    </div>
  )
  // The chat lives here and not in a page, so it stays open when the page changes.
  return role === 'CUSTOMER' ? <ChatProvider>{shell}</ChatProvider> : shell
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
