---
name: delete-comment
description: "Audit every code comment in a codebase (or a section of it), categorise each as Tautology, Excuse, Stale, or Decision Record, and act on it: delete tautologies and stale comments, delete excuses and file an issue for the hacky implementation, move decision records into an ADR or AGENTS.md. Then enforce the ban with a ratchet lint rule and re-baseline. Use when the user wants to remove comments, ban comments in a codebase, or run the comment audit again."
---

Comment audit and ban for a codebase (or a section of it). Run it end to end:
audit, act, enforce, report.

## 1. Find every comment

Enumerate all source files of the target scope and extract every comment:
line comments (`//`, `#`), block comments (`/* … */`, `"""…"""`), and inline
trailing comments. Be string-aware: `//` inside a string or template literal
(e.g. a URL) is not a comment, and `/// <reference … />`-style directives are
directives, not comments. Do not count comments in generated files,
lockfiles, or vendored code — exclude them from the scope up front.

## 2. Categorise each comment

- **Tautology**: restates what the code already says. Delete.
- **Stale**: references code, tickets, or implementation details that no
  longer exist or changed. Delete.
- **Excuse**: rationalises a hacky implementation ("works for now", "temporary
  workaround"). Delete the comment AND file an issue in the tracker to fix the
  underlying implementation.
- **Decision Record**: captures a non-obvious decision (why, not what). Move
  it into an ADR (`docs/adr/`, next number in the global sequence) or the
  relevant `AGENTS.md`; then delete it from the code.

When in doubt, prefer Tautology: names and types should carry the meaning.

## 3. Act

Apply the action per category. Keep the diff mechanical: remove the comment,
tidy the whitespace it left behind, change no code. Run the test suite
afterwards.

## 4. Enforce with a ratchet lint rule

Comments are banned in the audited scope, but not every comment may be gone
in one pass, so ratchet:

1. Add a lint check that counts comment lines per file and compares against a
   committed baseline file (one allowed count per path; missing entry = 0).
   Any file over its baseline fails the build. Prefer a zero-new-dependency
   script over adding a linter dependency.
2. Wire it into the project's `check`/CI.
3. Baseline the current counts (`--update` flag). The ratchet only tightens:
   lower baseline entries only when comments were actually deleted.

## 5. Report

Report: the per-category counts, which decision records moved where, which
issues were filed for excuses, and the estimated lines of code shed (count
comment-only lines removed; inline trailing comments remove tokens, not
lines). State the new total comment count vs. the old one.
