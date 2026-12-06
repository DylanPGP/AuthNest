package com.authnest.app.core

enum class SensitiveReason {
    EnvFile, PrivateKeyFile, KeystoreFile, CredentialsFile, TokenFile, PasswordFile,
    PrivateKeyContent, TokenContent
}

/** Heuristic detection of files that probably should not be published. It can miss things. */
object SensitiveDetector {
    private val dataExt = setOf(
        "json", "txt", "env", "ini", "cfg", "conf", "yml", "yaml", "properties",
        "csv", "toml", "plist", "xml", ""
    )
    private val keyExt = setOf("pem", "key", "p12", "pfx", "ppk", "p8")
    private val keystoreExt = setOf("jks", "keystore", "bks")
    private val passwordDbExt = setOf("kdbx", "kdb")
    private val templateSuffix = listOf(".example", ".sample", ".template", ".dist")
    private val sshNames = setOf("id_rsa", "id_dsa", "id_ecdsa", "id_ed25519")
    private val credentialNames = setOf(
        ".netrc", ".npmrc", ".pypirc", ".htpasswd", "local.properties",
        "service-account.json", "serviceaccount.json"
    )

    private val privateKeyRegex =
        Regex("-----BEGIN (RSA |EC |DSA |OPENSSH |ENCRYPTED |PGP )?PRIVATE KEY( BLOCK)?-----")
    private val tokenRegexes = listOf(
        Regex("gh[pousr]_[A-Za-z0-9]{36,}"),
        Regex("github_pat_[A-Za-z0-9_]{50,}"),
        Regex("AKIA[0-9A-Z]{16}"),
        Regex("xox[baprs]-[A-Za-z0-9-]{10,}"),
        Regex("AIza[0-9A-Za-z_\\-]{35}")
    )

    fun byName(path: String): Set<SensitiveReason> {
        val n = path.substringAfterLast('/').lowercase()
        val ext = if (n.contains('.')) n.substringAfterLast('.') else ""
        val template = templateSuffix.any { n.endsWith(it) }
        val out = linkedSetOf<SensitiveReason>()
        if (!template && (n == ".env" || n.startsWith(".env.") || n.endsWith(".env"))) {
            out += SensitiveReason.EnvFile
        }
        if (ext in keyExt || n in sshNames) out += SensitiveReason.PrivateKeyFile
        if (ext in keystoreExt || n == "keystore.properties") out += SensitiveReason.KeystoreFile
        if (ext in passwordDbExt) out += SensitiveReason.PasswordFile
        if (n in credentialNames) out += SensitiveReason.CredentialsFile
        if (!template && ext in dataExt) {
            if (n.contains("credential") || n.contains("secret")) out += SensitiveReason.CredentialsFile
            if (n.contains("token")) out += SensitiveReason.TokenFile
            if (n.contains("password") || n.contains("passwd")) out += SensitiveReason.PasswordFile
        }
        return out
    }

    fun byContent(head: ByteArray): Set<SensitiveReason> {
        if (head.isEmpty() || head.any { it.toInt() == 0 }) return emptySet()
        val text = String(head, Charsets.ISO_8859_1)
        val out = linkedSetOf<SensitiveReason>()
        if (privateKeyRegex.containsMatchIn(text)) out += SensitiveReason.PrivateKeyContent
        if (tokenRegexes.any { it.containsMatchIn(text) }) out += SensitiveReason.TokenContent
        return out
    }
}
