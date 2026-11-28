package eu.describeit.plantflow.provider

import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.engine.Token

/**
 * Test-only provider for the {@code run} subcommand specs, registered through
 * {@code src/test/resources/META-INF/services/eu.describeit.plantflow.HandlerProvider}.
 * Supplies every guard and action label the run-spec diagrams need, including a
 * throwing action ({@code boom}) and a throwing guard ({@code explode?}) for
 * the handler-failure scenarios. The {@code has seed?}/{@code mode fast?}
 * guards and the {@code record seed}/{@code echo mode} actions observe the
 * seed Token payload and the Execution Context variables, so the specs can
 * prove that {@code --token}/{@code --context} input actually reaches handlers.
 */
class RunTestHandlerProvider implements HandlerProvider {

    @Override
    void register(HandlerRegistry registry) {
        registry.registerGuard('approved?') { ExecutionContext ctx, Token tok -> true }
        registry.registerGuard('!(approved?)') { ExecutionContext ctx, Token tok -> false }
        registry.registerGuard('more?') { ExecutionContext ctx, Token tok -> loops(ctx) < 2 }
        registry.registerGuard('!(more?)') { ExecutionContext ctx, Token tok -> loops(ctx) >= 2 }
        registry.registerGuard('explode?') { ExecutionContext ctx, Token tok -> throw new RuntimeException('guard kaput') }
        registry.registerGuard('!(explode?)') { ExecutionContext ctx, Token tok -> false }
        registry.registerGuard('fast') { ExecutionContext ctx, Token tok -> true }
        registry.registerGuard('slow') { ExecutionContext ctx, Token tok -> false }
        // both a guard and its negation can be false: the Token then stalls at
        // the decision Place and the run ends with no End Place Token
        registry.registerGuard('stuck?') { ExecutionContext ctx, Token tok -> false }
        registry.registerGuard('!(stuck?)') { ExecutionContext ctx, Token tok -> false }
        // guards that observe the seed Token payload supplied via --token
        registry.registerGuard('has seed?') { ExecutionContext ctx, Token tok -> tok.payload['seed'] != null }
        registry.registerGuard('!(has seed?)') { ExecutionContext ctx, Token tok -> tok.payload['seed'] == null }
        // guards that observe an Execution Context variable supplied via --context
        registry.registerGuard('mode fast?') { ExecutionContext ctx, Token tok -> ctx.get('mode') == 'fast' }
        registry.registerGuard('!(mode fast?)') { ExecutionContext ctx, Token tok -> ctx.get('mode') != 'fast' }

        registry.registerAction('Hello world') { ExecutionContext ctx, Token tok -> ctx.set('greeting', 'Hello world'); return tok }
        registry.registerAction('groovy goodness') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('approve') { ExecutionContext ctx, Token tok -> ctx.set('decision', 'approved'); return tok }
        registry.registerAction('reject') { ExecutionContext ctx, Token tok -> ctx.set('decision', 'rejected'); return tok }
        registry.registerAction('branch a') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('branch b') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('after join') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('iterate') { ExecutionContext ctx, Token tok -> ctx.set('loops', loops(ctx) + 1); return tok }
        registry.registerAction('done') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('quick') { ExecutionContext ctx, Token tok -> ctx.set('path', 'fast'); return tok }
        registry.registerAction('thorough') { ExecutionContext ctx, Token tok -> ctx.set('path', 'slow'); return tok }
        registry.registerAction('spin') { ExecutionContext ctx, Token tok -> return tok }
        registry.registerAction('boom') { ExecutionContext ctx, Token tok -> throw new RuntimeException('kaput') }
        registry.registerAction('silent boom') { ExecutionContext ctx, Token tok -> throw new RuntimeException() }
        // actions that observe the seed Token payload / context variable and record them
        registry.registerAction('record seed') { ExecutionContext ctx, Token tok -> ctx.set('seenSeed', tok.payload['seed']); return tok }
        registry.registerAction('echo mode') { ExecutionContext ctx, Token tok -> ctx.set('echoed', ctx.get('mode')); return tok }
        registry.registerAction('other mode') { ExecutionContext ctx, Token tok -> ctx.set('echoed', 'other'); return tok }
    }

    private static int loops(ExecutionContext ctx) {
        Object value = ctx.get('loops')
        return value instanceof Number ? ((Number) value).intValue() : 0
    }
}
