package com.authnest.app.data.upload

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.authnest.app.core.GitHash
import com.authnest.app.core.Limits
import com.authnest.app.core.PathSafety
import com.authnest.app.core.SensitiveDetector
import com.authnest.app.core.SensitiveReason
import com.authnest.app.data.github.GitHubApi
import com.authnest.app.data.github.GitHubException
import com.authnest.app.data.github.Repo
import com.authnest.app.data.prefs.GitIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

sealed interface Source {
    data class UriSource(val uri: Uri) : Source
    data class FileSource(val file: File) : Source
    object Empty : Source
}

enum class RemoteState { Unknown, New, Same, Different }

data class PlanItem(
    val path: String,
    val size: Long,
    val source: Source,
    val sensitive: Set<SensitiveReason> = emptySet(),
    val tooLarge: Boolean = false,
    val generated: Boolean = false,
    val selected: Boolean = true,
    val remote: RemoteState = RemoteState.Unknown,
    val overwrite: Boolean = false
)

enum class Busy { Scanning, Checking, Uploading }

sealed interface Outcome {
    data class Success(val url: String, val files: Int) : Outcome
    data class Failure(val error: Throwable) : Outcome
    object Cancelled : Outcome
}

class UploadException(val code: Code) : Exception(code.name) {
    enum class Code { InvalidDestination, InvalidIdentity, EmptyMessage, NothingToUpload, ArchiveTooLarge }
}

data class UploadState(
    val sourceName: String? = null,
    val rootName: String? = null,
    val items: List<PlanItem> = emptyList(),
    val busy: Busy? = null,
    val scanned: Int = 0,
    val skippedUnsafe: Int = 0,
    val skippedIgnored: Int = 0,
    val truncated: Boolean = false,
    val checkKey: String? = null,
    val treeTruncated: Boolean = false,
    val progress: Progress? = null,
    val outcome: Outcome? = null
)

/**
 * Application-scoped so a running upload survives rotation and navigation.
 * Nothing is sent to GitHub until [upload] is called explicitly.
 */
