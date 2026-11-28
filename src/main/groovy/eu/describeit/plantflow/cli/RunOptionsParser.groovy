package eu.describeit.plantflow.cli

import com.fasterxml.jackson.core.JsonProcessingException
import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.engine.Token
import groovy.cli.picocli.OptionAccessor
import groovy.transform.CompileStatic

import java.nio.file.Paths

/**
 * Interprets the run-only options of {@code run}: {@code --token} and
 * {@code --context} (inline JSON or {@code @file}, parsed through the
 * {@link Marshaller}), {@code --max-steps} and {@code --trace}. Malformed
 * input raises a {@link UsageError} (exit 2). {@code --classpath} is accepted
 * by the CLI's applicability registry but inert here (its behaviour belongs to
 * a later ticket of spec #63).
 */
@CompileStatic
final class RunOptionsParser {

    private static final String AT_PREFIX = '@'
    private static final String DIGITS_ONLY = /\d+/

    private RunOptionsParser() {
    }

    static Params parse(OptionAccessor options) {
        Params params = new Params()
        params.seedToken = parseSeedToken(optionValue(options, CliDefinition.OPT_TOKEN))
        params.context = parseContext(optionValue(options, CliDefinition.OPT_CONTEXT))
        params.maxSteps = parseMaxSteps(optionValue(options, CliDefinition.OPT_MAX_STEPS))
        params.trace = options.parseResult.hasMatchedOption(CliDefinition.OPT_TRACE)
        return params
    }

    private static String optionValue(OptionAccessor options, String name) {
        if (!options.parseResult.hasMatchedOption(name)) {
            return null
        }
        Object value = options.parseResult.matchedOptionValue(name, null)
        return value == null ? null : value.toString()
    }

    private static Token parseSeedToken(String raw) {
        if (raw == null) {
            return Token.of()
        }
        Object parsed = parseJsonOption(raw, CliDefinition.OPT_TOKEN)
        if (!(parsed instanceof Map)) {
            throw new UsageError("--${CliDefinition.OPT_TOKEN} must be a JSON object")
        }
        return Token.of(asStringMap(parsed))
    }

    private static ExecutionContext parseContext(String raw) {
        if (raw == null) {
            return new ExecutionContext()
        }
        Object parsed = parseJsonOption(raw, CliDefinition.OPT_CONTEXT)
        if (!(parsed instanceof Map)) {
            throw new UsageError("--${CliDefinition.OPT_CONTEXT} must be a JSON object")
        }
        return new ExecutionContext(asStringMap(parsed))
    }

    private static long parseMaxSteps(String raw) {
        if (raw == null) {
            return RunCommand.DEFAULT_MAX_STEPS
        }
        String trimmed = raw.trim()
        if (trimmed ==~ DIGITS_ONLY) {
            try {
                long value = Long.parseLong(trimmed)
                if (value > 0) {
                    return value
                }
            } catch (NumberFormatException ignored) {
                // digits beyond the long range: fall through to the usage error
            }
        }
        throw new UsageError("--${CliDefinition.OPT_MAX_STEPS} must be a positive integer, got '${raw}'")
    }

    /** Parses an inline JSON value or an {@code @file} reference through the {@link Marshaller}. */
    private static Object parseJsonOption(String raw, String optionName) {
        String json = raw.startsWith(AT_PREFIX) ? readOptionFile(raw.substring(1), optionName) : raw
        try {
            return Marshaller.fromJson(json, Object)
        } catch (JsonProcessingException e) {
            throw new UsageError("Malformed --${optionName} JSON: ${e.message ?: e.class.simpleName}")
        }
    }

    private static String readOptionFile(String path, String optionName) {
        File file = Paths.get(path).toFile()
        if (!file.isFile() || !file.canRead()) {
            throw new UsageError("--${optionName} file cannot be read: '${path}'")
        }
        try {
            return file.getText('UTF-8')
        } catch (IOException e) {
            throw new UsageError("--${optionName} file cannot be read: '${path}' (${ValidateCommand.ioErrorMessage(e)})")
        }
    }

    @SuppressWarnings('unchecked')
    private static Map<String, Object> asStringMap(Object parsed) {
        return (Map<String, Object>) parsed
    }

    /** A usage error (exit 2) raised while interpreting the run-only options. */
    @CompileStatic
    static class UsageError extends RuntimeException {
        UsageError(String message) {
            super(message)
        }
    }

    /** The interpreted run-only options plus the populated registry. */
    @CompileStatic
    static class Params {
        HandlerRegistry registry = new HandlerRegistry()
        Token seedToken = Token.of()
        ExecutionContext context = new ExecutionContext()
        long maxSteps = RunCommand.DEFAULT_MAX_STEPS
        boolean trace = false
    }
}
