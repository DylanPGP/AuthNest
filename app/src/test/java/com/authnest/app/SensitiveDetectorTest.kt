package com.authnest.app

import com.authnest.app.core.SensitiveDetector
import com.authnest.app.core.SensitiveReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveDetectorTest {
    @Test fun flagsEnvFiles() {
        assertTrue(SensitiveReason.EnvFile in SensitiveDetector.byName(".env"))
        assertTrue(SensitiveReason.EnvFile in SensitiveDetector.byName("config/.env.production"))
        assertTrue(SensitiveDetector.byName(".env.example").isEmpty())
    }

    @Test fun flagsKeysAndKeystores() {
        assertTrue(SensitiveReason.PrivateKeyFile in SensitiveDetector.byName("certs/server.pem"))
        assertTrue(SensitiveReason.PrivateKeyFile in SensitiveDetector.byName("id_rsa"))
        assertTrue(SensitiveReason.KeystoreFile in SensitiveDetector.byName("app/release.jks"))
        assertTrue(SensitiveReason.KeystoreFile in SensitiveDetector.byName("keystore.properties"))
    }

    @Test fun flagsCredentialLikeDataFiles() {
        assertTrue(SensitiveReason.CredentialsFile in SensitiveDetector.byName("credentials.json"))
        assertTrue(SensitiveReason.PasswordFile in SensitiveDetector.byName("passwords.txt"))
        assertTrue(SensitiveReason.TokenFile in SensitiveDetector.byName("github-token.txt"))
    }

    @Test fun doesNotFlagNormalSource() {
        assertTrue(SensitiveDetector.byName("app/src/main/java/TokenStore.kt").isEmpty())
        assertTrue(SensitiveDetector.byName("README.md").isEmpty())
        assertTrue(SensitiveDetector.byName(".github/workflows/build.yml").isEmpty())
    }

    @Test fun flagsContent() {
        val pem = "-----BEGIN RSA PRIVATE KEY-----\nabc".toByteArray()
        assertEquals(setOf(SensitiveReason.PrivateKeyContent), SensitiveDetector.byContent(pem))
        val tok = ("token=ghp_" + "a".repeat(36)).toByteArray()
        assertEquals(setOf(SensitiveReason.TokenContent), SensitiveDetector.byContent(tok))
        assertTrue(SensitiveDetector.byContent("hello world".toByteArray()).isEmpty())
        assertTrue(SensitiveDetector.byContent(byteArrayOf(0, 1, 2)).isEmpty())
    }
}
