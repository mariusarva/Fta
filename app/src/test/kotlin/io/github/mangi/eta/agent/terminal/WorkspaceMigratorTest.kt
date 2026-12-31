package io.github.mangi.eta.agent.terminal

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceMigratorTest {

    @Test
    fun migrationWorkDirUsesAppCacheDirectory() {
        val cache = File("/data/data/io.github.spfn.eta/cache")

        val dir = WorkspaceMigrator.migrationWorkDir(cache)

        assertEquals("/data/data/io.github.spfn.eta/cache/eta-migrate-list", dir.path)
        assertFalse(dir.path.contains("/data/local/tmp"))
    }

    @Test
    fun launchCommandRunsScriptThroughExplicitRootSu() {
        val script = "/data/data/io.github.spfn.eta/cache/eta-migrate-list/run.sh"

        val cmd = WorkspaceMigrator.migrationScriptLaunchCommand(script)

        assertEquals(
            "setsid su -mm -c 'sh '\\''$script'\\''' >/dev/null 2>&1 & echo STARTED",
            cmd,
        )
        assertTrue(cmd.startsWith("setsid su "))
        assertTrue(cmd.contains("-c 'sh '\\''"))
        assertFalse(cmd.contains("/data/local/tmp" + "/eta-migrate-list"))
    }

    @Test
    fun classifyDeleteResultGoneIsSuccess() {
        assertEquals(null, WorkspaceMigrator.classifyDeleteResult("/data/local/tmp/old", "@GONE\n"))
    }

    @Test
    fun classifyDeleteResultEmptyRemainderIsSuccessMarker() {
        assertEquals(
            "EMPTY_REMAINDER:/data/local/tmp/old",
            WorkspaceMigrator.classifyDeleteResult("/data/local/tmp/old", "rm: cannot remove\n@EMPTY\n"),
        )
    }

    @Test
    fun classifyDeleteResultStillIsFailure() {
        assertEquals(
            "Permission denied\n@STILL",
            WorkspaceMigrator.classifyDeleteResult("/data/local/tmp/old", "Permission denied\n@STILL\n"),
        )
        assertEquals(
            "DELETE_FAILED",
            WorkspaceMigrator.classifyDeleteResult("/data/local/tmp/old", "   "),
        )
    }

    @Test
    fun launchCommandEscapesSingleQuoteInScriptPath() {
        val cmd = WorkspaceMigrator.migrationScriptLaunchCommand("/tmp/a'b/run.sh")

        assertTrue(cmd.startsWith("setsid su -mm -c '"))
        assertTrue(cmd.contains("'\\''"))
        assertTrue(cmd.endsWith(" >/dev/null 2>&1 & echo STARTED"))
    }
}
