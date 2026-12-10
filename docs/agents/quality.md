# Quality Tools: CodeNarc, JaCoCo, and Pitest

Code quality enforcement based on Gradle plugins: static analysis, test coverage, and mutation testing.

The repository is split into the `core` (library), `restapi` (Render Server library), and `cli` (application) JVM subprojects; each tool runs
per subproject, scoped to that subproject's own code and tests. All commands below are subproject-qualified
(e.g. `:core:`, `:cli:`, `:restapi:`) and run from the repository root.

## CodeNarc (Static Analysis)

**Purpose**: Enforce Groovy coding standards and detect code smells via static analysis.

**Leading word**: **strict** — analysis fails the build on any violation.

### Configuration

- **Gradle plugin**: `codenarc`
- **Tool version**: 4.0.0, console report format
- **Main ruleset**: `config/codenarc/rules.groovy`
- **Test ruleset**: `config/codenarc/test-rules.groovy` (currently empty)
- **Fail build on violations**: Yes (`isIgnoreFailures = false`)
- **Max priority 1 violations**: 0 (`maxPriority1Violations = 0`)

Configured centrally in the root `build.gradle.kts` for `:core` and `:cli`.

### Tasks

- `:core:codenarcMain` / `:cli:codenarcMain` - Run CodeNarc analysis for main classes
- `:core:codenarcTest` / `:cli:codenarcTest` - Run CodeNarc analysis for test classes

### Invocation

```bash
./gradlew :core:codenarcMain :cli:codenarcMain :restapi:codenarcMain
./gradlew :core:codenarcTest :cli:codenarcTest :restapi:codenarcTest
./gradlew check  # Includes CodeNarc verification for all JVM subprojects
```

## JaCoCo (Test Coverage)

**Purpose**: Measure and report test coverage for Groovy code.

**Leading word**: **coverage** — track what percentage of code is exercised by tests.

### Configuration

- **Gradle Plugin**: `jacoco`
- **Report formats**: XML, HTML
- **Integration**: `test` is finalized by `jacocoTestReport`, which is finalized by
  `jacocoTestReportToCobertura` (the Cobertura conversion consumes JaCoCo's generated XML report)

### Tasks

- `:core:jacocoTestReport` / `:cli:jacocoTestReport` - Generates code coverage report for the test task
- `:core:jacocoTestCoverageVerification` / `:cli:jacocoTestCoverageVerification` - Verifies code coverage metrics based on specified rules
- `:core:jacocoTestReportToCobertura` / `:cli:jacocoTestReportToCobertura` - Converts JaCoCo XML report to Cobertura format

### Reports (per subproject)

- **HTML**: `<subproject>/build/reports/jacoco/test/html/`
- **XML**: `<subproject>/build/reports/jacoco/test/jacocoTestReport.xml`
- **Cobertura**: `<subproject>/build/reports/jacoco/test/cobertura-jacocoTestReport.xml`

### Invocation

```bash
./gradlew test  # Automatically runs :core:jacocoTestReport and :cli:jacocoTestReport
./gradlew :core:jacocoTestReport :cli:jacocoTestReport
./gradlew :core:jacocoTestReportToCobertura :cli:jacocoTestReportToCobertura
```

## Pitest (Mutation Testing)

**Purpose**: Evaluate test suite quality by introducing mutations and checking if tests catch them.

**Leading word**: **mutations** — measure how many artificial bugs the tests detect.

### Configuration

- **Plugin**: `info.solidsoft.pitest`
- **JUnit 5 plugin**: 1.2.3
- **Target classes/tests**: `eu.describeit.plantflow.*`
- **Threads**: available processors, at least 2
- **Features**: `-FGROOVY` (covers Groovy)
- **Output formats**: XML, HTML
- **Timestamped reports**: Disabled

Configured centrally in the root `build.gradle.kts` through Groovy
bean-property interop, so the root script does not need the PIT plugin's
classes on its compile classpath. In `:cli`, `main` is in `excludedMethods`:
it only delegates to `execute()` and calls `System.exit`, which cannot be
intercepted in-process on JDK 25 (SecurityManager is permanently disabled) —
that path is covered by the forked-JVM test in `PlantFlowCliSpec`.

### Tasks

- `:core:pitest` / `:cli:pitest` - Run PIT analysis for Java classes (also covers Groovy via `-FGROOVY`)

### Reports (per subproject)

- **XML**: `<subproject>/build/reports/pitest/`
- **HTML**: `<subproject>/build/reports/pitest/`

### Invocation

```bash
./gradlew :core:pitest :cli:pitest
```

## Combined Quality Checks

All quality tools run together:

```bash
./gradlew check  # Runs CodeNarc for both subprojects
./gradlew test  # Runs tests + JaCoCo report for both subprojects
./gradlew :core:pitest :cli:pitest  # Runs mutation testing for both subprojects
```

For full quality gate:

```bash
./gradlew check test :core:pitest :cli:pitest
```

## When to Run

- **CodeNarc**: Run on every commit; enforced in CI
- **JaCoCo**: Run on every test execution; reports generated automatically
- **Pitest**: Run before major releases or when test coverage changes significantly
