package eu.describeit.plantflow.registry

import eu.describeit.plantflow.*
import eu.describeit.plantflow.engine.Token
import spock.lang.Specification
import spock.lang.Unroll

class HandlerRegistrySpec extends Specification {

    private static final Closure PASS_THROUGH_ACTION = { ctx, tok -> tok }
    private static final Closure ALWAYS_TRUE_GUARD = { ctx, tok -> true }

    HandlerRegistry registry

    def setup() {
        registry = new HandlerRegistry()
    }

    def 'should register and execute action handler with context and token'() {
        given:
        def context = new ExecutionContext([count: 0])
        def token = Token.of([item: 'book'])

        registry.registerAction('increment count') { ExecutionContext ctx, Token tok ->
            ctx['count'] = (ctx['count'] as int) + 1
            return tok.withPayload([item: 'book', processed: true])
        }

        when:
        def handler = registry.getAction('increment count')
        def resultToken = handler.execute(context, token)

        then:
        context['count'] == 1
        resultToken.payload == [item: 'book', processed: true]
    }

    def 'should register and execute action handler using ActionHandler SAM interface'() {
        given:
        def context = new ExecutionContext([count: 5])
        def token = Token.of([item: 'pen'])
        ActionHandler actionHandler = new ActionHandler() {
            @Override
            Object execute(ExecutionContext ctx, Token tok) {
                ctx['count'] = (ctx['count'] as int) * 2
                return tok.withPayload([item: 'pen', doubled: true])
            }
        }

        when:
        def result = registry.registerAction('double count', actionHandler)
        def handler = registry.getAction('double count')
        def resultToken = handler.execute(context, token)

        then:
        result.is(registry)
        context['count'] == 10
        resultToken.payload == [item: 'pen', doubled: true]
    }

    def 'should register and evaluate guard predicate with context and token'() {
        given:
        def context = new ExecutionContext([approved: true])
        def token = Token.of([amount: 50])

        registry.registerGuard('isApproved') { ExecutionContext ctx, Token tok ->
            return ctx['approved'] == true && (tok.payload.amount as int) < 100
        }

        when:
        def guard = registry.getGuard('isApproved')

        then:
        guard.evaluate(context, token)
        !guard.evaluate(new ExecutionContext([approved: false]), token)
    }

    def 'should register and evaluate guard predicate using GuardPredicate SAM interface'() {
        given:
        def context = new ExecutionContext([threshold: 10])
        def token = Token.of([value: 20])
        GuardPredicate guardPredicate = new GuardPredicate() {
            @Override
            boolean evaluate(ExecutionContext ctx, Token tok) {
                return (tok.payload.value as int) >= (ctx['threshold'] as int)
            }
        }

        when:
        def result = registry.registerGuard('exceedsThreshold', guardPredicate)
        def guard = registry.getGuard('exceedsThreshold')

        then:
        result.is(registry)
        guard.evaluate(context, token)
        !guard.evaluate(context, Token.of([value: 5]))
    }

    def 'should reject registration with invalid arguments: #scenario'() {
        when:
        operation(registry)

        then:
        def ex = thrown(IllegalArgumentException)
        ex.message == expectedMessage

        where:
        scenario                         | operation                                                                                                         | expectedMessage
        'null label with ActionHandler'  | { HandlerRegistry r -> r.registerAction(null, ({ c, t -> t } as ActionHandler)) }    | 'Action label cannot be null'
        'null ActionHandler'             | { HandlerRegistry r -> r.registerAction('act', (ActionHandler) null) }                                            | 'Action handler cannot be null'
        'null label with action closure' | { HandlerRegistry r -> r.registerAction(null, { c, t -> t }) }                       | 'Action label cannot be null'
        'null action closure'            | { HandlerRegistry r -> r.registerAction('act', (Closure) null) }                                                  | 'Action handler cannot be null'
        'null label with GuardPredicate' | { HandlerRegistry r -> r.registerGuard(null, ({ c, t -> true } as GuardPredicate)) } | 'Guard label cannot be null'
        'null GuardPredicate'            | { HandlerRegistry r -> r.registerGuard('grd', (GuardPredicate) null) }                                            | 'Guard predicate cannot be null'
        'null label with guard closure'  | { HandlerRegistry r -> r.registerGuard(null, { c, t -> true }) }                     | 'Guard label cannot be null'
        'null guard closure'             | { HandlerRegistry r -> r.registerGuard('grd', (Closure) null) }                                                   | 'Guard predicate cannot be null'
    }

