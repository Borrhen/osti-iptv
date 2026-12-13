package com.borealis.tv

import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.Db
import com.borealis.tv.data.Settings
import com.borealis.tv.data.UserRepository
import com.borealis.tv.data.Vault
import com.borealis.tv.xtream.XtreamClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Hand-made wiring (no DI framework). Everything that touches disk is `lazy` and must first be used from a
 * background dispatcher: StrictMode kills the debug app on main-thread I/O.
 */
class AppContainer(private val app: Application) {
    /** Lives as long as the process: refreshes started from Settings must survive leaving the screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(app)
    val client = XtreamClient()
    val db by lazy { Db(app) }
    val user by lazy { UserRepository(db) }
    val catalog by lazy { CatalogRepository(db, client, user) { app.cacheDir } }
    val vault by lazy { Vault(File(app.filesDir, "secure")) }
}

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
