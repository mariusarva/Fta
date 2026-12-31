package io.github.mangi.eta.agent.magpie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** magpie.service 两种 cmdline tr 超时补丁（\n+head 变体 / 空格变体）与 service.sh 看门狗 environ tr 超时的纯函数测试。 */
class MagpieInstallerTrTimeoutTest {

    /** 真实 v2.6.4 scripts/magpie.service 的三处 cmdline tr：$_p / $pid 为 \n+head 变体，$1 为空格变体。 */
    private fun sampleService(): String = listOf(
        "#!/system/bin/sh",
        "magpie_pid() {",
        "  for _p in \$(pidof magpie 2>/dev/null); do",
        "    [ -r \"/proc/\$_p/cmdline\" ] || continue",
        "    case \"\$(tr '\\0' '\\n' < \"/proc/\$_p/cmdline\" 2>/dev/null | head -n 1)\" in",
        "      */magpie|magpie) echo \"\$_p\"; return 0 ;;",
        "    esac",
        "  done",
        "  return 1",
        "}",
        "running() {",
        "  if [ -f \"\$PIDFILE\" ]; then",
        "    pid=\$(cat \"\$PIDFILE\" 2>/dev/null)",
        "    if [ -r \"/proc/\$pid/cmdline\" ]; then",
        "      case \"\$(tr '\\0' '\\n' < \"/proc/\$pid/cmdline\" 2>/dev/null | head -n 1)\" in",
        "        */magpie|magpie) echo \"\$pid\"; return 0 ;;",
        "      esac",
        "    fi",
        "  fi",
        "  return 1",
        "}",
        "legacy_kind() {",
        "  case \"\$1\" in ''|*[!0-9]*) return 1 ;; esac",
        "  [ -r \"/proc/\$1/cmdline\" ] || return 1",
        "  _cl=\$(tr '\\0' ' ' < \"/proc/\$1/cmdline\" 2>/dev/null)",
        "  case \"\$_cl\" in *listen-address=::1*) echo dnsmasq; return 0 ;; esac",
        "  return 1",
        "}",
        "",
    ).joinToString("\n")

    @Test
    fun patchesBothTrVariantsAndInjectsHelpers() {
        val out = MagpieInstaller.patchServiceScriptTrTimeout(sampleService())
        assertTrue(out.contains("case \"\$(_cmdline \"\$_p\")\" in"))
        assertTrue(out.contains("case \"\$(_cmdline \"\$pid\")\" in"))
        assertTrue(out.contains("_cl=\$(_cmdline_all \"\$1\")"))
        assertTrue(out.contains("_cmdline() {"))
        assertTrue(out.contains("_cmdline_all() {"))
        assertTrue(
            out.contains(
                "timeout 2 /system/bin/toybox tr '\\0' '\\n' < \"/proc/\$1/cmdline\" 2>/dev/null | head -n 1",
            ),
        )
        assertTrue(
            out.contains(
                "timeout 2 /system/bin/toybox tr '\\0' ' ' < \"/proc/\$1/cmdline\" 2>/dev/null",
            ),
        )
        assertTrue(out.contains("Fta tr 超时"))
        assertTrue(out.indexOf("_cmdline() {") < out.indexOf("magpie_pid() {"))
        assertTrue(out.indexOf("_cmdline_all() {") < out.indexOf("magpie_pid() {"))
        assertFalse(out.contains("\$(tr '"))
        // 幂等：二次调用结果不变
        assertEquals(out, MagpieInstaller.patchServiceScriptTrTimeout(out))
    }

    @Test
    fun leavesTextWithoutTrUntouched() {
        val plain = "#!/system/bin/sh\necho hi\n"
        assertEquals(plain, MagpieInstaller.patchServiceScriptTrTimeout(plain))
    }

    @Test
    fun insertsHelpersAfterShebangWhenNoMagpiePid() {
        val text = "#!/system/bin/sh\n_cl=\$(tr '\\0' ' ' < \"/proc/\$1/cmdline\" 2>/dev/null)\n"
        val out = MagpieInstaller.patchServiceScriptTrTimeout(text)
        val lines = out.lines()
        assertEquals("#!/system/bin/sh", lines[0])
        assertTrue(lines.any { it == "_cmdline() {" })
        assertTrue(lines.any { it == "_cmdline_all() {" })
        assertTrue(out.contains("_cl=\$(_cmdline_all \"\$1\")"))
    }

    @Test
    fun supportsBracedVariableSyntax() {
        val text =
            "#!/system/bin/sh\n" +
                "_cl=\$(tr '\\0' ' ' < \"/proc/\${pid}/cmdline\" 2>/dev/null)\n" +
                "a=\$(tr '\\0' '\\n' < \"/proc/\${_p}/cmdline\" 2>/dev/null | head -n 1)\n"
        val out = MagpieInstaller.patchServiceScriptTrTimeout(text)
        assertTrue(out.contains("_cl=\$(_cmdline_all \"\${pid}\")"))
        assertTrue(out.contains("a=\$(_cmdline \"\${_p}\")"))
    }

    @Test
    fun upgradesWatchdogEnvironTrToTimeout() {
        val oldLine =
            "        _mb=\$(tr '\\0' '\\n' < \"/proc/\$_mpid/environ\" 2>/dev/null | sed -n 's/^MAGPIE_BUN=//p' | head -1)"
        val upgraded = MagpieInstaller.patchServiceWatchdogTrTimeout(oldLine)
        assertTrue(
            upgraded.contains(
                "\$(timeout 2 /system/bin/toybox tr '\\0' '\\n' < \"/proc/\$_mpid/environ\" 2>/dev/null",
            ),
        )
        assertFalse(upgraded.contains("\$(tr '\\0' '\\n' < \"/proc/\$_mpid/environ\""))
        // 已是新行 → 不变
        assertEquals(upgraded, MagpieInstaller.patchServiceWatchdogTrTimeout(upgraded))
    }
}
