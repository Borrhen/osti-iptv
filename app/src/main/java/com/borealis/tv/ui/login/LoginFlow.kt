package com.borealis.tv.ui.login

import android.net.Uri
import com.borealis.tv.AppContainer
import com.borealis.tv.data.RefreshResult
import com.borealis.tv.model.Account
import com.borealis.tv.xtream.LoginResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

sealed interface LoginOutcome {
    data class Success(val account: Account) : LoginOutcome
    data class Failure(val message: String) : LoginOutcome
}

/**
 * Validate, log in, store the account and password, load the catalogue. A list that is already known is updated in place
 * (new password for instance), so its favourites, positions and filters stay. On failure nothing changes.
 */
object LoginFlow {
    suspend fun run(c: AppContainer, server: String, user: String, pass: String, onProgress: (String) -> Unit = {}, onDetail: (Float, Long) -> Unit = { _, _ -> }): LoginOutcome = withContext(Dispatchers.IO) {
        LoginLogic.validate(server, user, pass)?.let { return@withContext LoginOutcome.Failure(it.message) }
        onProgress("Connexion au serveur…")
        val r = c.client.login(server, user.trim(), pass)
        if (r !is LoginResult.Ok) return@withContext LoginOutcome.Failure(LoginLogic.message(r))

        val known = LoginLogic.existing(c.user.accounts(), r.server, user.trim())
        val acc = known ?: c.user.addAccount(Uri.parse(r.server).host ?: r.server, r.server, user.trim())
        val previousPass = known?.let { c.vault.get(it.id) }
        c.vault.put(acc.id, pass)
        fun undo() {
            if (known == null) { c.user.removeAccount(acc.id); c.vault.remove(acc.id) }
            else if (previousPass != null) c.vault.put(acc.id, previousPass)
        }
        val refreshed = try {
            c.catalog.refresh(acc, pass, onProgress, onDetail)
        } catch (e: CancellationException) { // cancelled with "Back": nothing half-saved
            withContext(NonCancellable) { undo() }
            throw e
        }
        when (refreshed) {
            is RefreshResult.Done -> {
                c.settings.setActive(acc.id)
                LoginOutcome.Success(acc)
            }
            is RefreshResult.Failed -> {
                undo()
                LoginOutcome.Failure("Impossible de charger le catalogue : ${refreshed.message}")
            }
        }
    }
}
