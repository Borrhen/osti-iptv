package com.borealis.tv.ui.login

import com.borealis.tv.model.Account
import com.borealis.tv.xtream.LoginResult

data class LoginError(val message: String)

object LoginLogic {
    fun validate(server: String, user: String, pass: String): LoginError? = when {
        server.isBlank() -> LoginError("Entre l'adresse du serveur")
        user.isBlank() -> LoginError("Entre ton nom d'utilisateur")
        pass.isEmpty() -> LoginError("Entre ton mot de passe")
        else -> null
    }

    /** The saved account for the same server and user, if any: logging in again updates it instead of creating a twin. */
    fun existing(accounts: List<Account>, server: String, user: String): Account? =
        accounts.firstOrNull { it.server.equals(server, ignoreCase = true) && it.user == user }

    fun message(r: LoginResult): String = when (r) {
        LoginResult.BadCredentials -> "Identifiants incorrects"
        LoginResult.Expired -> "Abonnement expiré"
        is LoginResult.Unreachable -> "Serveur injoignable"
        LoginResult.NotXtream -> "Ce serveur ne répond pas comme un serveur Xtream"
        is LoginResult.Ok -> "Connecté"
    }
}
