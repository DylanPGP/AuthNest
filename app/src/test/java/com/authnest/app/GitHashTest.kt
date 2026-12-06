package com.authnest.app

import com.authnest.app.core.GitHash
import org.junit.Assert.assertEquals
import org.junit.Test

class GitHashTest {
    @Test fun emptyBlob() {
        assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", GitHash.blobSha(ByteArray(0)))
    }

    @Test fun helloBlob() {
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitHash.blobSha("hello\n".toByteArray()))
    }
}
