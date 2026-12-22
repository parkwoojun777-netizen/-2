package com.multigame.launcher.shizuku

/**
 * Reads what shell commands (pm, am, appops) print. Plain Kotlin, no Android
 * classes, so it is unit-tested on the JVM.
 */
object ShellOutput {

    data class UserLine(val id: Int, val name: String, val running: Boolean)

    // "UserInfo{10:Work profile:1030} running" (the name itself may contain ':').
    private val USER_LINE = Regex("""UserInfo\{(\d+):(.*):([0-9a-fA-F]+)\}(.*)""")
    private val USER_HANDLE = Regex("""UserHandle\{(-?\d+)\}""")

    /** Users listed by `pm list users`. */
    fun users(text: String): List<UserLine> = text.lineSequence().mapNotNull { line ->
        val m = USER_LINE.find(line) ?: return@mapNotNull null
        val id = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
        UserLine(id, m.groupValues[2].trim(), m.groupValues[4].contains("running"))
    }.toList()

    /** `pm list packages <filter>` lists every name that merely contains the filter. */
    fun hasPackage(text: String, pkg: String): Boolean =
        text.lineSequence().any { it.trim() == "package:$pkg" }

    /** `pm install-existing` succeeded ("Package x installed for user: 10"). */
    fun installOk(text: String): Boolean = text.contains("installed for user")

    /** The shell may not touch that user (DISALLOW_DEBUGGING_FEATURES is set there). */
    fun shellBlocked(text: String): Boolean =
        text.contains("Shell does not have permission") || text.contains("DISALLOW_DEBUGGING_FEATURES")

    /** This Android's `am start` doesn't know an option we passed. */
    fun unknownOption(text: String): Boolean =
        text.contains("Unknown option") || text.contains("Error: Unknown argument")

    /**
     * `am start` only prints "Starting: Intent {...}" when it works. "Warning:
     * Activity not started, its current task has been brought to the front" is
     * also fine: the running game was moved instead of started again.
     */
    fun startOk(text: String): Boolean {
        val bad = listOf("Error", "Exception", "Permission Denial", "does not exist", "Unable to")
        return text.contains("Starting:") && bad.none { text.contains(it) }
    }

    /** The user id inside UserHandle.toString(), e.g. "UserHandle{10}" -> 10. */
    fun userIdFrom(handle: String): Int? = USER_HANDLE.find(handle)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * What a command said, without its stack trace: the first few lines that
     * aren't "at ..." frames. For errors that is the exception and its message,
     * which [brief] (the end of the text) would cut off.
     */
    fun headline(text: String, maxChars: Int = 300): String {
        val lines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("at ") && !it.startsWith("... ") }
            .take(3)
            .toList()
        val joined = lines.joinToString(" / ")
        return if (joined.length <= maxChars) joined else joined.take(maxChars - 1).trimEnd() + "…"
    }

    /** Last lines of a long output, for messages and the diagnostics text. */
    fun brief(text: String, maxChars: Int = 400): String {
        val t = text.trim()
        if (t.length <= maxChars) return t
        return "…" + t.substring(t.length - maxChars).trimStart()
    }
}
