package eu.describeit.plantflow.cli

import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject

import java.lang.reflect.Constructor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Unit spec for {@link RunOptionsParser}: covers the seams that a behavioural
 * {@code PlantFlowCli.execute} run cannot reach — the private constructor, a
 * matched flag option that carries no value, an {@code @file} that exists but
 * cannot be read, and an {@code @file} whose read fails with an I/O error.
 */
@Subject(RunOptionsParser)
class RunOptionsParserSpec extends CliSpecSupport {

    private static final String VALID_PUML = '@startuml\nstart\n:Hello world;\nend\n@enduml'

    def 'the private constructor is invocable via reflection'() {
        when:
        Constructor<RunOptionsParser> constructor = RunOptionsParser.getDeclaredConstructor()
        constructor.accessible = true
        Object parser = constructor.newInstance()

        then:
        parser != null
    }

    def 'optionValue returns the string value of a matched option that carries a value'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml', '--max-steps', '5')

        expect:
        invokeParser('optionValue', options, CliDefinition.OPT_MAX_STEPS) == '5'
    }

    def 'optionValue returns the stringified value of a matched flag option that carries no value'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml', '--trace')

        expect:
        invokeParser('optionValue', options, CliDefinition.OPT_TRACE) == 'true'
    }

    def 'optionValue returns null for an option that was not given'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml')

        expect:
        invokeParser('optionValue', options, CliDefinition.OPT_TOKEN) == null
    }

    def 'optionValue returns null for a matched option whose value is null'() {
        given: 'a matched --token whose value is null (no real parse produces this)'
        def parseResult = Stub(picocli.CommandLine.ParseResult) {
            hasMatchedOption(CliDefinition.OPT_TOKEN) >> true
            matchedOptionValue(CliDefinition.OPT_TOKEN, null) >> null
        }
        OptionAccessor options = Stub(OptionAccessor) {
            getParseResult() >> parseResult
        }

        expect:
        invokeParser('optionValue', options, CliDefinition.OPT_TOKEN) == null
    }

    def 'parseSeedToken without --token returns a fresh default Token, not null'() {
        when:
        Object token = invokeParser('parseSeedToken', (Object) null)

        then:
        token instanceof eu.describeit.plantflow.engine.Token
        (token as eu.describeit.plantflow.engine.Token).payload == [:]
    }

    def 'an @file that exists but cannot be read is a usage error (exit 2)'() {
        given:
        File puml = writePuml('sequential.puml', VALID_PUML)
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
        invokeParser('readOptionFile', procMem.path, CliDefinition.OPT_TOKEN)

        then:
        def e = thrown(RunOptionsParser.UsageError)
        e.message.contains("--${CliDefinition.OPT_TOKEN} file cannot be read: '${procMem.path}'")
        e.message.contains('Input/output error')
    }

    // --- helpers ---------------------------------------------------------------------------

    private static OptionAccessor parseArgs(String... args) {
        new CliDefinition().newCli(System.err).parse(args as String[])
    }

    /** Invokes a private static method of {@link RunOptionsParser} via reflection, unwrapping the cause. */
    private static Object invokeParser(String name, Object... args) {
        Method method = RunOptionsParser.getDeclaredMethods().find { Method m -> m.name == name && m.parameterCount == args.length }
        assert method != null: "no private static method '${name}' with ${args.length} parameters on RunOptionsParser"
        method.accessible = true
        try {
            return method.invoke(null, args as Object[])
        } catch (InvocationTargetException e) {
            throw e.cause
        }
    }
}
