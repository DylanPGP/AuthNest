package com.authnest.app.data

import com.authnest.app.data.github.ErrorKind
import com.authnest.app.data.github.GhUser
import com.authnest.app.data.github.GitHubApi
import com.authnest.app.data.github.GitHubException
import com.authnest.app.data.github.Repo
import com.authnest.app.data.secure.TokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Headers

sealed interface AuthState {
    object Checking : AuthState
    object SignedOut : AuthState
    object SignedIn : AuthState
}

enum class TokenKind { FineGrained, Classic, Unknown }

/** Only what GitHub actually tells us. Fine-grained permissions cannot be listed by the API. */
data class TokenInfo(val kind: TokenKind, val classicScopes: List<String>?, val expiresAt: String?)

class Session(private val api: GitHubApi, private val tokens: TokenStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _auth = MutableStateFlow<AuthState>(AuthState.Checking)
    val authState: StateFlow<AuthState> = _auth.asStateFlow()

    private val _user = MutableStateFlow<GhUser?>(null)
    val user: StateFlow<GhUser?> = _user.asStateFlow()

    private val _tokenInfo = MutableStateFlow<TokenInfo?>(null)
    val tokenInfo: StateFlow<TokenInfo?> = _tokenInfo.asStateFlow()

    private val _repos = MutableStateFlow<List<Repo>>(emptyList())
    val repos: StateFlow<List<Repo>> = _repos.asStateFlow()

    private val _loadingRepos = MutableStateFlow(false)
    val loadingRepos: StateFlow<Boolean> = _loadingRepos.asStateFlow()

    private val _reposError = MutableStateFlow<Throwable?>(null)
    val reposError: StateFlow<Throwable?> = _reposError.asStateFlow()

    fun start() {
        val token = tokens.read()
        if (token == null) { _auth.value = AuthState.SignedOut; return }
        scope.launch {
            try {
                val (user, headers) = api.getUser()
                publish(user, headers, token)
                _auth.value = AuthState.SignedIn
                refreshRepos()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GitHubException) {
                if (e.kind == ErrorKind.Unauthorized) { tokens.clear(); _auth.value = AuthState.SignedOut }
                else { _auth.value = AuthState.SignedIn; _reposError.value = e }
            }
        }
    }

    private fun publish(user: GhUser, headers: Headers, token: String) {
        _user.value = user
        val kind = when {
            token.startsWith("github_pat_") -> TokenKind.FineGrained
            token.startsWith("ghp_") -> TokenKind.Classic
            else -> TokenKind.Unknown
        }
        val scopes = headers["x-oauth-scopes"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
        _tokenInfo.value = TokenInfo(kind, scopes, headers["github-authentication-token-expiration"])
    }

    /** Validates against GitHub first; only a working token is stored. Throws GitHubException otherwise. */
    suspend fun connect(rawToken: String) {
        val token = rawToken.trim()
        val (user, headers) = api.getUser(token)
        tokens.save(token)
        publish(user, headers, token)
        _auth.value = AuthState.SignedIn
        scope.launch { refreshRepos() }
    }

    fun disconnect() {
        tokens.clear()
        _user.value = null
        _tokenInfo.value = null
        _repos.value = emptyList()
        _reposError.value = null
        _auth.value = AuthState.SignedOut
    }

    suspend fun refreshRepos() {
        _loadingRepos.value = true
        _reposError.value = null
        try {
            _repos.value = api.listRepos()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _reposError.value = e
            if (e is GitHubException && e.kind == ErrorKind.Unauthorized) disconnect()
        } finally {
            _loadingRepos.value = false
        }
    }

    fun refreshReposAsync() { scope.launch { refreshRepos() } }
}
