/** Placeholder screen for routes whose story has not been built yet. */
export function Placeholder({ title, story }: { title: string; story?: string }) {
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">{title}</h1>
        <p className="page-sub">Coming soon{story ? ` (${story})` : ''}.</p>
      </div>
      <div className="card text-sm text-muted">This screen has not been built yet.</div>
    </section>
  )
}
