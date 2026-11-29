---
name: git-squash-workflow
description: >-
  Use when initializing branches, committing work, reviewing changes before
  merge, or merging completed work into master.
---

# Git Branch & Squash-Merge Workflow

Protects `master` as a clean, always-green branch containing concise, squashed feature/fix commits.

## Non-Negotiable Rules

1. **Never work or commit directly on `master`.**
2. **Always ask explicit user confirmation before merging to `master`.**
3. **Always squash when merging to `master`** (`git merge --squash`).

## Procedure

1. **Start Work on a Branch**
   * Create a descriptive branch from up-to-date `master`:
     * `feat/<short-name>`
     * `fix/<short-name>`
     * `docs/<short-name>`
     * `chore/<short-name>`
2. **Pre-Merge Gate**
   * Verify `role-tester` checks pass (`./gradlew test`, `./gradlew :app:assembleDebug`).
   * Verify KDoc/README updates and [docs/decisions.md](../../../docs/decisions.md) reflect any new decisions.
   * Run `git status` and review `git diff master...HEAD` for accidental files (e.g., downloaded test models or `local.properties` if gitignored).
3. **Request Confirmation**
   * Summarize the branch changes, test results, and proposed squash commit message, and ask the user for explicit approval to merge into `master`.
4. **Squash Merge & Clean Up (Only After Approval)**
   * `git checkout master`
   * `git merge --squash <branch>`
   * `git commit -m "<concise conventional commit message>"`
   * Confirm with user before pushing to `origin/master` if remote push is desired, and delete the merged local branch (`git branch -D <branch>`).
