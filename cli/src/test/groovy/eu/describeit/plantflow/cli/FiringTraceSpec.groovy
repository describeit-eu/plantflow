package eu.describeit.plantflow.cli

import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Token
import eu.describeit.plantflow.engine.Transition
import spock.lang.Subject

/**
 * Unit spec for {@link FiringTrace}: the CLI diagrams keep at most one Token
 * per Place at a time, so the multi-Token identity diff of {@code record()}
 * (a consumed Token that is not the first remaining Token, and a produced
 * Token scanned against several existing Tokens) is only exercisable by
 * calling {@code record()} directly with crafted Markings.
 */
@Subject(FiringTrace)
class FiringTraceSpec extends CliSpecSupport {

    def 'record diffs Tokens by identity when a Place holds several Tokens'() {
        given:
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token kept = Token.of([kept: true])
        Token consumed = Token.of([consumed: true])
        Token produced = Token.of([produced: true])

        when:
        Map<String, Object> firing = FiringTrace.record(transition,
            markingWith(place, kept, consumed), markingWith(place, produced, kept), [place])

        then: 'the Token found only after scanning past another Token is still matched by identity'
        firing.transition == 't0'
        assertConsumedIds(firing, [consumed.id])
        assertProducedIds(firing, [produced.id])
        (firing.consumed as List<Map<String, Object>>)[0].payload == [consumed: true]
    }

    def 'record reports every Token of a Place as consumed when the Place is emptied'() {
        given:
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token first = Token.of()
        Token second = Token.of()

        when:
        Map<String, Object> firing = FiringTrace.record(transition,
            markingWith(place, first, second), markingWith(place), [place])

        then: 'both Tokens are consumed, each scanned against the shrinking remainder'
        assertConsumedIds(firing, [first.id, second.id])
        assertProducedIds(firing, [])
    }

    def 'record tells distinct Tokens with equal payloads apart by identity'() {
        given: 'two distinct Token instances with equal payloads; only the first survives the step'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token kept = Token.of([a: 1])
        Token dropped = Token.of([a: 1])

        when:
        Map<String, Object> firing = FiringTrace.record(transition,
            markingWith(place, kept, dropped), markingWith(place, kept), [place])

        then: 'only the dropped Token instance is consumed, not the equal-payload survivor'
        assertConsumedIds(firing, [dropped.id])
        assertProducedIds(firing, [])
    }

    def 'record removes the identity match at its real index, not index 0'() {
        given: 'before [x, y, z], after [z, y]: only x disappeared, y is the match at index 1'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token x = Token.of([n: 'x'])
        Token y = Token.of([n: 'y'])
        Token z = Token.of([n: 'z'])

        when:
        Map<String, Object> firing = FiringTrace.record(transition,
            markingWith(place, x, y, z), markingWith(place, z, y), [place])

        then: 'exactly x is consumed; y and z are still present and not reported'
        assertConsumedIds(firing, [x.id])
        assertProducedIds(firing, [])
    }

    def 'record treats a repeated Token instance per occurrence'() {
        given: 'the same Token instance twice in before, once in after'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token duplicated = Token.of([n: 'dup'])

        when:
        Map<String, Object> firing = FiringTrace.record(transition,
            markingWith(place, duplicated, duplicated), markingWith(place, duplicated), [place])

        then: 'one copy is consumed, the other is still present'
        assertConsumedIds(firing, [duplicated.id])
        assertProducedIds(firing, [])
    }
}
