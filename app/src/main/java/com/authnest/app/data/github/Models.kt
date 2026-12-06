package com.authnest.app.data.github

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)
fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

data class GhUser(
    val login: String,
    val id: Long,
    val name: String?,
    val avatarUrl: String?,
    val htmlUrl: String?
) {
    val noreplyEmail: String get() = "$id+$login@users.noreply.github.com"
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: login

    companion object {
        fun from(j: JSONObject) = GhUser(
            j.optString("login"), j.optLong("id"), j.str("name"), j.str("avatar_url"), j.str("html_url")
        )
    }
}

data class RepoPerms(val admin: Boolean, val push: Boolean, val pull: Boolean)

data class Repo(
    val id: Long,
    val name: String,
    val fullName: String,
    val owner: String,
    val description: String?,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val htmlUrl: String,
    val updatedAt: String?,
    val language: String?,
    val stars: Int,
    val archived: Boolean,
    val fork: Boolean,
    val perms: RepoPerms?
) {
    companion object {
        fun from(j: JSONObject): Repo {
            val p = j.optJSONObject("permissions")
            return Repo(
                id = j.optLong("id"),
                name = j.optString("name"),
                fullName = j.optString("full_name"),
                owner = j.optJSONObject("owner")?.optString("login").orEmpty(),
                description = j.str("description"),
                isPrivate = j.optBoolean("private"),
                defaultBranch = j.str("default_branch") ?: "main",
                htmlUrl = j.optString("html_url"),
                updatedAt = j.str("pushed_at") ?: j.str("updated_at"),
                language = j.str("language"),
                stars = j.optInt("stargazers_count"),
                archived = j.optBoolean("archived"),
                fork = j.optBoolean("fork"),
                perms = p?.let { RepoPerms(it.optBoolean("admin"), it.optBoolean("push"), it.optBoolean("pull")) }
            )
        }
    }
}

data class Entry(val name: String, val path: String, val type: String, val sha: String, val size: Long) {
    val isDir get() = type == "dir"
    val isFile get() = type == "file"

    companion object {
        fun from(j: JSONObject) = Entry(
            j.optString("name"), j.optString("path"), j.optString("type"), j.optString("sha"), j.optLong("size")
        )
    }
}

class FileData(val sha: String, val size: Long, val bytes: ByteArray)

data class Workflow(val id: Long, val name: String, val path: String, val state: String) {
    val isActive get() = state == "active"

    companion object {
        fun from(j: JSONObject) = Workflow(j.optLong("id"), j.optString("name"), j.optString("path"), j.optString("state"))
    }
}

data class Run(
    val id: Long,
    val title: String,
    val workflowName: String,
    val status: String,
    val conclusion: String?,
    val event: String,
    val branch: String,
    val number: Int,
    val createdAt: String?,
    val htmlUrl: String
) {
    companion object {
        fun from(j: JSONObject) = Run(
            id = j.optLong("id"),
            title = j.str("display_title") ?: j.optString("name"),
            workflowName = j.optString("name"),
            status = j.optString("status"),
            conclusion = j.str("conclusion"),
            event = j.optString("event"),
            branch = j.str("head_branch").orEmpty(),
            number = j.optInt("run_number"),
            createdAt = j.str("created_at"),
            htmlUrl = j.optString("html_url")
        )
    }
}

data class Step(val name: String, val status: String, val conclusion: String?)

data class Job(val id: Long, val name: String, val status: String, val conclusion: String?, val steps: List<Step>) {
    companion object {
        fun from(j: JSONObject) = Job(
            j.optLong("id"), j.optString("name"), j.optString("status"), j.str("conclusion"),
            (j.optJSONArray("steps") ?: JSONArray()).objects().map {
                Step(it.optString("name"), it.optString("status"), it.str("conclusion"))
            }
        )
    }
}

data class Artifact(val id: Long, val name: String, val size: Long, val expired: Boolean) {
    companion object {
        fun from(j: JSONObject) = Artifact(
            j.optLong("id"), j.optString("name"), j.optLong("size_in_bytes"), j.optBoolean("expired")
        )
    }
}

data class Asset(val id: Long, val name: String, val size: Long, val downloads: Int, val contentType: String) {
    companion object {
        fun from(j: JSONObject) = Asset(
            j.optLong("id"), j.optString("name"), j.optLong("size"), j.optInt("download_count"),
            j.str("content_type") ?: "application/octet-stream"
        )
    }
}

data class Release(
    val id: Long,
    val tag: String,
    val name: String?,
    val body: String?,
    val draft: Boolean,
    val prerelease: Boolean,
    val htmlUrl: String,
    val date: String?,
    val assets: List<Asset>
) {
    companion object {
        fun from(j: JSONObject) = Release(
            id = j.optLong("id"),
            tag = j.optString("tag_name"),
            name = j.str("name"),
            body = j.str("body"),
            draft = j.optBoolean("draft"),
            prerelease = j.optBoolean("prerelease"),
            htmlUrl = j.optString("html_url"),
            date = j.str("published_at") ?: j.str("created_at"),
            assets = (j.optJSONArray("assets") ?: JSONArray()).objects().map { Asset.from(it) }
        )
    }
}

/** author/committer JSON objects as GitHub's API expects them (null = let GitHub use the token owner). */
class CommitIdentity(val author: JSONObject?, val committer: JSONObject?) {
    companion object { fun none() = CommitIdentity(null, null) }
}

class CommitResult(val sha: String, val htmlUrl: String)