class UploadController(private val context: Context, private val api: GitHubApi) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(UploadState())
    val state: StateFlow<UploadState> = _state.asStateFlow()
    private var job: Job? = null
    private val tmpRoot: File get() = File(context.cacheDir, "upload_tmp")

    private val skipSniffExt = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "zip", "jar", "apk", "aab", "so", "mp4", "mp3", "pdf",
        "gz", "7z", "rar", "ttf", "otf", "woff", "woff2", "class", "dex", "bin", "ico"
    )

    fun reset() {
        job?.cancel(); job = null
        _state.value = UploadState()
        tmpRoot.deleteRecursively()
    }

    fun cancel() { job?.cancel() }

    fun checkKey(repoFull: String, branch: String, destDir: String, includeRoot: Boolean) =
        "$repoFull|$branch|$destDir|$includeRoot"

    fun finalPath(item: PlanItem, destDir: String, includeRoot: Boolean, rootName: String?): String =
        PathSafety.join(destDir, if (includeRoot) rootName else null, item.path)

    // ------------------------------------------------------------------ selection

    fun toggle(path: String) = _state.update { st ->
        st.copy(items = st.items.map { if (it.path == path && !it.tooLarge) it.copy(selected = !it.selected) else it }, checkKey = null)
    }

    fun setOverwrite(path: String, value: Boolean) = _state.update { st ->
        st.copy(items = st.items.map { if (it.path == path) it.copy(overwrite = value) else it })
    }

    fun selectAll(selected: Boolean, includeSensitive: Boolean) = _state.update { st ->
        st.copy(
            items = st.items.map {
                if (it.tooLarge) it else it.copy(selected = if (selected) (includeSensitive || it.sensitive.isEmpty()) else false)
            },
            checkKey = null
        )
    }

    // ------------------------------------------------------------------ scanning

    private class Scan {
        val items = ArrayList<PlanItem>()
        var unsafe = 0
        var ignored = 0
        var truncated = false
    }

    private fun startScan(label: String, block: suspend (Scan, () -> Unit) -> String?) {
        job?.cancel()
        tmpRoot.deleteRecursively()
        _state.value = UploadState(sourceName = label, busy = Busy.Scanning)
        job = scope.launch {
            try {
                val scan = Scan()
                val root = withContext(Dispatchers.IO) {
                    block(scan) { _state.update { it.copy(scanned = scan.items.size) } }
                }
                _state.update {
                    it.copy(
                        items = scan.items.sortedBy { p -> p.path.lowercase() },
                        rootName = root, busy = null, scanned = scan.items.size,
                        skippedUnsafe = scan.unsafe, skippedIgnored = scan.ignored, truncated = scan.truncated
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(busy = null, outcome = Outcome.Failure(e)) }
            }
        }
    }

    fun pickFolder(uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val root = DocumentFile.fromTreeUri(context, uri)
        startScan(root?.name ?: "folder") { scan, tick ->
            val dir = root ?: throw IOException("Cannot open folder")
            walk(dir, "", scan, tick)
            dir.name
        }
    }

    private fun walk(dir: DocumentFile, prefix: String, scan: Scan, tick: () -> Unit): Int {
        var added = 0
        for (c in dir.listFiles()) {
            if (scan.items.size >= Limits.MAX_FILES) { scan.truncated = true; break }
            val name = c.name ?: continue
            val safe = PathSafety.normalizeEntry(prefix + name)
            if (safe == null) { scan.unsafe++; continue }
            if (PathSafety.isIgnored(safe)) { scan.ignored++; continue }
            if (c.isDirectory) {
                added += walk(c, "$safe/", scan, tick)
            } else if (c.isFile) {
                scan.items += makeItem(safe, c.length(), Source.UriSource(c.uri))
                added++
                if (scan.items.size % 25 == 0) tick()
            }
        }
        if (added == 0 && prefix.isNotEmpty() && !scan.truncated) {
            // Git cannot store empty directories: keep the folder with a placeholder.
            scan.items += PlanItem("$prefix.gitkeep", 0, Source.Empty, generated = true)
            added++
        }
        return added
    }

    fun pickFiles(uris: List<Uri>) {
        startScan("${uris.size}") { scan, tick ->
            val used = HashSet<String>()
            for (uri in uris) {
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val (rawName, size) = queryMeta(uri)
                var name = PathSafety.normalizeEntry(rawName.replace('/', '_')) ?: "file"
                var n = 1
                while (!used.add(name.lowercase())) { name = "${n++}_" + PathSafety.normalizeEntry(rawName.replace('/', '_'))!! }
                scan.items += makeItem(name, size.coerceAtLeast(0), Source.UriSource(uri))
                tick()
            }
            null
        }
    }

    fun pickZip(uri: Uri) {
        val (zipName, _) = queryMeta(uri)
        startScan(zipName) { scan, _ -> extractZip(uri, zipName, scan) }
    }

    private suspend fun extractZip(uri: Uri, zipName: String, scan: Scan): String {
        val tmp = File(tmpRoot, System.currentTimeMillis().toString()).also { it.mkdirs() }
        val base = tmp.canonicalPath + File.separator
        val files = LinkedHashMap<String, File>()
        val dirs = LinkedHashSet<String>()
        var total = 0L
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open ZIP")
        ZipInputStream(BufferedInputStream(input)).use { zin ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val e = zin.nextEntry ?: break
                val safe = PathSafety.normalizeEntry(e.name)
                if (safe == null) { scan.unsafe++; continue }          // path traversal, absolute paths, ...
                if (PathSafety.isIgnored(safe)) { scan.ignored++; continue }
                if (e.isDirectory) { dirs += safe; continue }
                if (files.size >= Limits.MAX_FILES) { scan.truncated = true; break }
                val out = File(tmp, safe)
                if (!out.canonicalPath.startsWith(base)) { scan.unsafe++; continue }   // second line of defence
                out.parentFile?.mkdirs()
                out.outputStream().use { o ->
                    while (true) {
                        val n = zin.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > Limits.MAX_ZIP_TOTAL_BYTES) throw UploadException(UploadException.Code.ArchiveTooLarge)
                        o.write(buf, 0, n)
                    }
                }
                files[safe] = out
            }
        }
        // Empty directories: keep them with .gitkeep
        val parents = HashSet<String>()
        (files.keys + dirs).forEach { p ->
            var i = p.indexOf('/')
            while (i >= 0) { parents += p.substring(0, i); i = p.indexOf('/', i + 1) }
        }
        val keepers = dirs.filter { it !in parents }.map { "$it/.gitkeep" }
        val allPaths = files.keys.toList() + keepers
        val root = PathSafety.commonRoot(allPaths)
        fun strip(p: String) = if (root != null) p.removePrefix("$root/") else p
        scan.items.clear()
        files.forEach { (rel, f) -> scan.items += makeItem(strip(rel), f.length(), Source.FileSource(f)) }
        keepers.forEach { scan.items += PlanItem(strip(it), 0, Source.Empty, generated = true) }
        return root ?: zipName.removeSuffix(".zip").removeSuffix(".ZIP")
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        return name to size
    }

    private fun makeItem(path: String, size: Long, source: Source): PlanItem {
        val ext = path.substringAfterLast('.', "").lowercase()
        var reasons: Set<SensitiveReason> = SensitiveDetector.byName(path)
        if (size <= Limits.SNIFF_MAX_FILE_BYTES && ext !in skipSniffExt) {
            val head = runCatching { openSource(source).use { readHead(it, Limits.SNIFF_HEAD_BYTES) } }.getOrDefault(ByteArray(0))
            reasons = reasons + SensitiveDetector.byContent(head)
        }
        val tooLarge = size > Limits.MAX_FILE_BYTES
        return PlanItem(path, size, source, sensitive = reasons, tooLarge = tooLarge, selected = reasons.isEmpty() && !tooLarge)
    }

    private fun readHead(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = input.read(buf, read, n - read)
            if (r < 0) break
            read += r
        }
        return buf.copyOf(read)
    }

    private fun openSource(s: Source): InputStream = when (s) {
        is Source.UriSource -> context.contentResolver.openInputStream(s.uri) ?: throw IOException("Cannot open file")
        is Source.FileSource -> s.file.inputStream()
        Source.Empty -> ByteArrayInputStream(ByteArray(0))
    }

    // ------------------------------------------------------------------ conflicts

    private fun destOrThrow(destDir: String): String {
        if (destDir.isBlank()) return ""
        return PathSafety.normalizeEntry(destDir) ?: throw UploadException(UploadException.Code.InvalidDestination)
    }

    /** Read-only check against the remote branch: marks each file as new / unchanged / different. */
    fun preflight(repo: Repo, branch: String, destDir: String, includeRoot: Boolean) {
        job?.cancel()
        job = scope.launch {
            _state.update { it.copy(busy = Busy.Checking, outcome = null) }
            try {
                val dest = destOrThrow(destDir)
                val st = _state.value
                val (remoteMap, truncated) = loadRemote(repo, branch)
                val updated = withContext(Dispatchers.IO) {
                    st.items.map { item ->
                        if (!item.selected || item.tooLarge) return@map item.copy(remote = RemoteState.Unknown, overwrite = false)
                        val path = finalPath(item, dest, includeRoot, st.rootName)
                        val remoteSha = remoteMap[path]
                        val state = when {
                            remoteSha == null -> RemoteState.New
                            else -> {
                                val local = GitHash.blobSha(openSource(item.source).use { it.readBytes() })
                                if (local == remoteSha) RemoteState.Same else RemoteState.Different
                            }
                        }
                        item.copy(remote = state, overwrite = false)
                    }
                }
                _state.update {
                    it.copy(items = updated, busy = null, treeTruncated = truncated,
                        checkKey = checkKey(repo.fullName, branch, destDir, includeRoot))
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(busy = null) }
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(busy = null, outcome = Outcome.Failure(e)) }
            }
        }
    }

    private suspend fun loadRemote(repo: Repo, branch: String): Pair<Map<String, String>, Boolean> {
        return try {
            val head = api.branchHead(repo.owner, repo.name, branch.trim())
                ?: api.branchHead(repo.owner, repo.name, repo.defaultBranch)
                ?: return emptyMap<String, String>() to false
            val tree = api.commitTreeSha(repo.owner, repo.name, head)
            api.recursiveTree(repo.owner, repo.name, tree)
        } catch (e: GitHubException) {
            if (e.isEmptyRepository) emptyMap<String, String>() to false else throw e
        }
    }

    // ------------------------------------------------------------------ upload

    fun upload(repo: Repo, branch: String, destDir: String, includeRoot: Boolean, message: String, identity: GitIdentity) {
        job?.cancel()
        job = scope.launch {
            _state.update { it.copy(busy = Busy.Uploading, outcome = null, progress = null) }
            try {
                if (identity.issues().isNotEmpty()) throw UploadException(UploadException.Code.InvalidIdentity)
                if (message.isBlank()) throw UploadException(UploadException.Code.EmptyMessage)
                val dest = destOrThrow(destDir)
                val st = _state.value
                val chosen = st.items.filter {
                    it.selected && !it.tooLarge && it.remote != RemoteState.Same &&
                        (it.remote != RemoteState.Different || it.overwrite)
                }
                if (chosen.isEmpty()) throw UploadException(UploadException.Code.NothingToUpload)
                val files = chosen.map { item ->
                    UploadFile(finalPath(item, dest, includeRoot, st.rootName)) { openSource(item.source) }
                }
                val result = GitUploader.upload(
                    api, repo.owner, repo.name, branch.trim(), repo.defaultBranch,
                    files, message.trim(), identity.toCommitIdentity()
                ) { p -> _state.update { it.copy(progress = p) } }
                _state.update {
                    it.copy(busy = null, progress = null, checkKey = null, outcome = Outcome.Success(result.htmlUrl, files.size))
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(busy = null, progress = null, outcome = Outcome.Cancelled) }
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(busy = null, progress = null, outcome = Outcome.Failure(e)) }
            }
        }
    }
}
