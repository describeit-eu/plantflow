package eu.describeit.plantflow.cli

import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject
import spock.lang.Unroll

import java.lang.reflect.Constructor

/**
 * Unit spec for the shared {@link CliOptions} option-value reader used by
 * {@code run} ({@link RunOptionsParser}), {@code serve} ({@link ServeCommand}) and
 * {@code render} ({@link PlantFlowCli}):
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

    @Unroll
    def 'optionValue for args #args on --#option returns #expected'() {
        given:
        OptionAccessor options = parseArgs(args as String[])

        expect:
        CliOptions.optionValue(options, option) == expected

        where:
        args                                               | option                      | expected
        ['run', 'flow.puml', '--max-steps', '5']           | CliDefinition.OPT_MAX_STEPS | '5'
        ['run', 'flow.puml', '--trace']                    | CliDefinition.OPT_TRACE     | 'true'
        ['run', 'flow.puml']                               | CliDefinition.OPT_TOKEN     | null
        ['serve', '--host', '127.0.0.2', '--port', '9000'] | CliDefinition.OPT_HOST      | '127.0.0.2'
        ['serve', '--host', '127.0.0.2', '--port', '9000'] | CliDefinition.OPT_PORT      | '9000'
        ['serve', '--host', '127.0.0.2', '--port', '9000'] | CliDefinition.OPT_TOKEN     | null
        ['render', 'flow.puml', '--kind', 'petrinet']      | CliDefinition.OPT_KIND      | 'petrinet'
        ['render', 'flow.puml']                            | CliDefinition.OPT_KIND      | null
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
}
