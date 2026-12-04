package eu.describeit.plantflow.cli.render

import spock.lang.Specification

import java.security.MessageDigest

/**
 * Unit spec for the vendored plantuml-petrinets library resource (ticket #92,
 * ADR-0014): the classpath resource must stay byte-verbatim upstream v0.1.2 —
 * pinned by its SHA-256 — with the author/licence header of the library intact
 * as attribution. Upstream: Eden-06/plantuml-petrinets, MIT Licence, the
 * {@code plantuml-petrinets.iuml} file at main (commit 73966610df091d7884459410260770a8fa56012a,
 * git blob c4dfa73f743e899337480285c70329d872239ce9); see ADR-0014 for the full
 * provenance record.
 */
class VendoredPetrinetsLibrarySpec extends Specification {

    private static final String UPSTREAM_SHA256 = '37de5e46413800205451a6cb48e2e4f88c14bdfab9958d0b4665a581fea40b23'

    def 'the vendored plantuml-petrinets.iuml is byte-verbatim upstream v0.1.2 (SHA-256 pinned)'() {
        when:
        byte[] bytes = resourceBytes()

        then:
        bytes.length == 4759
        MessageDigest.getInstance('SHA-256').digest(bytes).collect { String.format('%02x', it) }.join() == UPSTREAM_SHA256
    }

    def 'the author/licence header of the library is preserved as attribution'() {
        when:
        String text = new String(resourceBytes(), 'UTF-8')

        then:
        text.startsWith("/'")
        text.contains('Author: Eden_06')
        text.contains('Website: https://github.com/Eden-06/plantuml-petrinets')
        text.contains('License: MIT Licence')
        text.contains('Version: 0.1.2')
    }

    def 'the resource carries exactly one @startuml/@enduml wrapper for the generator to strip'() {
        when:
        List<String> lines = new String(resourceBytes(), 'UTF-8').readLines()

        then:
        lines.count { String line -> line.trim() == '@startuml' } == 1
        lines.count { String line -> line.trim() == '@enduml' } == 1
        lines.first().trim() != '@startuml'
        lines.last().trim() == '@enduml'
    }

    private static byte[] resourceBytes() {
        InputStream stream = VendoredPetrinetsLibrarySpec.getResourceAsStream(PetriNetSourceGenerator.LIBRARY_RESOURCE_PATH)
        assert stream != null: 'vendored plantuml-petrinets.iuml missing from the classpath'
        try {
            return stream.bytes
        } finally {
            stream.close()
        }
    }
}
