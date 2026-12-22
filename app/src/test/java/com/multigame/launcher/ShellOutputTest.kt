package com.multigame.launcher

import com.multigame.launcher.shizuku.ShellOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellOutputTest {

    @Test
    fun parsesPmListUsers() {
        val text = """
            Users:
            	UserInfo{0:Owner:c13} running
            	UserInfo{10:Work profile:1030} running
            	UserInfo{150:Secure Folder:a: b:1031}
        """.trimIndent()
        val users = ShellOutput.users(text)
        assertEquals(3, users.size)
        assertEquals(ShellOutput.UserLine(0, "Owner", true), users[0])
        assertEquals(ShellOutput.UserLine(10, "Work profile", true), users[1])
        assertEquals(150, users[2].id)
        assertEquals("Secure Folder:a: b", users[2].name)
        assertFalse(users[2].running)
    }

    @Test
    fun ignoresNonUserLines() {
        assertTrue(ShellOutput.users("Error: something\n").isEmpty())
    }

    @Test
    fun packageListNeedsExactName() {
        val text = "package:com.roblox.client.vnext\npackage:com.roblox.client\n"
        assertTrue(ShellOutput.hasPackage(text, "com.roblox.client"))
        assertFalse(ShellOutput.hasPackage("package:com.roblox.client.vnext", "com.roblox.client"))
        assertFalse(ShellOutput.hasPackage("", "com.roblox.client"))
    }

    @Test
    fun installExistingResults() {
        assertTrue(ShellOutput.installOk("Package com.roblox.client installed for user: 10"))
        val blocked = "Exception occurred while executing 'install-existing':\n" +
            "java.lang.SecurityException: Shell does not have permission to access user 10"
        assertFalse(ShellOutput.installOk(blocked))
        assertTrue(ShellOutput.shellBlocked(blocked))
        assertFalse(ShellOutput.shellBlocked("Package com.roblox.client installed for user: 10"))
    }

    @Test
    fun amStartResults() {
        assertTrue(ShellOutput.startOk("Starting: Intent { act=android.intent.action.MAIN cmp=com.roblox.client/.Main }"))
        assertTrue(
            ShellOutput.startOk(
                "Starting: Intent { cmp=com.roblox.client/.Main }\n" +
                    "Warning: Activity not started, its current task has been brought to the front",
            ),
        )
        assertFalse(ShellOutput.startOk("Starting: Intent { }\nError: Activity class {x/y} does not exist."))
        assertFalse(ShellOutput.startOk("java.lang.SecurityException: Permission Denial: starting Intent"))
        assertFalse(ShellOutput.startOk(""))
        assertTrue(ShellOutput.unknownOption("Error: Unknown option: --windowingMode"))
    }

    @Test
    fun userIdFromHandle() {
        assertEquals(10, ShellOutput.userIdFrom("UserHandle{10}"))
        assertEquals(0, ShellOutput.userIdFrom("UserHandle{0}"))
        assertNull(ShellOutput.userIdFrom("nothing"))
    }

    @Test
    fun briefKeepsTheEnd() {
        assertEquals("abc", ShellOutput.brief("  abc \n"))
        val long = "x".repeat(50) + "END"
        val b = ShellOutput.brief(long, 10)
        assertTrue(b.startsWith("…"))
        assertTrue(b.endsWith("END"))
    }

    @Test
    fun headlineKeepsTheErrorNotTheStackTrace() {
        val text = """
            Exception occurred while executing 'install-existing':
            java.lang.SecurityException: Shell does not have permission to access user 10
             com.android.server.am.ActivityManagerService.handleIncomingUser:16120
            	at com.android.server.am.UserController.handleIncomingUser(UserController.java:3034)
            	at android.os.Binder.execTransactInternal(Binder.java:1514)
            	at android.os.Binder.execTransact(Binder.java:1454)
        """.trimIndent()
        val h = ShellOutput.headline(text)
        assertTrue(h.startsWith("Exception occurred while executing 'install-existing'"))
        assertTrue(h.contains("Shell does not have permission to access user 10"))
        assertFalse(h.contains("Binder.java"))
        assertTrue(ShellOutput.shellBlocked(text))
    }

    @Test
    fun headlineOfShortOutputIsTheOutput() {
        assertEquals("Package com.roblox.client installed for user: 10",
            ShellOutput.headline("Package com.roblox.client installed for user: 10\n"))
        assertEquals("", ShellOutput.headline("  \n\n"))
        val long = "x".repeat(50)
        val h = ShellOutput.headline(long, 20)
        assertEquals(20, h.length)
        assertTrue(h.endsWith("…"))
    }
}
