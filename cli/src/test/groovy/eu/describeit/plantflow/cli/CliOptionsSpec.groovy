package eu.describeit.plantflow.cli

import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject

import java.lang.reflect.Constructor

/**
 * Unit spec for the shared {@link CliOptions} option-value reader used by both
 * {@code run} ({@link RunOptionsParser}) and {@code serve} ({@link ServeCommand}):
 * the private constructor, a matched option that carries a value, a matched
 * flag option that carries no value, and the null cases.
 */
@Subject(CliOptions)
class CliOptionsSpec extends CliSpecSupport {

    def 'the private constructor is invocable via reflection'() {
        when:
        Constructor<CliOptions> constructor = CliOptions.getDeclaredConstructor()
        constructor.accessible = true
        Object helper = constructor.newInstance()

        then:
        helper != null
    }

    def 'optionValue returns the string value of a matched option that carries a value'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml', '--max-steps', '5')

        expect:
        CliOptions.optionValue(options, CliDefinition.OPT_MAX_STEPS) == '5'
    }

    def 'optionValue returns the stringified value of a matched flag option that carries no value'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml', '--trace')

        expect:
        CliOptions.optionValue(options, CliDefinition.OPT_TRACE) == 'true'
    }

    def 'optionValue returns null for an option that was not given'() {
        given:
        OptionAccessor options = parseArgs('run', 'flow.puml')

        expect:
        CliOptions.optionValue(options, CliDefinition.OPT_TOKEN) == null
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
        CliOptions.optionValue(options, CliDefinition.OPT_TOKEN) == null
    }

    def 'optionValue reads a serve-only option when serve was given'() {
        given:
        OptionAccessor options = parseArgs('serve', '--host', '127.0.0.2', '--port', '9000')

        expect:
        CliOptions.optionValue(options, CliDefinition.OPT_HOST) == '127.0.0.2'
        CliOptions.optionValue(options, CliDefinition.OPT_PORT) == '9000'
        CliOptions.optionValue(options, CliDefinition.OPT_TOKEN) == null
    }
}
