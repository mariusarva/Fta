package io.github.mangi.eta.agent.magpie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Magpie 模块包更新渠道：CNB 优先的纯函数测试，不发网络请求。 */
class MagpieUpdateChannelTest {

    private fun htmlWith(assetsJson: String): String {
        val next = """
            {"props":{"pageProps":{"initialState":{"slug":{"repo":{"releases":{
              "list":{"data":{"releases":[{"tag_ref":"refs/tags/v2.6.3","is_draft":false,"is_prerelease":false,
              "assets":$assetsJson}]}}
            }}}}}}}
        """.trimIndent()
        return "<html><body><script id=\"__NEXT_DATA__\" type=\"application/json\">$next</script></body></html>"
    }

    @Test
    fun parsesReleaseWithUpdateJsonAndZip() {
        val html = htmlWith("""[{"name":"update.json"},{"name":"magpie-v2.6.3.zip"}]""")
        val list = MagpieInstaller.parseCnbReleases(html)
        assertEquals(1, list.size)
        val rel = list.first()
        assertEquals("v2.6.3", rel.tag)
        assertEquals(
            "https://cnb.cool/fta-fork/magpie/-/releases/download/v2.6.3/update.json",
            rel.updateJsonUrl,
        )
        assertEquals(
            "https://cnb.cool/fta-fork/magpie/-/releases/download/v2.6.3/magpie-v2.6.3.zip",
            rel.zipUrl,
        )
    }

    @Test
    fun recognizesReleaseWithoutUpdateJsonAsset() {
        val html = htmlWith("""[{"name":"magpie-v2.6.3.zip"}]""")
        val list = MagpieInstaller.parseCnbReleases(html)
        assertEquals(1, list.size)
        val rel = list.first()
        assertEquals("v2.6.3", rel.tag)
        assertNull(rel.updateJsonUrl)
        assertEquals(
            "https://cnb.cool/fta-fork/magpie/-/releases/download/v2.6.3/magpie-v2.6.3.zip",
            rel.zipUrl,
        )
        // 没有 update.json 资产时仍优先 CNB zip 直链
        assertEquals(
            rel.zipUrl,
            MagpieInstaller.chooseZipUrl(rel.zipUrl, "https://github.com/mariusarva/magpie/releases/download/v2.6.3/magpie-v2.6.3.zip"),
        )
    }

    @Test
    fun prefersCnbZipOverUpdateJsonZip() {
        assertEquals(
            "https://cnb.cool/fta-fork/magpie/-/releases/download/v2.6.3/magpie-v2.6.3.zip",
            MagpieInstaller.chooseZipUrl(
                "https://cnb.cool/fta-fork/magpie/-/releases/download/v2.6.3/magpie-v2.6.3.zip",
                "https://github.com/mariusarva/magpie/releases/download/v2.6.3/magpie-v2.6.3.zip",
            ),
        )
    }

    @Test
    fun fallsBackToGithubThenFallbackZip() {
        val gh = "https://github.com/mariusarva/magpie/releases/download/v2.6.3/magpie-v2.6.3.zip"
        assertEquals(gh, MagpieInstaller.chooseZipUrl(null, gh))
        assertEquals(gh, MagpieInstaller.chooseZipUrl("  ", gh))
        assertEquals(MagpieInstaller.FALLBACK_ZIP, MagpieInstaller.chooseZipUrl(null, null))
        assertEquals(MagpieInstaller.FALLBACK_ZIP, MagpieInstaller.chooseZipUrl("", "", MagpieInstaller.FALLBACK_ZIP))
    }

    @Test
    fun skipsDraftsAndPrereleases() {
        val next = """
            {"props":{"pageProps":{"initialState":{"slug":{"repo":{"releases":{
              "list":{"data":{"releases":[
                {"tag_ref":"refs/tags/v2.7.0","is_draft":false,"is_prerelease":true,"assets":[{"name":"magpie-v2.7.0.zip"}]},
                {"tag_ref":"refs/tags/v2.6.4","is_draft":true,"is_prerelease":false,"assets":[{"name":"magpie-v2.6.4.zip"}]},
                {"tag_ref":"refs/tags/v2.6.3","is_draft":false,"is_prerelease":false,"assets":[{"name":"magpie-v2.6.3.zip"}]}
              ]}}
            }}}}}}}
        """.trimIndent()
        val html = "<script id=\"__NEXT_DATA__\">$next</script>"
        val list = MagpieInstaller.parseCnbReleases(html)
        assertEquals(1, list.size)
        assertEquals("v2.6.3", list.first().tag)
    }

    @Test
    fun returnsEmptyWithoutNextData() {
        assertTrue(MagpieInstaller.parseCnbReleases("<html><body>no data</body></html>").isEmpty())
    }
}
