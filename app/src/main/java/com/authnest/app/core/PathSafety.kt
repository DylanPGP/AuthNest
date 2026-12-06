package com.authnest.app.core

/** Path helpers used for ZIP extraction and for building repository paths. */
object PathSafety {
    private val ignoredSegments = setOf(".git", "__MACOSX")
    private val ignoredNames = setOf(".DS_Store", "Thumbs.db")

    /**
     * Returns a clean relative path using '/', or null when the entry is unsafe
     * (absolute path, drive letter, ".." segment, control characters, empty).
     */
    fun normalizeEntry(raw: String): String? {
        if (raw.isEmpty() || raw.any { it.code < 32 }) return null
        val s = raw.replace('\\', '/')
        if (s.startsWith("/")) return null
        if (s.length >= 2 && s[1] == ':' && s[0].isLetter()) return null
        val parts = ArrayList<String>()
        for (seg in s.split('/')) {
            if (seg.isEmpty() || seg == ".") continue
            if (seg == "..") return null
            parts.add(seg)
        }
        return if (parts.isEmpty()) null else parts.joinToString("/")
    }

    /** Entries that must never be uploaded (VCS metadata, OS junk). */
    fun isIgnored(path: String): Boolean {
        val segs = path.split('/')
        if (segs.any { it in ignoredSegments }) return true
        return segs.last() in ignoredNames
    }

    /** Joins non-blank parts with '/', trimming stray slashes. */
    fun join(vararg parts: String?): String =
        parts.mapNotNull { it?.trim('/')?.takeIf { p -> p.isNotEmpty() } }.joinToString("/")

    /** If every path lives under the same single top-level folder, returns its name. */
    fun commonRoot(paths: List<String>): String? {
        if (paths.isEmpty()) return null
        if (paths.any { !it.contains('/') }) return null
        val first = paths.first().substringBefore('/')
        return if (paths.all { it.substringBefore('/') == first }) first else null
    }
}
