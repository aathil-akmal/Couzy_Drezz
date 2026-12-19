# Contributing

A solo-maintained project, but every phase follows the same review discipline: work happens on a
feature branch, reaches `main` only through a pull request with green checks, and a phase closes
only when the Section 11.6 definition of done and the phase exit criteria are demonstrated.

## Workflow

1. Branch from `main` using `feature/<phase>-<short-name>` (for example
   `feature/phase-0-foundations` or `feature/phase-1-identity`).
2. Keep commits logical and scoped. Never commit `.env`, credentials, tokens, real customer data,
   or generated build output (`target/`, `dist/`, `node_modules/`).
3. Before opening the pull request, run the same checks as CI (see `README.md`) and fill in the
   pull-request template, including any deviation.
4. Merge only when every required check is green. Do not bypass the checks for convenience; fix
   the branch or move the work explicitly to the phase that will absorb it.
5. At a phase gate: demonstrate the exit criteria on a clean database and a fresh build, record
   the evidence, get approval, then tag the phase.

## Branch protection on `main` (apply manually after the first push)

Branch protection is a GitHub repository setting and cannot be committed. After creating the
remote repository and pushing `main`, open **Settings → Rules / Branches** and protect `main`:

- [ ] Require a pull request before merging (solo project: required approvals can stay at 0, or
      enable "Do not allow bypassing" with yourself as the only reviewer).
- [ ] Require status checks to pass before merging, and mark these checks as required:
  - `Backend (tests, ArchUnit, build)`
  - `Frontend (lint, typecheck, tests, build)`
  - `Security (secret and dependency scans)`
- [ ] Require branches to be up to date before merging (or enable "Require merge queue" if used).
- [ ] Require linear history (optional, matches the logical-commit workflow).
- [ ] Block force pushes and deletions of `main`.
- [ ] Apply the rule to administrators as well, so the checks cannot be bypassed accidentally.

## Secrets and scanning

- Copy `.env.example` to `.env` locally; `.env` is git-ignored. CI runs a Gitleaks secret scan on
  every push and pull request and a Trivy dependency vulnerability scan (fails on HIGH/CRITICAL
  fixable findings).
- If a secret is ever committed by accident, treat it as compromised: rotate it first, then
  rewrite history; deleting the commit is not enough.

## Definition of done

Every pull request completes the checklist in
[`.github/pull_request_template.md`](.github/pull_request_template.md), which mirrors Section
11.6 of the architecture plan.
