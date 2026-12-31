package io.github.mangi.eta.agent.terminal.linux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import io.github.mangi.eta.R

import org.junit.rules.TemporaryFolder
import io.github.mangi.eta.agent.terminal.LinuxExecutionBackend

class DebianEnvironmentInstallerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun artifactSelectionUsesPinnedTrixieIntegrityMetadata() {
        val artifact = DebianEnvironmentInstaller.artifactForAbis(
            listOf("armeabi-v7a", "arm64-v8a", "x86_64"),
        )

        requireNotNull(artifact)
        assertEquals("13", artifact.version)
        assertEquals("debian-trixie-aarch64-pd-v4.29.0.tar.xz", artifact.fileName)
        assertTrue(artifact.url.contains("termux/proot-distro/releases/download/v4.29.0"))
        assertEquals(3, artifact.preferredUrls.size)
        assertTrue(artifact.preferredUrls.first().startsWith("https://gh-proxy.com/"))
        assertTrue(artifact.preferredUrls.any { it.startsWith("https://ghfast.top/") })
        assertTrue(artifact.preferredUrls.any { it.startsWith("https://ghproxy.net/") })
        assertTrue(artifact.preferredUrls.all { it.contains(artifact.fileName) })
        assertEquals(64, artifact.sha256.length)
        assertEquals(35_409_704L, artifact.sizeBytes)
    }

    @Test
    fun unsupportedAbiDoesNotGuessAnArtifact() {
        assertNull(DebianEnvironmentInstaller.artifactForAbis(listOf("armeabi-v7a", "x86")))
    }

    @Test
    fun readinessUsesInstallerMarkerOnly() {
        val rootfs = temporaryFolder.newFolder("rootfs")
        val marker = File(rootfs, LinuxEnvironmentPaths.READY_MARKER)

        assertFalse(LinuxEnvironmentPaths.rootfsReady(rootfs.absolutePath))
        marker.writeText("version=13\n")
        assertTrue(LinuxEnvironmentPaths.rootfsReady(rootfs.absolutePath))
    }

    @Test
    fun baseToolsetContainsGlibcAndAgentEssentials() {
        val packages = DebianEnvironmentInstaller.AGENT_PACKAGES

        assertTrue(packages.containsAll(listOf("bash", "coreutils", "git", "jq", "ripgrep", "sqlite3", "xz-utils")))
        assertFalse(packages.contains("nodejs"))
        assertFalse(packages.contains("npm"))
        assertFalse(packages.contains("python3"))
        assertFalse(packages.contains("python3-pip"))
        assertEquals(packages.distinct(), packages)
    }

    @Test
    fun aptMirrorsKeepDomesticCandidatesBeforeOfficialFallback() {
        assertEquals(
            listOf("huawei", "ustc", "tuna", "official"),
            DebianEnvironmentInstaller.APT_MIRRORS.map { it.id },
        )
        val domestic = DebianEnvironmentInstaller.APT_MIRRORS.dropLast(1)
        assertTrue(domestic.all {
            it.archiveBaseUrl.startsWith("https://mirrors.") ||
                it.archiveBaseUrl.startsWith("https://repo.huaweicloud.com/")
        })
        assertTrue(domestic.all {
            it.securityBaseUrl.startsWith("https://mirrors.") ||
                it.securityBaseUrl.startsWith("https://repo.huaweicloud.com/")
        })
        assertEquals(
            "https://repo.huaweicloud.com/debian-security",
            DebianEnvironmentInstaller.APT_MIRRORS.first().securityBaseUrl,
        )
        assertEquals(
            "https://security.debian.org/debian-security",
            DebianEnvironmentInstaller.APT_MIRRORS.last().securityBaseUrl,
        )
        val script = DebianEnvironmentInstaller.aptMirrorScript()
        assertTrue(script.contains("apt-get -o Acquire::Retries=2"))
        assertTrue(script.contains("-o Acquire::http::Timeout=30"))
        assertTrue(script.contains("-o Acquire::https::Timeout=30"))
        assertTrue(script.contains("-o Acquire::ForceIPv4=true"))
        assertTrue(script.contains("timeout --kill-after=5s 120"))
        assertTrue(script.contains("timeout --kill-after=5s 600"))
        assertTrue(script.contains("eta_apt_update"))
        assertTrue(script.contains("eta_apt_install"))
        assertFalse(script.contains("__MIRROR_CASES__"))
        assertTrue(DebianEnvironmentInstaller.APT_NETWORK_CONFIG.contains("Acquire::http::Timeout \"30\";"))
        assertTrue(DebianEnvironmentInstaller.APT_NETWORK_CONFIG.contains("Acquire::ForceIPv4 \"true\";"))
        assertTrue(DebianEnvironmentInstaller.APT_NETWORK_CONFIG.contains("Acquire::Languages \"none\";"))
        assertTrue(DebianEnvironmentInstaller.APT_NETWORK_CONFIG.contains("APT::Sandbox::User \"root\";"))
        assertTrue(script.contains("repo.huaweicloud.com"))
        assertTrue(script.contains("mirrors.ustc.edu.cn"))
        assertTrue(script.contains("mirrors.tuna.tsinghua.edu.cn"))
        assertTrue(script.indexOf("repo.huaweicloud.com") < script.indexOf("mirrors.ustc.edu.cn"))
        assertTrue(script.indexOf("mirrors.ustc.edu.cn") < script.indexOf("mirrors.tuna.tsinghua.edu.cn"))
        assertTrue(script.indexOf("mirrors.tuna.tsinghua.edu.cn") < script.indexOf("security.debian.org"))
        assertFalse(script.contains("mirrors.aliyun.com"))
    }

    @Test
    fun aptMirrorScriptIsValidPosixShell() {
        val process = ProcessBuilder("sh", "-n").start()
        process.outputStream.use { output ->
            output.write(DebianEnvironmentInstaller.aptMirrorScript().toByteArray())
        }
        assertEquals(0, process.waitFor())
    }

    @Test
    fun launchFailuresAreSeparatedFromAptErrorsAndUseAllowlistedTags() {
        assertEquals(
            "mount_workspace_mkdir",
            io.github.mangi.eta.agent.terminal.linux.LinuxLaunchDiagnostics.extractFailureTag(
                125, "mkdir: failed\nETA_LINUX_MOUNT_FAILED:workspace_mkdir\n",
            ),
        )
        assertEquals(
            "launch_setup_failed",
            io.github.mangi.eta.agent.terminal.linux.LinuxLaunchDiagnostics.extractFailureTag(
                125, "ETA_LINUX_MOUNT_FAILED:evil_stage",
            ),
        )
        assertEquals(
            DebianEnvironmentInstaller.ToolsInstallFailure.StageFailure("LINUX_MOUNT_FAILED", R.string.linux_launch_mount_failed),
            DebianEnvironmentInstaller.classifyToolsInstallFailure(
                InstallerCommandResult(125, "ETA_LINUX_MOUNT_FAILED:dev_mount"),
                LinuxExecutionBackend.CHROOT,
            ),
        )
        assertEquals(
            DebianEnvironmentInstaller.ToolsInstallFailure.EnvironmentUnavailable,
            DebianEnvironmentInstaller.classifyToolsInstallFailure(
                InstallerCommandResult(127, "ETA_PROOT_UNAVAILABLE"),
                LinuxExecutionBackend.PROOT,
            ),
        )
        assertEquals(
            DebianEnvironmentInstaller.ToolsInstallFailure.StageFailure("APT_INSTALL_FAILED", R.string.linux_debian_install_failed),
            DebianEnvironmentInstaller.classifyToolsInstallFailure(
                InstallerCommandResult(100, "E: Unable to locate package"),
                LinuxExecutionBackend.CHROOT,
            ),
        )
    }
}
