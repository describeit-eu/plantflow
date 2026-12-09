package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import groovy.transform.CompileStatic

/**
 * The {@code GET /api/docs/} handler of the Render Server (spec #111, ticket #114):
 * serves Swagger UI configured to load the same-origin {@code /api/openapi.yaml}.
 * {@code /api/docs/} (and {@code /api/docs/index.html}) answer the index page
 * (classpath resource {@code /swagger-ui/index.html}, {@code text/html}); any other
 * suffix under {@code /api/docs/} is served from the {@code org.webjars:swagger-ui}
 * webjar's {@code META-INF/resources/webjars/swagger-ui/<version>/} directory with a
 * matching content type. Unknown assets answer 404, non-GET answers 405 — both with
 * the flat error body.
 *
 * The webjar version is resolved once from the {@code swagger-ui-<version>.jar} entry
 * on {@code java.class.path}, so the pinned version in the root build's shared version
 * block stays the single source of truth.
 */
@CompileStatic
class SwaggerUiHandler implements HttpHandler {

    private static final String GET = 'GET'
    private static final String PREFIX = RenderServer.SWAGGER_UI_PATH
    private static final String INDEX_RESOURCE = '/swagger-ui/index.html'
    // leading slash: Class#getResourceAsStream resolves names without it against the class's package
    private static final String WEBJAR_PREFIX = '/META-INF/resources/webjars/swagger-ui/'
    private static final String WEBJAR_JAR_PREFIX = 'swagger-ui-'
    private static final String JAR_SUFFIX = '.jar'
    private static final String FILE_URL_PREFIX = 'file:'
    private static final String PATH_SEPARATOR = '/'
    private static final String CONTENT_HTML = 'text/html; charset=utf-8'
    private static final String CONTENT_DEFAULT = 'application/octet-stream'
    private static final int STATUS_OK = 200
    private static final int STATUS_NOT_FOUND = 404
    private static final int STATUS_METHOD_NOT_ALLOWED = 405

    /** The webjar-internal base path of the Swagger UI assets, resolved lazily once. */
    private static final String WEBJAR_BASE = webjarBase()

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != GET) {
                ServerResponses.flatError(exchange, STATUS_METHOD_NOT_ALLOWED, "Only GET is supported on ${PREFIX}")
                return
            }
            String path = exchange.requestURI.path
            String suffix = path.substring(PREFIX.length())
            if (suffix.isEmpty() || suffix == 'index.html') {
                serveResource(exchange, INDEX_RESOURCE, CONTENT_HTML, 'Swagger UI index not found on the classpath')
                return
            }
            if (suffix.contains('..') || suffix.contains(PATH_SEPARATOR)) {
                ServerResponses.flatError(exchange, STATUS_NOT_FOUND, "Unknown asset: ${suffix}")
                return
            }
            serveResource(exchange, "${WEBJAR_BASE}${suffix}", contentTypeOf(suffix), "Unknown asset: ${suffix}")
        } finally {
            exchange.close()
        }
    }

    /** Serves a classpath resource with 200, or a 404 flat error when it is missing. */
    private static void serveResource(HttpExchange exchange, String resource, String contentType, String notFoundMessage) throws IOException {
        InputStream stream = SwaggerUiHandler.getResourceAsStream(resource)
        if (stream == null) {
            ServerResponses.flatError(exchange, STATUS_NOT_FOUND, notFoundMessage)
            return
        }
        byte[] bytes
        try {
            bytes = stream.bytes
        } finally {
            stream.close()
        }
        ServerResponses.respond(exchange, STATUS_OK, contentType, bytes)
    }

    /** The content type by asset extension (Swagger UI's static assets). */
    private static String contentTypeOf(String asset) {
        if (asset.endsWith('.css')) {
            return 'text/css; charset=utf-8'
        }
        if (asset.endsWith('.js')) {
            return 'application/javascript; charset=utf-8'
        }
        if (asset.endsWith('.html')) {
            return CONTENT_HTML
        }
        if (asset.endsWith('.png')) {
            return 'image/png'
        }
        if (asset.endsWith('.svg')) {
            return 'image/svg+xml'
        }
        if (asset.endsWith('.map')) {
            return 'application/json'
        }
        return asset.endsWith('.ico') ? 'image/x-icon' : CONTENT_DEFAULT
    }

    /**
     * Resolves the webjar-internal asset base ({@code META-INF/resources/webjars/swagger-ui/<version>/})
     * from the {@code swagger-ui-<version>.jar} classpath entry; fails loudly when the
     * webjar is missing so the route can never serve a wrong version silently.
     */
    private static String webjarBase() {
        // candidate classpath entries: java.class.path, plus the URLClassLoader URLs
        // (Gradle test workers and some launchers hide dependency jars behind them)
        List<String> candidates = System.getProperty('java.class.path').split(File.pathSeparator).toList()
        ClassLoader classLoader = SwaggerUiHandler.classLoader
        if (classLoader instanceof URLClassLoader) {
            candidates.addAll(((URLClassLoader) classLoader).URLs*.toString())
        }
        for (String entry : candidates) {
            String path = entry.startsWith(FILE_URL_PREFIX) ? entry.substring(FILE_URL_PREFIX.length()) : entry
            String fileName = path.substring(path.lastIndexOf(PATH_SEPARATOR) + 1)
            if (path.endsWith(JAR_SUFFIX) && fileName.startsWith(WEBJAR_JAR_PREFIX)) {
                String version = fileName.substring(WEBJAR_JAR_PREFIX.length()).replace(JAR_SUFFIX, '')
                return "${WEBJAR_PREFIX}${version}${PATH_SEPARATOR}"
            }
        }
        throw new IllegalStateException("The swagger-ui webjar (${WEBJAR_JAR_PREFIX}<version>.jar) is not on the classpath")
    }
}
