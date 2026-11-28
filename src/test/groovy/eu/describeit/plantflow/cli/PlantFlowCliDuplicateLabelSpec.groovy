package eu.describeit.plantflow.cli

import eu.describeit.plantflow.support.ExternalProviderSupport
import spock.lang.Subject
import spock.lang.Unroll

import javax.tools.ToolProvider
import java.nio.file.Path

import static org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Behavioural spec for ticket #72 (spec #63, story 17; ADR-0012): when two
 * Handler Providers register the same guard or action label, the run fails
 * before anything fires with exit 1, naming the label, its kind and both
 * provider class names. Conflicting providers are compiled into temp
 * {@code --classpath} directories that are NOT on the default test classpath,
 * so no other spec is affected. Everything is driven through the primary test
 * seam {@code PlantFlowCli.execute(args, out, err)}.
 */
@Subject(PlantFlowCli)
class PlantFlowCliDuplicateLabelSpec extends CliSpecSupport {

    private static final String ACTION_PUML = '@startuml\nstart\n:shared action;\nend\n@enduml'
    private static final String GUARD_PUML = '@startuml\nstart\nif (shared guard?) then (yes)\n  :noop;\nelse (no)\n  :noop;\nendif\nend\n@enduml'
    private static final String TWO_ACTIONS_PUML = '@startuml\nstart\n:alpha action;\n:beta action;\nend\n@enduml'

    def setup() {
        // Spock 2.4 no longer ships assume* helpers; a JUnit assumption aborts the feature cleanly
        assumeTrue(ToolProvider.systemJavaCompiler != null, 'system Java compiler unavailable on this runtime')
    }

    // --- duplicate action label ---------------------------------------------------------

    @Unroll
    def 'two providers registering the same ACTION label exit 1 naming label, kind and both providers (json: #json)'() {
        given: 'two compiled providers in temp dirs off the test classpath, both registering the same action label'
        Path dirA = ExternalProviderSupport.writeChainingExternalProvider(tempDir, 'ext-a', 'AlphaProvider', null, 'alpha extra', 'shared action')
        Path dirB = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-b', 'BetaProvider', 'shared action')
        String classpath = "${dirA}${File.pathSeparator}${dirB}"
        File puml = writePuml('dup-action.puml', ACTION_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, classpath)

        then: 'the run fails before anything fires; the error names label, kind and both provider class names'
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.error.contains('shared action')
              assert doc.error.contains('action')
              assert doc.error.contains('external.AlphaProvider')
              assert doc.error.contains('external.BetaProvider')
              assert doc.label == 'shared action'
              assert doc.kind == 'action'
              assert (doc.providers as List).toSet() == ['external.AlphaProvider', 'external.BetaProvider'].toSet() },
            { assert stderr().contains("Duplicate action label 'shared action'")
              assert stderr().contains('external.AlphaProvider')
              assert stderr().contains('external.BetaProvider')
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    // --- duplicate guard label ----------------------------------------------------------

    @Unroll
    def 'two providers registering the same GUARD label exit 1 naming label, kind and both providers (json: #json)'() {
        given: 'two compiled providers in temp dirs off the test classpath, both registering the same guard label'
        Path dirA = ExternalProviderSupport.writeChainingExternalProvider(tempDir, 'ext-a', 'AlphaProvider', 'shared guard?', 'alpha noop')
        Path dirB = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-b', 'BetaProvider', 'beta noop', 'shared guard?')
        String classpath = "${dirA}${File.pathSeparator}${dirB}"
        File puml = writePuml('dup-guard.puml', GUARD_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, classpath)

        then: 'the run fails before anything fires; the error names label, kind and both provider class names'
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.error.contains('shared guard?')
              assert doc.error.contains('guard')
              assert doc.error.contains('external.AlphaProvider')
              assert doc.error.contains('external.BetaProvider')
              assert doc.label == 'shared guard?'
              assert doc.kind == 'guard'
              assert (doc.providers as List).toSet() == ['external.AlphaProvider', 'external.BetaProvider'].toSet() },
            { assert stderr().contains("Duplicate guard label 'shared guard?'")
              assert stderr().contains('external.AlphaProvider')
              assert stderr().contains('external.BetaProvider')
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    // --- conflict between a --classpath provider and a default-classpath provider --------

    @Unroll
    def 'a --classpath provider conflicting with a default provider exits 1 for an ACTION label (json: #json)'() {
        given: 'an external provider registering an action label the default RunTestHandlerProvider also registers'
        Path dirA = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-a', 'ConflictingProvider', 'Hello world')
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, dirA.toString())

        then:
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.label == 'Hello world'
              assert doc.kind == 'action'
              assert (doc.providers as List).toSet() == ['eu.describeit.plantflow.provider.RunTestHandlerProvider', 'external.ConflictingProvider'].toSet() },
            { assert stderr().contains("Duplicate action label 'Hello world'")
              assert stderr().contains('eu.describeit.plantflow.provider.RunTestHandlerProvider')
              assert stderr().contains('external.ConflictingProvider')
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    @Unroll
    def 'a --classpath provider conflicting with a default provider exits 1 for a GUARD label (json: #json)'() {
        given: 'an external provider registering a guard label the default RunTestHandlerProvider also registers'
        Path dirA = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-a', 'ConflictingGuardProvider', 'noop action', 'approved?')
        File puml = writePuml('conditional.puml', CONDITIONAL_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, dirA.toString())

        then:
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.label == 'approved?'
              assert doc.kind == 'guard'
              assert (doc.providers as List).toSet() == ['eu.describeit.plantflow.provider.RunTestHandlerProvider', 'external.ConflictingGuardProvider'].toSet() },
            { assert stderr().contains("Duplicate guard label 'approved?'")
              assert stderr().contains('eu.describeit.plantflow.provider.RunTestHandlerProvider')
              assert stderr().contains('external.ConflictingGuardProvider')
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    // --- same-provider re-registration stays a silent overwrite -------------------------

    @Unroll
    def 'one provider re-registering its OWN action label twice runs to exit 0 with no duplicate error (json: #json)'() {
        given: 'a single compiled provider that registers the same action label twice via chained register calls'
        Path dirA = ExternalProviderSupport.writeChainingExternalProvider(tempDir, 'ext-a', 'ReregisteringProvider', null, 'shared action', 'shared action')
        File puml = writePuml('self-reregister.puml', ACTION_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, dirA.toString())

        then: 'the run succeeds and no duplicate-label error is reported anywhere'
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().endTokens.size() == 1 },
            { assert stdout().contains('End Place Token(s):') })
        assert !stdout().contains('Duplicate')
        assert !stderr().contains('Duplicate')

        where:
        json << [false, true]
    }

    // --- non-overlapping providers still run ---------------------------------------------

    @Unroll
    def 'providers with non-overlapping labels run normally with exit 0 (json: #json)'() {
        given: 'two compiled providers in temp dirs, each registering a distinct action label'
        Path dirA = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-a', 'AlphaProvider', 'alpha action')
        Path dirB = ExternalProviderSupport.writeExternalProvider(tempDir, 'ext-b', 'BetaProvider', 'beta action')
        String classpath = "${dirA}${File.pathSeparator}${dirB}"
        File puml = writePuml('two-actions.puml', TWO_ACTIONS_PUML)

        when:
        int exitCode = runWithClasspath(puml, json, classpath)

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().endTokens.size() == 1 },
            { assert stdout().contains('End Place Token(s):') })

        where:
        json << [false, true]
    }
}
