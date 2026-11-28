# plantflow

## Command line tool

`./gradlew installDist` generates a `plantflow` launcher in
`build/install/plantflow/bin`:

```bash
plantflow validate flow.puml        # validate an Activity Diagram
plantflow validate flow.puml --json # machine-readable JSON output
plantflow run flow.puml --classpath providers.jar:libs # discover Handler Providers off the launcher classpath
plantflow --help                    # usage: subcommands and options
plantflow --version                 # PlantFlow version
```

Exit codes: `0` = success, `1` = invalid diagram or unreadable file,
`2` = usage error (unknown subcommand, missing argument, inapplicable option).
