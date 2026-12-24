package ai.antigem.data.local

import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** Package names are fixed here. No user input or localized string is interpolated into a shell command. */
enum class TermuxTool(val packages: String, val core: Boolean = false, val default: Boolean = true) {
    GIT("git", core = true),
    ZSH("zsh", core = true),
    SEARCH("ripgrep", core = true),
    SSH("openssh", core = true),
    ARCHIVES("zip unzip", core = true),
    PYTHON("python python-pip"),
    NODE("nodejs-lts npm"),
    CLANG("clang make"),
    API("termux-api"),
    GO("golang", default = false),
    RUST("rust", default = false),
    JAVA("openjdk-21", default = false);

    companion object {
        val required: Set<TermuxTool> = entries.filter { it.core }.toSet()
        val recommended: Set<TermuxTool> = entries.filter { it.core || it.default }.toSet()

        /** Pre-selected tools on the setup screen: on small-memory phones the heavy native toolchain stays opt-in. */
        fun recommendedFor(context: Context): Set<TermuxTool> =
            if (ai.antigem.data.files.DeviceMemory.tier(context) == ai.antigem.data.files.DeviceMemory.Tier.FULL) recommended
            else recommended - CLANG
    }
}

enum class PackageStep {
    UPGRADE, INSTALL, VERIFY, ZSH, FINISH;

    val title get() = when (this) {
        UPGRADE -> L.onboarding.packages.upgrade
        INSTALL -> L.onboarding.packages.install
        VERIFY -> L.onboarding.packages.verify
        ZSH -> L.onboarding.packages.configureZsh
        FINISH -> L.onboarding.packages.finish
    }
}

internal object TermuxPackages {
    private val _terminal = MutableStateFlow<LocalPtySession?>(null)
    val terminal = _terminal.asStateFlow()

    // Outside usr and home. An interrupted extraction must never look like an installed runtime.
    fun pending(context: Context) = File(context.filesDir, ".termux-setup")

    fun close() {
        val previous = _terminal.value
        _terminal.value = null
        if (previous != null && !previous.isExited.value) previous.close()
    }

    fun preparePackageManager(context: Context) {
        TermuxRelocation.ensurePackageHooks(context)
        val prefix = LocalEnvironmentManager.getPrefixDir(context)
        if (!File(prefix, "bin/pkg").canExecute() ||
            !File(prefix, "etc/apt/apt.conf.d/99antigem-relocate").isFile ||
            !File(prefix, "libexec/antigem/relocate-debs").canExecute()
        ) throw IOException(L.onboarding.packages.hooksMissing)
    }

    suspend fun run(
        context: Context,
        plan: LocalInstallerState.Packages,
        onStep: (PackageStep) -> Unit
    ) {
        val dir = File(context.filesDir, "termux-setup-${UUID.randomUUID()}")
        if (!dir.mkdir()) throw IOException(L.local.environmentManager.installationError)
        try {
            val status = File(dir, "status")
            status.createNewFile()
            val profile = context.assets.open("bootstrap/zshrc").bufferedReader().use { it.readText() }
            File(dir, "zshrc").writeText(profile.replace("@PACKAGE@", context.packageName))
            val script = context.assets.open("bootstrap/install.sh").bufferedReader().use { it.readText() }
            val command = """
                setup='${dir.absolutePath}'
                repair=${if (plan.retry) "yes" else "no"}
                set -- ${plan.selected.joinToString(" ") { it.packages }}
            """.trimIndent() + "\n" + script
            preparePackageManager(context)

            val session = withContext(Dispatchers.Main) {
                close()
                LocalPtySession(
                    id = dir.name, initialTitle = L.onboarding.packages.terminal, context = context,
                    forceTermux = true, forceShell = "bash", preparedForChroot = false,
                    initialCommand = command, execShellAfterCommand = false, showExitNotice = false
                ).also { _terminal.value = it }
            }
            val lastActivity = java.util.concurrent.atomic.AtomicLong(android.os.SystemClock.elapsedRealtime())
            val onOutput: () -> Unit = { lastActivity.set(android.os.SystemClock.elapsedRealtime()) }
            session.addTextChangedListener(onOutput)
            val startupDeadline = android.os.SystemClock.elapsedRealtime() + 20_000
            // A hung mirror, stalled apt download or unanswered prompt used to leave progress spinning forever.
            // Bound silence (no status line AND no terminal output) once setup has begun; active installs never hit it.
            val stallTimeout = 8 * 60 * 1000L
            var seen = 0
            try {
                while (true) {
                    val exited = session.isExited.value
                    // Only act on complete records. A fast install may append several before the next poll.
                    val lines = status.readText().split('\n').dropLast(1)
                    for (line in lines.drop(seen)) {
                        seen++
                        onOutput()
                        if (line.startsWith("exit ")) {
                            val code = line.substringAfter(' ')
                            if (code == "0") return
                            throw IOException(if (code == "130") L.onboarding.packages.interrupted
                                else L.onboarding.packages.exitCode(code))
                        }
                        onStep(PackageStep.valueOf(line))
                    }
                    if (exited) throw IOException(L.onboarding.packages.closed)
                    val now = android.os.SystemClock.elapsedRealtime()
                    // Only bound the wait for Bash to start the script.
                    if (seen == 0 && now > startupDeadline) {
                        withContext(Dispatchers.Main) { session.close() }
                        throw IOException(L.onboarding.packages.closed)
                    }
                    if (seen > 0 && now - lastActivity.get() > stallTimeout) {
                        withContext(Dispatchers.Main) { session.close() }
                        throw IOException(L.onboarding.packages.stalled)
                    }
                    delay(250)
                }
            } finally {
                session.removeTextChangedListener(onOutput)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
