import { Footer } from './Footer.jsx'
import { Icon } from './Icon.jsx'

export function AuthFrame({ title, children }) {
  return (
    <div className="auth">
      <title>{`${title} · FinEdge`}</title>
      <header className="masthead">
        <div className="brand"><img src="/favicon.svg" alt="" />FinEdge</div>
        <span className="channel">Internet banking</span>
        <span className="simulation">Simulation. No real money.</span>
      </header>
      <main className="auth-body">
        <section className="auth-story">
          <p className="auth-line">Accounts, transfers and loans in one place.</p>
          <div className="auth-safety">
            <h2><Icon name="lock" />Stay safe online</h2>
            <ul>
              <li>Nobody from FinEdge will ask for your password.</li>
              <li>Use invented details only, never a real identity number.</li>
              <li>Log out when you finish on a shared computer.</li>
            </ul>
          </div>
        </section>
        <section className="card auth-form stack"><h1>{title}</h1>{children}</section>
      </main>
      <Footer />
    </div>
  )
}
