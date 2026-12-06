package com.authnest.app.data.github

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}

internal fun encPath(path: String): String =
    path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

internal fun encQuery(s: String): String = URLEncoder.encode(s, "UTF-8")

/** Streams bytes from [open] as a request body, reporting progress. */
private class StreamBody(
    private val type: MediaType?,
    private val length: Long,
    private val open: () -> InputStream,
    private val onProgress: (Long) -> Unit
) : RequestBody() {
    override fun contentType() = type
    override fun contentLength() = length
    override fun writeTo(sink: BufferedSink) {
        open().use { input ->
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                sink.write(buf, 0, n)
                total += n
                onProgress(total)
            }
        }
    }
}

/**
 * Thin client for the official GitHub REST API. Only api.github.com and uploads.github.com
 * are ever contacted with the token; any other URL is refused.
 */
class GitHubApi(private val client: OkHttpClient, private val tokenProvider: () -> String?) {

    class Resp(val code: Int, val headers: Headers, val body: String)

    companion object {
        const val BASE = "https://api.github.com"
        const val UPLOADS = "https://uploads.github.com"
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    // ---------------------------------------------------------------- plumbing

    private fun builder(url: String, token: String?): Request.Builder {
        require(url.startsWith("$BASE/") || url.startsWith("$UPLOADS/")) { "Blocked non-GitHub URL" }
        val b = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AuthNest-Android")
        if (token != null) b.header("Authorization", "Bearer $token")
        return b
    }

    private suspend fun execute(call: Call): Response {
        try {
            return call.await()
        } catch (e: IOException) {
            throw GitHubException(ErrorKind.Network, 0, e.message ?: "I/O error")
        }
    }

    private fun mapError(r: Response, text: String): GitHubException {
        val msg = runCatching { JSONObject(text).optString("message") }.getOrDefault("")
            .ifBlank { r.message.ifBlank { "HTTP ${r.code}" } }
        val remaining = r.header("x-ratelimit-remaining")
        val reset = r.header("x-ratelimit-reset")?.toLongOrNull()
        val kind = when (r.code) {
            401 -> ErrorKind.Unauthorized
            403, 429 ->
                if (r.code == 429 || remaining == "0" || r.header("retry-after") != null ||
                    msg.contains("rate limit", ignoreCase = true)
                ) ErrorKind.RateLimited else ErrorKind.Forbidden
            404 -> ErrorKind.NotFound
            409 -> ErrorKind.Conflict
            422 -> ErrorKind.Validation
            else -> ErrorKind.Other
        }
        return GitHubException(kind, r.code, msg, r.header("x-accepted-github-permissions"), reset)
    }

    suspend fun call(
        method: String,
        path: String,
        json: JSONObject? = null,
        token: String? = tokenProvider()
    ): Resp = withContext(Dispatchers.IO) {
        val body: RequestBody? = when {
            json != null -> json.toString().toRequestBody(JSON_TYPE)
            method == "GET" || method == "DELETE" -> null
            else -> ByteArray(0).toRequestBody(null)
        }
        val req = builder(BASE + path, token).method(method, body).build()
        execute(client.newCall(req)).use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw mapError(r, text)
            Resp(r.code, r.headers, text)
        }
    }

