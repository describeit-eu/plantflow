package eu.describeit.plantflow.cli

import spock.lang.Subject

import java.lang.reflect.Constructor

/**
 * Unit spec for {@link RunOptionsParser}: covers the seams that a behavioural
 * {@code PlantFlowCli.execute} run cannot reach — the private constructor, an
 * {@code @file} that exists but cannot be read, and an {@code @file} whose
 * read fails with an I/O error. The shared option-value reader is covered by
 * {@link CliOptionsSpec}.
 */
@Subject(RunOptionsParser)
class RunOptionsParserSpec extends CliSpecSupport {

    def 'the private constructor is invocable via reflection'() {
        when:
        Constructor<RunOptionsParser> constructor = RunOptionsParser.getDeclaredConstructor()
        constructor.accessible = true
        Object parser = constructor.newInstance()

        then:
        parser != null
    }

    def 'parseSeedToken without --token returns a fresh default Token, not null'() {
        when:
        Object token = invokeStatic(RunOptionsParser, 'parseSeedToken', (Object) null)

        then:
        token instanceof eu.describeit.plantflow.engine.Token
        (token as eu.describeit.plantflow.engine.Token).payload == [:]
    }

    def 'an @file that exists but cannot be read is a usage error (exit 2)'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)
        File secret = writePuml('secret.json', '{"seed":"yes"}')
        assert secret.setReadable(false)

        when:
        int exitCode = runCli('run', puml.path, '--token', "@${secret.path}")

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains("--token file cannot be read: '${secret.path}'")

        cleanup:
        secret?.setReadable(true)
    }

    def 'readOptionFile reports the I/O error when reading an existing readable file fails'() {
        given: 'a proc file that passes isFile/canRead but fails on read (Linux: /proc/self/mem, EIO)'
        File procMem = new File('/proc/self/mem')
        org.junit.jupiter.api.Assumptions.assumeTrue(procMem.isFile() && procMem.canRead())

        when:
        invokeStatic(RunOptionsParser, 'readOptionFile', procMem.path, CliDefinition.OPT_TOKEN)

        then:
        def e = thrown(RunOptionsParser.UsageError)
        e.message.contains("--${CliDefinition.OPT_TOKEN} file cannot be read: '${procMem.path}'")
        e.message.contains('Input/output error')
    }
}
