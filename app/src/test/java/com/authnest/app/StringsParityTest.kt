package com.authnest.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The app supports exactly English and Spanish: both files must define the same keys. */
class StringsParityTest {
    private fun keys(path: String): Set<String> {
        val f = File(path)
        assertTrue("Missing $path (working dir: ${File(".").absolutePath})", f.exists())
        return Regex("<string name=\"([^\"]+)\"").findAll(f.readText()).map { it.groupValues[1] }.toSet()
    }

    @Test fun englishAndSpanishHaveSameKeys() {
        val en = keys("src/main/res/values/strings.xml")
        val es = keys("src/main/res/values-es/strings.xml")
        assertEquals("Only in English: ${en - es}", emptySet<String>(), en - es)
        assertEquals("Only in Spanish: ${es - en}", emptySet<String>(), es - en)
    }

    @Test fun onlyTwoLanguagesAreShipped() {
        val dirs = File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!.map { it.name }.toSet()
        assertEquals(setOf("values", "values-es"), dirs)
    }
}
