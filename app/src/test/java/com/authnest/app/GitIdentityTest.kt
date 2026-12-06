package com.authnest.app

import com.authnest.app.data.prefs.GitIdentity
import com.authnest.app.data.prefs.GitIdentity.Issue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitIdentityTest {
    @Test fun emptyIdentityIsValidAndNull() {
        val id = GitIdentity()
        assertTrue(id.issues().isEmpty())
        assertNull(id.author())
        assertNull(id.committer())
    }

    @Test fun nameWithoutEmailIsFlagged() {
        assertTrue(Issue.NameWithoutEmail in GitIdentity(authorName = "Ada").issues())
        assertTrue(Issue.EmailWithoutName in GitIdentity(authorEmail = "a@b.co").issues())
        assertTrue(Issue.InvalidEmail in GitIdentity(authorName = "Ada", authorEmail = "nope").issues())
    }

    @Test fun datesMustBeIso() {
        assertEquals("2026-05-01T12:00:00Z", GitIdentity.parseDate("2026-05-01T12:00:00Z"))
        assertEquals("2026-05-01T10:00:00Z", GitIdentity.parseDate("2026-05-01T12:00:00+02:00"))
        assertNull(GitIdentity.parseDate("yesterday"))
        assertTrue(Issue.InvalidDate in GitIdentity(authorName = "A", authorEmail = "a@b.co", authorDate = "soon").issues())
        assertTrue(Issue.DateWithoutIdentity in GitIdentity(authorDate = "2026-05-01T12:00:00Z").issues())
    }

    @Test fun committerFallsBackToAuthor() {
        val id = GitIdentity(authorName = "Ada", authorEmail = "ada@example.com")
        assertNotNull(id.author())
        assertNotNull(id.committer())
    }
}
