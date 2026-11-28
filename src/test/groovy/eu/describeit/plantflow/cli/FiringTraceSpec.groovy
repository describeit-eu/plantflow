package eu.describeit.plantflow.cli

import eu.describeit.plantflow.engine.Marking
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
        Marking before = new Marking(1)
        before.addToken(place, kept)
        before.addToken(place, consumed)
        Marking after = new Marking(1)
        after.addToken(place, produced)
        after.addToken(place, kept)

        when:
        Map<String, Object> firing = FiringTrace.record(transition, before, after, [place])

        then: 'the Token found only after scanning past another Token is still matched by identity'
        firing.transition == 't0'
        (firing.consumed as List<Map<String, Object>>)*.id == [consumed.id]
        (firing.produced as List<Map<String, Object>>)*.id == [produced.id]
        (firing.consumed as List<Map<String, Object>>)[0].payload == [consumed: true]
    }

    def 'record reports every Token of a Place as consumed when the Place is emptied'() {
        given:
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token first = Token.of()
        Token second = Token.of()
        Marking before = new Marking(1)
        before.addToken(place, first)
        before.addToken(place, second)
        Marking after = new Marking(1)

        when:
        Map<String, Object> firing = FiringTrace.record(transition, before, after, [place])

        then: 'both Tokens are consumed, each scanned against the shrinking remainder'
        (firing.consumed as List<Map<String, Object>>)*.id == [first.id, second.id]
        firing.produced == []
    }

    def 'record tells distinct Tokens with equal payloads apart by identity'() {
        given: 'two distinct Token instances with equal payloads; only the first survives the step'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token kept = Token.of([a: 1])
        Token dropped = Token.of([a: 1])
        Marking before = new Marking(1)
        before.addToken(place, kept)
        before.addToken(place, dropped)
        Marking after = new Marking(1)
        after.addToken(place, kept)

        when:
        Map<String, Object> firing = FiringTrace.record(transition, before, after, [place])

        then: 'only the dropped Token instance is consumed, not the equal-payload survivor'
        (firing.consumed as List<Map<String, Object>>)*.id == [dropped.id]
        firing.produced == []
    }

    def 'record removes the identity match at its real index, not index 0'() {
        given: 'before [x, y, z], after [z, y]: only x disappeared, y is the match at index 1'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token x = Token.of([n: 'x'])
        Token y = Token.of([n: 'y'])
        Token z = Token.of([n: 'z'])
        Marking before = new Marking(1)
        before.addToken(place, x)
        before.addToken(place, y)
        before.addToken(place, z)
        Marking after = new Marking(1)
        after.addToken(place, z)
        after.addToken(place, y)

        when:
        Map<String, Object> firing = FiringTrace.record(transition, before, after, [place])

        then: 'exactly x is consumed; y and z are still present and not reported'
        (firing.consumed as List<Map<String, Object>>)*.id == [x.id]
        firing.produced == []
    }

    def 'record treats a repeated Token instance per occurrence'() {
        given: 'the same Token instance twice in before, once in after'
        Place place = new Place(0, 'p0')
        Transition transition = new Transition(0, 't0')
        Token duplicated = Token.of([n: 'dup'])
        Marking before = new Marking(1)
        before.addToken(place, duplicated)
        before.addToken(place, duplicated)
        Marking after = new Marking(1)
        after.addToken(place, duplicated)

        when:
        Map<String, Object> firing = FiringTrace.record(transition, before, after, [place])

        then: 'one copy is consumed, the other is still present'
        (firing.consumed as List<Map<String, Object>>)*.id == [duplicated.id]
        firing.produced == []
    }
}
