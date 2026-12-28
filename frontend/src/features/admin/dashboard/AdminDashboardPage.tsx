export function AdminDashboardPage() {
  return (
    <section aria-labelledby="admin-heading" className="flex flex-col gap-4">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Administration
        </p>
        <h1
          id="admin-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Admin workspace
        </h1>
      </div>
      <div className="rounded-soft border border-line bg-white/85 px-5 py-6 shadow-sm">
        <p className="text-sm leading-relaxed text-ink-muted">
          Use the navigation to manage the catalogue, colours and sizes,
          inventory and the read-only order queue. Shipping, delivery and
          administrative cancellation actions arrive in Phase 4. Access is
          restricted to accounts with the ADMIN role.
        </p>
      </div>
    </section>
  );
}

export default AdminDashboardPage;
