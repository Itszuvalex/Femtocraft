package com.itszuvalex.femtocraft

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** AI-made design choices are placeholders for the maintainer to replace, so docs/AI-DESIGN.md has to list exactly the marked ones. */
class AiDesignTest {
    @Test
    fun aiDesignList_MatchesMarkedCode() {
        val marked = listOf("src/main/kotlin", "tools").flatMap { File(repo, it).walkTopDown().filter { f -> f.extension == "kt" || f.extension == "py" } }
            .flatMap { it.readLines() }.mapNotNull { MARK.find(it)?.groupValues?.get(1) }.toSortedSet()
        val listed = File(repo, "docs/AI-DESIGN.md").readLines().mapNotNull { ROW.find(it)?.groupValues?.get(1) }.toSortedSet()
        assertEquals(marked.joinToString("\n"), listed.joinToString("\n"), "docs/AI-DESIGN.md must list the AI-DESIGN marks in the code")
    }

    private companion object {
        val MARK = Regex("""^\s*(?://|#) AI-DESIGN: ([a-z-]+)$""")
        val ROW = Regex("""^\| `([a-z-]+)` \|""")

        /** The project directory, wherever the test's working directory is inside it. */
        val repo: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/AI-DESIGN.md").exists() }
    }
}
