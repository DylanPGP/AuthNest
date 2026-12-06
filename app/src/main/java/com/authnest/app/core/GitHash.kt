package com.authnest.app.core

import java.security.MessageDigest

object GitHash {
    /** Git blob object id: sha1("blob <size>\0" + content). */
    fun blobSha(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
