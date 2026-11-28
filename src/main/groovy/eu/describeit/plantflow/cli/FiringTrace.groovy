package eu.describeit.plantflow.cli

import eu.describeit.plantflow.engine.Marking
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Token
import eu.describeit.plantflow.engine.Transition
import groovy.transform.CompileStatic

/**
 * Records the Firings of a {@code run --trace} execution. {@code PlantFlow.step()}
 * does not report which Transition it fired, so the CLI pre-scans the enabled
 * Transitions with the same selection as {@code step()} (first enabled in net
 * order) and diffs the Marking around the step: the Tokens that disappeared are
 * the consumed Tokens, the Tokens that appeared are the produced Tokens.
 *
 * <p>Each Firing is recorded as {@code {transition, consumed, produced}} with the
 * Tokens as documents ({@code id}, {@code timestamp}, {@code payload}); the text
 * printer renders the same records as lines.
 */
@CompileStatic
class FiringTrace {

    private static final String NONE = '(none)'

    /**
     * Records one Firing: the label of the fired Transition plus the consumed
     * and produced Tokens, diffed per Place between the Markings before and
     * after the step. Token identity (not equality) drives the diff, so equal
     * payloads on distinct Tokens are still told apart.
     */
    static Map<String, Object> record(Transition transition, Marking before, Marking after, List<Place> places) {
        List<Map<String, Object>> consumed = []
        List<Map<String, Object>> produced = []
        for (Place place : places) {
            List<Token> beforeTokens = before.getTokens(place)
            List<Token> afterTokens = after.getTokens(place)
            removedTokens(beforeTokens, afterTokens).each { Token token -> consumed.add(tokenDoc(token)) }
            removedTokens(afterTokens, beforeTokens).each { Token token -> produced.add(tokenDoc(token)) }
        }
        return [transition: transition.label, consumed: consumed, produced: produced]
    }

    /** The JSON/text document of one Token, the same shape as the End Place Tokens. */
    static Map<String, Object> tokenDoc(Token token) {
        return [id: token.id, timestamp: token.timestamp?.toString(), payload: token.payload]
    }

    /** Prints the recorded Firings in execution order, one block per Firing. */
    static void printText(List<Map<String, Object>> firings, PrintStream out) {
        out.println('Firings:')
        int number = 1
        for (Map<String, Object> firing : firings) {
            out.println("  [${number++}] ${firing.transition}")
            printTokenLines('consumed', firing.consumed as List<Map<String, Object>>, out)
            printTokenLines('produced', firing.produced as List<Map<String, Object>>, out)
        }
    }

    private static void printTokenLines(String role, List<Map<String, Object>> tokens, PrintStream out) {
        if (tokens.isEmpty()) {
            out.println("      ${role}: ${NONE}")
            return
        }
        out.println("      ${role}:")
        for (Map<String, Object> token : tokens) {
            out.println("        - id: ${token.id}")
            out.println("          timestamp: ${token.timestamp}")
            out.println("          payload: ${token.payload}")
        }
    }

    /** The Tokens of {@code before} that are no longer present (by identity) in {@code after}. */
    private static List<Token> removedTokens(List<Token> before, List<Token> after) {
        List<Token> remaining = new ArrayList<Token>(after)
        List<Token> removed = []
        for (Token token : before) {
            int index = identityIndexOf(remaining, token)
            if (index >= 0) {
                remaining.remove(index)
            } else {
                removed.add(token)
            }
        }
        return removed
    }

    private static int identityIndexOf(List<Token> tokens, Token target) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).is(target)) {
                return i
            }
        }
        return -1
    }
}
