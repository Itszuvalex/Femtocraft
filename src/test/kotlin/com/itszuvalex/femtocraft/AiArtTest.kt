package com.itszuvalex.femtocraft

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** AI-generated art must be replaced before full release, so docs/AI-ART.md has to list exactly the marked textures. */
class AiArtTest {
    @Test
    fun aiArtList_MatchesMarkedTextures() {
        val textures = File(repo, "src/main/resources/assets/femtocraft/textures")
        val marked = File(repo, "src/main/resources").walkTopDown()
            .filter { it.extension == "png" && MARK in it.readBytes().toString(Charsets.ISO_8859_1) }
            .map { it.relativeTo(textures).invariantSeparatorsPath }.toSortedSet()
        val listed = File(repo, "docs/AI-ART.md").readLines()
            .mapNotNull { ROW.find(it)?.groupValues?.get(1) }.toSortedSet()
        assertEquals(marked.joinToString("\n"), listed.joinToString("\n"), "docs/AI-ART.md must list the marked textures (tools/ai_art.py)")
    }

    private companion object {
        /** The text of tools/ai_art.py's PNG comment. */
        const val MARK = "AI-generated art: replace before full release"
        val ROW = Regex("""^\| `([^`]+\.png)` \|""")

        /** The project directory, wherever the test's working directory is inside it. */
        val repo: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/AI-ART.md").exists() }
    }
}
