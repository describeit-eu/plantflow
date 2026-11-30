# ADR-0012: Handler Discovery via ServiceLoader Handler Provider

## Status

Accepted; implementation pending.

## Context

The `plantflow` command-line interface must execute Activity Diagrams, but
Guards and Action Handlers exist only as code registered in the Handler
Registry, which fails fast on unregistered labels (ADR-0006). The CLI needs a
way to obtain those handlers from outside the library.

## Decision

- Handlers are supplied by Handler Providers: implementations of
  `eu.describeit.plantflow.HandlerProvider` (`void register(HandlerRegistry)`),
  discovered with `java.util.ServiceLoader` through
  `META-INF/services/eu.describeit.plantflow.HandlerProvider`.
- The interface lives in the library package, not the CLI, so programmatic
  users can reuse it.
- Provider jars/directories are added via `--classpath` into a child class
  loader before discovery.
- All discovered providers are registered; two providers registering the same
  guard or action label is a fail-fast error naming the label and both
  providers (detected by the CLI; the library's `HandlerRegistry` overwrite
  behaviour is unchanged).
- Before firing, `run` checks every guard and action label required by the
  compiled net against the registry and reports all missing labels at once.

## Considered Options

- **Groovy handler script** (`--handlers handlers.groovy` evaluated with the
  registry bound): most direct, but untyped and evaluated at runtime.
- **Dry-run stubs** (pass-through actions, defaulted guards): no user code, but
  results do not reflect real behaviour.

## Consequences

- `HandlerProvider` is a public extension contract; changing its signature
  breaks every provider jar.
- Users must compile and package handlers to run diagrams from the CLI.
