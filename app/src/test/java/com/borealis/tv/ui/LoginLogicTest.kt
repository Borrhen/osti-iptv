package com.borealis.tv.ui

import com.borealis.tv.ui.login.LoginLogic
import com.borealis.tv.xtream.LoginResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LoginLogicTest {
    @Test fun blankServerGivesError() {
        assertEquals("Entre l'adresse du serveur", LoginLogic.validate("  ", "u", "p")?.message)
    }

    @Test fun blankUserAndPasswordGiveErrors() {
        assertEquals("Entre ton nom d'utilisateur", LoginLogic.validate("h", "", "p")?.message)
        assertEquals("Entre ton mot de passe", LoginLogic.validate("h", "u", "")?.message)
    }

    @Test fun validInputGivesNoError() {
        assertNull(LoginLogic.validate("my.host:8080", "u", "p"))
    }

    @Test fun everyLoginResultHasItsFrenchMessage() {
        assertEquals("Identifiants incorrects", LoginLogic.message(LoginResult.BadCredentials))
        assertEquals("Abonnement expiré", LoginLogic.message(LoginResult.Expired))
        assertEquals("Serveur injoignable", LoginLogic.message(LoginResult.Unreachable("timeout")))
        assertEquals("Ce serveur ne répond pas comme un serveur Xtream", LoginLogic.message(LoginResult.NotXtream))
        assertNotNull(LoginLogic.message(LoginResult.Ok("http://h")))
    }
}
