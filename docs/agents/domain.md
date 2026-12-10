# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

## Before exploring, read these

This repo is **multi-context**: one context per Gradle subproject.

- **`GLOSSARY-MAP.md`** at the repo root: it points at one `GLOSSARY.md` per context (`core/GLOSSARY.md`, `cli/GLOSSARY.md`, `restapi/GLOSSARY.md`, `ui/GLOSSARY.md`). Read each one relevant to the topic.
- **`docs/adr/`** at the root holds system-wide ADRs (decisions spanning subprojects). Also read `<subproject>/docs/adr/` (e.g. `core/docs/adr/`) for context-scoped decisions that touch the area you're about to work in.
- ADR numbering is **one global sequence** across all ADR folders (e.g. `ADR-0013` is unique repo-wide): scan every `docs/adr/` folder for the highest number before adding one.

If any of these files don't exist, **proceed silently**. Don't flag their absence; don't suggest creating them upfront. The `/domain-modeling` skill (reached via `/grill-with-docs` and `/improve-codebase-architecture`) creates them lazily when terms or decisions actually get resolved.

## File structure

This repo (multi-context, signalled by `GLOSSARY-MAP.md` at the root):

```
/
├── GLOSSARY-MAP.md
├── docs/adr/                          ← system-wide decisions (e.g. 0013)
├── core/
│   ├── GLOSSARY.md
│   └── docs/adr/                      ← engine decisions (0001–0012)
├── cli/
│   └── GLOSSARY.md                    ← docs/adr/ created with its first ADR
├── restapi/
│   └── GLOSSARY.md                    ← docs/adr/ created with its first ADR
└── ui/
    └── GLOSSARY.md                    ← docs/adr/ created with its first ADR
```

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in the relevant context's `GLOSSARY.md`. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal: either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/domain-modeling`).

## Flag ADR conflicts

If your output contradicts an existing ADR, surface it explicitly rather than silently overriding:

> _Contradicts ADR-0007 (event-sourced orders), but worth reopening because…_
