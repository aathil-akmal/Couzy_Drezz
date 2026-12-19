<!--
Couzy Drezz pull-request template.
The checklist mirrors Architecture Plan v1.2, Section 11.6 "Definition of done for every phase".
-->

## Summary

<!-- What changed, why, and which phase / plan section it implements. Link the phase note if any. -->

- Phase / plan section:
- Demonstration (commands or screenshots):

## Definition of Done — Section 11.6

A phase is not done until all of these hold. Check every box that applies to this pull request; if
an item is not applicable, say why.

- [ ] **Migrations** are versioned, applied from an empty database, and the application starts with
      `ddl-auto=validate`.
- [ ] **New services and state transitions** have unit tests, and **new endpoints** have slice or
      integration tests — including authorisation failures (`401` / `403` / `404` as designed).
- [ ] **New frontend flows** with non-trivial logic have component tests, and loading, empty,
      error, and success states are designed.
- [ ] **No secret, credential, or personal data** appears in code, logs, error responses, or the
      frontend bundle (CI secret scan and dependency scan are green).
- [ ] **Postman collection and OpenAPI document** are updated where endpoints changed, and the
      exit-criteria demonstration runs against a **clean database**.
- [ ] **Known deviations and follow-ups** are listed explicitly in the phase review / phase notes,
      not left implicit.

## Phase gate (only when closing a phase)

- [ ] Exit criteria demonstrated on a clean database and a fresh build; demonstration recorded in
      `docs/phase-notes/`.
- [ ] CI is green (backend tests + ArchUnit + build, frontend lint/typecheck/tests/build, secret
      scan, dependency vulnerability scan).
- [ ] Deviations recorded with owner and absorbing phase.
- [ ] Phase review approved and phase tagged.

## Risk / rollback notes

<!-- Anything reviewers should know before merging. -->
