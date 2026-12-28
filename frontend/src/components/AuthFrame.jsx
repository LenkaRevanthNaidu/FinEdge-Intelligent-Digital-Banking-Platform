export function AuthFrame({ title, children }) {
  return (
    <main className="auth">
      <title>{`${title} · FinEdge`}</title>
      <section className="auth-story">
        <div className="brand"><img src="/favicon.svg" alt="" />FinEdge</div>
        <p className="auth-line">Accounts, transfers and loans in one place.</p>
        <p>A simulated bank built as a portfolio project. It never touches real money, so use invented details only.</p>
      </section>
      <section className="auth-form stack"><h1>{title}</h1>{children}</section>
    </main>
  )
}
