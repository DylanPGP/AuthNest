package com.authnest.app

import android.app.Application
import android.content.Context
import com.authnest.app.data.Session
import com.authnest.app.data.github.GitHubApi
import com.authnest.app.data.prefs.SettingsStore
import com.authnest.app.data.secure.TokenStore
import com.authnest.app.data.upload.UploadController
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container. No logging interceptor is installed on purpose: requests carry the token. */
class AppContainer(context: Context) {
    val settings = SettingsStore(context)
    val tokens = TokenStore(context)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    val api = GitHubApi(http) { tokens.read() }
    val session = Session(api, tokens)
    val upload = UploadController(context.applicationContext, api)
}

class AuthNestApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.session.start()
    }
}
