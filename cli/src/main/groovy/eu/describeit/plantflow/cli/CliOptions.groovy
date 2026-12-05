package eu.describeit.plantflow.cli

import groovy.cli.picocli.OptionAccessor
import groovy.transform.CompileStatic

/**
 * Shared reader for the value of a matched CLI option. Every subcommand that
 * interprets options reads them through this one helper ({@code run} via
 * {@link RunOptionsParser}, {@code serve} via {@link ServeCommand}, {@code render}
 * via {@link PlantFlowCli}), so the "matched? → value or null" logic lives in
 * exactly one place.
 */
@CompileStatic
final class CliOptions {

    private CliOptions() {
    }

    /**
     * The string value of the option {@code name} when it was given on the
     * command line, or null when it was not given or was matched with a null
     * value. A flag option that carries no value yields {@code 'true'}.
     */
    static String optionValue(OptionAccessor options, String name) {
        if (!options.parseResult.hasMatchedOption(name)) {
            return null
        }
        Object value = options.parseResult.matchedOptionValue(name, null)
        return value == null ? null : value.toString()
    }
}
