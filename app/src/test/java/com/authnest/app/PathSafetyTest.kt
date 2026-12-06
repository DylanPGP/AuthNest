package com.authnest.app

import com.authnest.app.core.PathSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PathSafetyTest {
    @Test fun rejectsTraversal() {
        assertNull(PathSafety.normalizeEntry("../evil.txt"))
        assertNull(PathSafety.normalizeEntry("a/../../b"))
        assertNull(PathSafety.normalizeEntry("a/b/.."))
        assertNull(PathSafety.normalizeEntry("..\\evil"))
    }

    @Test fun rejectsAbsoluteAndDrivePaths() {
        assertNull(PathSafety.normalizeEntry("/etc/passwd"))
        assertNull(PathSafety.normalizeEntry("C:\\Windows\\x"))
        assertNull(PathSafety.normalizeEntry(""))
        assertNull(PathSafety.normalizeEntry("a\u0000b"))
    }

    @Test fun normalizesSafePaths() {
        assertEquals("a/b.txt", PathSafety.normalizeEntry("a\\b.txt"))
        assertEquals("a/b", PathSafety.normalizeEntry("./a//b"))
        assertEquals("app/src/Main.kt", PathSafety.normalizeEntry("app/src/Main.kt"))
        assertEquals(".github/workflows/build.yml", PathSafety.normalizeEntry(".github/workflows/build.yml"))
    }

    @Test fun ignoresVcsAndOsJunk() {
        assertTrue(PathSafety.isIgnored(".git/config"))
        assertTrue(PathSafety.isIgnored("sub/.git/HEAD"))
        assertTrue(PathSafety.isIgnored("__MACOSX/x"))
        assertTrue(PathSafety.isIgnored("a/.DS_Store"))
        assertFalse(PathSafety.isIgnored(".github/workflows/build.yml"))
        assertFalse(PathSafety.isIgnored(".gitignore"))
    }

    @Test fun joinsAndFindsRoot() {
        assertEquals("dest/Proj/a.txt", PathSafety.join("dest/", "Proj", "a.txt"))
        assertEquals("a.txt", PathSafety.join("", null, "a.txt"))
        assertEquals("Proj", PathSafety.commonRoot(listOf("Proj/a", "Proj/b/c")))
        assertNull(PathSafety.commonRoot(listOf("Proj/a", "Other/b")))
        assertNull(PathSafety.commonRoot(listOf("Proj/a", "root.txt")))
    }
}
