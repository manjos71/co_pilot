package ai.gcodeflow

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No Android (ICU), "[:" abre uma propriedade "[:nome:]" quando um ":]" vem depois: "[:h]\s?(\d{2})(?![\d:])" fecha o app ao
 * carregar a classe (21/12, lista da Uber no emulador), e no computador passa. Os padrões do app não podem ter isso.
 */
class IcuRegexTest {
    @Test fun nenhumPadraoComDoisPontosNoComecoDoConjunto_seguidoDeDoisPontosEColchete() {
        val bad = Regex("""\[:[^\]]*\].*:\]""")
        val files = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("fontes não achadas", files.size > 20)
        val found = files.asSequence().flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> l.contains("Regex(") && bad.containsMatchIn(l) }.map { (i, l) -> "${f.name}:${i + 1}: ${l.trim()}" }
        }.toList()
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }
}