    private suspend fun paged(path: String, key: String? = null, maxPages: Int = 10): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        val sep = if (path.contains("?")) "&" else "?"
        for (page in 1..maxPages) {
            val body = call("GET", "${path}${sep}per_page=100&page=$page").body
            val arr = if (key == null) JSONArray(body) else (JSONObject(body).optJSONArray(key) ?: JSONArray())
            out += arr.objects()
            if (arr.length() < 100) break
        }
        return out
    }

    // ---------------------------------------------------------------- user & repos

    suspend fun getUser(token: String? = null): Pair<GhUser, Headers> {
        val r = call("GET", "/user", token = token ?: tokenProvider())
        return GhUser.from(JSONObject(r.body)) to r.headers
    }

    suspend fun listRepos(): List<Repo> =
        paged("/user/repos?sort=updated&affiliation=owner,collaborator,organization_member").map { Repo.from(it) }

    suspend fun getRepo(owner: String, repo: String): Repo =
        Repo.from(JSONObject(call("GET", "/repos/$owner/$repo").body))

    suspend fun createRepo(name: String, description: String, isPrivate: Boolean, autoInit: Boolean): Repo {
        val body = JSONObject().put("name", name).put("private", isPrivate).put("auto_init", autoInit)
        if (description.isNotBlank()) body.put("description", description)
        return Repo.from(JSONObject(call("POST", "/user/repos", body).body))
    }

    suspend fun updateDescription(owner: String, repo: String, description: String): Repo =
        Repo.from(JSONObject(call("PATCH", "/repos/$owner/$repo", JSONObject().put("description", description)).body))

    suspend fun deleteRepo(owner: String, repo: String) {
        call("DELETE", "/repos/$owner/$repo")
    }

    suspend fun branches(owner: String, repo: String): List<String> =
        paged("/repos/$owner/$repo/branches", maxPages = 3).map { it.optString("name") }

    // ---------------------------------------------------------------- contents

    suspend fun listContents(owner: String, repo: String, path: String, ref: String): List<Entry> {
        val p = if (path.isEmpty()) "" else "/" + encPath(path)
        val body = call("GET", "/repos/$owner/$repo/contents$p?ref=${encQuery(ref)}").body
        return if (body.trimStart().startsWith("[")) JSONArray(body).objects().map { Entry.from(it) }
        else listOf(Entry.from(JSONObject(body)))
    }

    suspend fun getFile(owner: String, repo: String, path: String, ref: String): FileData {
        val meta = JSONObject(call("GET", "/repos/$owner/$repo/contents/${encPath(path)}?ref=${encQuery(ref)}").body)
        if (meta.optString("type") != "file") throw GitHubException(ErrorKind.Validation, 422, "Not a regular file")
        val sha = meta.optString("sha")
        return FileData(sha, meta.optLong("size"), blob(owner, repo, sha))
    }

    suspend fun blob(owner: String, repo: String, sha: String): ByteArray {
        val j = JSONObject(call("GET", "/repos/$owner/$repo/git/blobs/$sha").body)
        return Base64.decode(j.optString("content"), Base64.DEFAULT)
    }

    suspend fun putFile(
        owner: String, repo: String, path: String, bytes: ByteArray, message: String,
        branch: String?, sha: String?, identity: CommitIdentity
    ): CommitResult {
        val body = JSONObject().put("message", message)
            .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
        if (branch != null) body.put("branch", branch)
        if (sha != null) body.put("sha", sha)
        identity.author?.let { body.put("author", it) }
        identity.committer?.let { body.put("committer", it) }
        val r = JSONObject(call("PUT", "/repos/$owner/$repo/contents/${encPath(path)}", body).body)
        val commit = r.optJSONObject("commit")
        return CommitResult(commit?.optString("sha").orEmpty(), commit?.optString("html_url").orEmpty())
    }

    suspend fun deleteFile(
        owner: String, repo: String, path: String, sha: String, message: String,
        branch: String, identity: CommitIdentity
    ): CommitResult {
        val body = JSONObject().put("message", message).put("sha", sha).put("branch", branch)
        identity.author?.let { body.put("author", it) }
        identity.committer?.let { body.put("committer", it) }
        val r = JSONObject(call("DELETE", "/repos/$owner/$repo/contents/${encPath(path)}", body).body)
        val commit = r.optJSONObject("commit")
        return CommitResult(commit?.optString("sha").orEmpty(), commit?.optString("html_url").orEmpty())
    }

    // ---------------------------------------------------------------- Git Database API

    /** Commit sha at the branch head, or null when the branch does not exist. */
    suspend fun branchHead(owner: String, repo: String, branch: String): String? = try {
        JSONObject(call("GET", "/repos/$owner/$repo/git/ref/heads/${encPath(branch)}").body)
            .getJSONObject("object").getString("sha")
    } catch (e: GitHubException) {
        if (e.kind == ErrorKind.NotFound) null else throw e
    }

    suspend fun createBranch(owner: String, repo: String, branch: String, fromSha: String) {
        call("POST", "/repos/$owner/$repo/git/refs", JSONObject().put("ref", "refs/heads/$branch").put("sha", fromSha))
    }

    suspend fun commitTreeSha(owner: String, repo: String, commitSha: String): String =
        JSONObject(call("GET", "/repos/$owner/$repo/git/commits/$commitSha").body).getJSONObject("tree").getString("sha")

    /** Returns path -> blob sha, plus whether GitHub truncated the listing. */
    suspend fun recursiveTree(owner: String, repo: String, treeSha: String): Pair<Map<String, String>, Boolean> {
        val j = JSONObject(call("GET", "/repos/$owner/$repo/git/trees/$treeSha?recursive=1").body)
        val map = HashMap<String, String>()
        (j.optJSONArray("tree") ?: JSONArray()).objects().forEach {
            if (it.optString("type") == "blob") map[it.optString("path")] = it.optString("sha")
        }
        return map to j.optBoolean("truncated")
    }

    suspend fun createBlob(owner: String, repo: String, bytes: ByteArray): String {
        val body = JSONObject().put("content", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("encoding", "base64")
        return JSONObject(call("POST", "/repos/$owner/$repo/git/blobs", body).body).getString("sha")
    }

    suspend fun createTree(owner: String, repo: String, baseTree: String, entries: List<JSONObject>): String {
        val body = JSONObject().put("base_tree", baseTree).put("tree", JSONArray(entries))
        return JSONObject(call("POST", "/repos/$owner/$repo/git/trees", body).body).getString("sha")
    }

    suspend fun createCommit(
        owner: String, repo: String, message: String, tree: String, parent: String, identity: CommitIdentity
    ): String {
        val body = JSONObject().put("message", message).put("tree", tree).put("parents", JSONArray().put(parent))
        identity.author?.let { body.put("author", it) }
        identity.committer?.let { body.put("committer", it) }
        return JSONObject(call("POST", "/repos/$owner/$repo/git/commits", body).body).getString("sha")
    }

    /** Fast-forward only (force = false). A moved branch yields 422, which the UI explains. */
    suspend fun updateBranch(owner: String, repo: String, branch: String, sha: String) {
        call("PATCH", "/repos/$owner/$repo/git/refs/heads/${encPath(branch)}", JSONObject().put("sha", sha).put("force", false))
    }

    // ---------------------------------------------------------------- Actions

    suspend fun workflows(owner: String, repo: String): List<Workflow> =
        paged("/repos/$owner/$repo/actions/workflows", "workflows", 3).map { Workflow.from(it) }

    suspend fun runs(owner: String, repo: String): List<Run> {
        val body = call("GET", "/repos/$owner/$repo/actions/runs?per_page=30").body
        return (JSONObject(body).optJSONArray("workflow_runs") ?: JSONArray()).objects().map { Run.from(it) }
    }

    suspend fun run(owner: String, repo: String, id: Long): Run =
        Run.from(JSONObject(call("GET", "/repos/$owner/$repo/actions/runs/$id").body))

    suspend fun jobs(owner: String, repo: String, runId: Long): List<Job> {
        val body = call("GET", "/repos/$owner/$repo/actions/runs/$runId/jobs?per_page=100").body
        return (JSONObject(body).optJSONArray("jobs") ?: JSONArray()).objects().map { Job.from(it) }
    }

    suspend fun jobLog(owner: String, repo: String, jobId: Long): String =
        call("GET", "/repos/$owner/$repo/actions/jobs/$jobId/logs").body

    suspend fun artifacts(owner: String, repo: String, runId: Long): List<Artifact> {
        val body = call("GET", "/repos/$owner/$repo/actions/runs/$runId/artifacts?per_page=100").body
        return (JSONObject(body).optJSONArray("artifacts") ?: JSONArray()).objects().map { Artifact.from(it) }
    }

    suspend fun dispatchWorkflow(owner: String, repo: String, workflowId: Long, ref: String) {
        call("POST", "/repos/$owner/$repo/actions/workflows/$workflowId/dispatches", JSONObject().put("ref", ref))
    }

    suspend fun setWorkflowEnabled(owner: String, repo: String, workflowId: Long, enabled: Boolean) {
        call("PUT", "/repos/$owner/$repo/actions/workflows/$workflowId/" + if (enabled) "enable" else "disable")
    }

    // ---------------------------------------------------------------- Releases

    suspend fun releases(owner: String, repo: String): List<Release> =
        paged("/repos/$owner/$repo/releases", maxPages = 3).map { Release.from(it) }

    suspend fun createRelease(
        owner: String, repo: String, tag: String, target: String, name: String, notes: String,
        draft: Boolean, prerelease: Boolean
    ): Release {
        val body = JSONObject().put("tag_name", tag).put("target_commitish", target)
            .put("name", name).put("body", notes).put("draft", draft).put("prerelease", prerelease)
        return Release.from(JSONObject(call("POST", "/repos/$owner/$repo/releases", body).body))
    }

    suspend fun deleteRelease(owner: String, repo: String, id: Long) {
        call("DELETE", "/repos/$owner/$repo/releases/$id")
    }

    suspend fun deleteAsset(owner: String, repo: String, id: Long) {
        call("DELETE", "/repos/$owner/$repo/releases/assets/$id")
    }

    suspend fun uploadReleaseAsset(
        owner: String, repo: String, releaseId: Long, name: String, mime: String, length: Long,
        open: () -> InputStream, onProgress: (Long) -> Unit
    ): Asset = withContext(Dispatchers.IO) {
        val url = "$UPLOADS/repos/$owner/$repo/releases/$releaseId/assets?name=${encQuery(name)}"
        val body = StreamBody(mime.toMediaTypeOrNull(), length, open, onProgress)
        val req = builder(url, tokenProvider()).post(body).build()
        execute(client.newCall(req)).use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw mapError(r, text)
            Asset.from(JSONObject(text))
        }
    }

    // ---------------------------------------------------------------- downloads

    /** Streams an API download (artifact zip, release asset) into [out]. GitHub redirects to storage hosts. */
    suspend fun downloadTo(path: String, out: OutputStream, onBytes: (Long) -> Unit = {}) = withContext(Dispatchers.IO) {
        val req = builder(BASE + path, tokenProvider()).header("Accept", "application/octet-stream").get().build()
        execute(client.newCall(req)).use { r ->
            if (!r.isSuccessful) throw mapError(r, r.body?.string().orEmpty())
            val input = r.body?.byteStream() ?: throw GitHubException(ErrorKind.Other, r.code, "Empty response")
            input.use {
                val buf = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = it.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                    onBytes(total)
                }
            }
        }
    }
}
