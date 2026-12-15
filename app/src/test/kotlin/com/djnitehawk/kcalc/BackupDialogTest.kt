package com.djnitehawk.kcalc

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupDialogTest : ComposeTest() {
    @Test
    fun backupIsOptInFromTheBudgetMenu() {
        val host = BudgetHost(BudgetStore.get(app), testCalc())
        compose.setContent { host.Content() }
        menu("Backup & Restore")
        compose.onNodeWithText("Connect Google Drive").assertIsEnabled()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Connect Google Drive").assertDoesNotExist()
    }

    @Test
    fun existingBackupRequiresConfirmationBeforeEitherSideCanBeReplaced() {
        MockWebServer().use { server ->
            server.start()
            val backup = BackupStore(app) { DriveBackup("token", server.url("/").toString().trimEnd('/')) }
            val budget = BudgetStore.get(app)
            val calc = testCalc()
            val file = """{"id":"old","modifiedTime":"2026-12-01T13:55:00.000Z","md5Checksum":"abc"}"""
            repeat(2) { server.enqueue(MockResponse.Builder().body("""{"files":[$file]}""").build()) }
            runBlocking { backup.connect("user@example.com") }
            compose.setContent {
                TestTheme { BackupDialog(backup, budget, calc, onRestored = {}, onDismiss = {}) }
            }
            compose.waitUntil(5000) { server.requestCount == 2 }
            compose.waitUntil(5000) { runCatching { compose.onNodeWithText("Back Up Now").assertIsEnabled() }.isSuccess }
            compose.onNodeWithText("Back Up Now").performScrollTo().performClick()
            compose.onNodeWithText("Replace Backup?").assertExists()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithContentDescription("Automatic Backup").performClick()
            compose.onNodeWithText("Replace Backup?").assertExists()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Restore Backup").performScrollTo().performClick()
            compose.onNodeWithText("Restore Backup?").assertExists()
            compose.onNodeWithText("Cancel").performClick()
            compose.waitForIdle()
            assertEquals(2, server.requestCount)
        }
    }
}
