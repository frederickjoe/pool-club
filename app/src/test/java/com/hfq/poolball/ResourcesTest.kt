package com.hfq.poolball

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** 中英文资源一致性、占位符一致、所有 R.string 引用存在；不依赖 Android 运行时。 */
class ResourcesTest {
    private fun locate(path: String): File {
        val candidates = listOf(File(path), File("app/$path"))
        for (c in candidates) if (c.exists()) return c
        fail("找不到 $path（cwd=${File(".").absolutePath}）")
        throw IllegalStateException()
    }

    private fun parseStrings(file: File): Map<String, String> {
        val text = file.readText()
        val regex = Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        val map = LinkedHashMap<String, String>()
        for (m in regex.findAll(text)) {
            map[m.groupValues[1]] = m.groupValues[2]
        }
        return map
    }

    private fun placeholders(value: String): Set<String> =
        Regex("""%(\d+)\$[sd]""").findAll(value).map { it.value }.toSet()

    @Test
    fun englishAndChineseStringKeysMatchAndAreNonEmpty() {
        val en = parseStrings(locate("src/main/res/values/strings.xml"))
        val zh = parseStrings(locate("src/main/res/values-zh/strings.xml"))
        assertTrue("英文资源不应为空", en.size > 80)
        assertEquals("中英文 key 集合必须完全一致", en.keys, zh.keys)
        for (k in en.keys) {
            assertTrue("英文 $k 不能为空", en.getValue(k).isNotBlank())
            assertTrue("中文 $k 不能为空", zh.getValue(k).isNotBlank())
        }
    }

    @Test
    fun placeholdersMatchBetweenLanguages() {
        val en = parseStrings(locate("src/main/res/values/strings.xml"))
        val zh = parseStrings(locate("src/main/res/values-zh/strings.xml"))
        for (k in en.keys) {
            assertEquals("占位符不一致: $k", placeholders(en.getValue(k)), placeholders(zh.getValue(k)))
        }
    }

    @Test
    fun everyStringResourceReferencedInKotlinExists() {
        val en = parseStrings(locate("src/main/res/values/strings.xml")).keys
        val srcRoot = locate("src/main/java")
        val refs = LinkedHashSet<String>()
        srcRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            Regex("""R\.string\.([A-Za-z0-9_]+)""").findAll(f.readText()).forEach { refs.add(it.groupValues[1]) }
        }
        assertTrue("应扫描到大量字符串引用", refs.size > 60)
        val missing = refs.filter { it !in en }
        assertTrue("以下 R.string 引用缺少资源: $missing", missing.isEmpty())
    }

    @Test
    fun englishDefaultHasNoChineseTextAndChineseHasCjk() {
        val en = parseStrings(locate("src/main/res/values/strings.xml"))
        val zh = parseStrings(locate("src/main/res/values-zh/strings.xml"))
        val cjk = Regex("[\u4e00-\u9fff]")
        for ((k, v) in en) {
            // 英文默认资源里不应混入中文（语言名“简体中文”除外）
            if (k != "settings_language_zh") {
                assertTrue("英文资源 $k 出现中文: $v", !cjk.containsMatchIn(v))
            }
        }
        // 语言名 English 是英文专有名词，其余中文文案（除极少数纯符号项外）应包含汉字
        val withCjk = zh.count { cjk.containsMatchIn(it.value) }
        assertTrue("中文资源绝大多数应包含汉字：$withCjk/${zh.size}", withCjk >= zh.size - 5)
        assertEquals("English", zh.getValue("settings_language_en"))
        // 中文资源必须带 app_name、语言名与 8 号球
        assertTrue(zh.getValue("app_name").contains("桌球"))
        assertEquals("English", zh.getValue("settings_language_en"))
        assertEquals("简体中文", en.getValue("settings_language_zh"))
    }
}