    def 'should throw UnregisteredHandlerException when action handler is missing'() {
        when:
        registry.getAction('unknown action')

        then:
        def ex = thrown(UnregisteredHandlerException)
        ex.message.contains('unknown action')
    }

    def 'should throw UnregisteredHandlerException when guard predicate is missing'() {
        when:
        registry.getGuard('unknown guard')

        then:
        def ex = thrown(UnregisteredHandlerException)
        ex.message.contains('unknown guard')
    }

    def 'should create UnregisteredHandlerException with message'() {
        when:
        def ex = new UnregisteredHandlerException('Missing handler: x')

        then:
        ex.message == 'Missing handler: x'
    }

    @Unroll
    def 'registering a #kind with a closure returns the registry for chaining'() {
        when:
        def result = register(registry)

        then:
        result.is(registry)

        where:
        kind     | register
        'guard'  | { HandlerRegistry r -> r.registerGuard('label', ALWAYS_TRUE_GUARD) }
        'action' | { HandlerRegistry r -> r.registerAction('label', PASS_THROUGH_ACTION) }
    }

    def 'registration calls chain on the same registry'() {
        when:
        def result = registry
            .registerGuard('guard1', ALWAYS_TRUE_GUARD)
            .registerGuard('guard2') { ctx, tok -> false }
            .registerAction('action1', PASS_THROUGH_ACTION)
            .registerAction('action2') { ctx, tok -> tok }

        then:
        result.is(registry)
        registry.getGuard('guard1') != null
        registry.getGuard('guard2') != null
        registry.getAction('action1') != null
        registry.getAction('action2') != null
    }

    def 'hasAction and hasGuard report registration without throwing'() {
        given:
        registry.registerAction('known action', PASS_THROUGH_ACTION)
        registry.registerGuard('known guard', ALWAYS_TRUE_GUARD)

        expect:
        assertHasExactly('known action', 'known guard')
    }

    def 'getAction and getGuard still throw for unregistered labels when has* is false'() {
        expect:
        assertAbsent('missing action', 'missing guard')

        when:
        registry.getAction('missing action')

        then:
        thrown(UnregisteredHandlerException)

        when:
        registry.getGuard('missing guard')

        then:
        thrown(UnregisteredHandlerException)
    }

    def 're-registering the same label overwrites silently'() {
        given:
        def context = new ExecutionContext([count: 0])
        def token = Token.of([:])
        registry.registerAction('act') { ctx, tok -> ctx['count'] = 1; return tok }
        registry.registerGuard('grd') { ctx, tok -> false }

        when: 'the same labels are registered again'
        registry.registerAction('act') { ctx, tok -> ctx['count'] = 2; return tok }
        registry.registerGuard('grd') { ctx, tok -> true }

        then: 'no exception and the latest handler wins'
        registry.getAction('act').execute(context, token)
        context['count'] == 2
        registry.getGuard('grd').evaluate(context, token)
    }

    // --- shared helpers -----------------------------------------------------------------

    /** Asserts the two labels are present while unknown and null labels are absent, without throwing. */
    private void assertHasExactly(String presentAction, String presentGuard) {
        assert registry.hasAction(presentAction)
        assert registry.hasGuard(presentGuard)
        assert !registry.hasAction('unknown action')
        assert !registry.hasGuard('unknown guard')
        assert !registry.hasAction(null)
        assert !registry.hasGuard(null)
    }

    private void assertAbsent(String actionLabel, String guardLabel) {
        assert !registry.hasAction(actionLabel)
        assert !registry.hasGuard(guardLabel)
    }
}
