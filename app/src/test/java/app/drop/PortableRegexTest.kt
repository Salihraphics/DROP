package app.drop

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.0 brief, Template Studio: 0.9.0 crashed on phones when a template was tapped. Android runs
 * regular expressions on ICU, which refuses a `{` or `}` that isn't part of a repetition such as
 * `{2}` or a `\p{…}` class, while the JVM that runs these tests accepts it. So no JVM test caught
 * it. This reads every regular expression written in DROP's source and checks it the ICU way.
 */
class PortableRegexTest {
    private val sourceRoot = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }

    /** Kotlin string literals passed to Regex(…), toRegex() or Pattern.compile(…). */
    private fun patterns(): List<Pair<String, String>> {
        val call = Regex("""(?:Regex|Pattern\.compile)\(\s*("""+"\"\"\""+"""[\s\S]*?"""+"\"\"\""+"""|"(?:\\.|[^"\\])*+")""")
        val ext = Regex("""("(?:\\.|[^"\\])*+"|"""+"\"\"\""+"""[\s\S]*?"""+"\"\"\""+""")\s*\.toRegex\(""")
        return sourceRoot.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            (call.findAll(text) + ext.findAll(text)).mapNotNull { m -> literal(m.groupValues[1])?.let { file.name to it } }
        }.toList()
    }

    /** The pattern a literal stands for, or null when it is built from interpolated values. */
    private fun literal(source: String): String? {
        if (source.startsWith("\"\"\"")) {
            val body = source.removeSurrounding("\"\"\"")
            return if (Regex("""\$[{A-Za-z_]""").containsMatchIn(body.replace("\${'$'}", ""))) null else body.replace("\${'$'}", "$")
        }
        val body = source.removeSurrounding("\"")
        val out = StringBuilder()
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            if (ch == '$' && i + 1 < body.length && (body[i + 1] == '{' || body[i + 1].isLetter() || body[i + 1] == '_')) return null
            if (ch == '\\' && i + 1 < body.length) {
                when (val n = body[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'r' -> out.append('\r')
                    'b' -> out.append('\b')
                    'u' -> {
                        out.append(body.substring(i + 2, i + 6).toInt(16).toChar())
                        i += 4
                    }
                    else -> out.append(n)
                }
                i += 2
                continue
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    /** Problems ICU would raise for braces in [pattern]; empty when it is portable. */
    private fun icuBraceProblems(pattern: String): List<Int> {
        val problems = mutableListOf<Int>()
        var i = 0
        var inClass = 0
        while (i < pattern.length) {
            val ch = pattern[i]
            when {
                ch == '\\' -> {
                    val next = pattern.getOrNull(i + 1)
                    // \p{…}, \P{…}, \N{…} and \x{…} take their braces with them.
                    if (next in listOf('p', 'P', 'N', 'x') && pattern.getOrNull(i + 2) == '{') {
                        val close = pattern.indexOf('}', i + 3)
                        if (close < 0) problems += i
                        i = if (close < 0) pattern.length else close + 1
                    } else {
                        i += 2
                    }
                    continue
                }
                ch == '[' -> inClass++
                ch == ']' && inClass > 0 -> inClass--
                inClass > 0 -> Unit
                ch == '{' -> {
                    val m = Regex("""\{\d+(,\d*)?}""").matchAt(pattern, i)
                    if (m == null || i == 0) {
                        problems += i
                    } else {
                        i = m.range.last + 1
                        continue
                    }
                }
                ch == '}' -> problems += i
            }
            i++
        }
        return problems
    }

    @Test
    fun theCheckRecognisesTheBraceThatCrashedTemplates() {
        assertTrue(icuBraceProblems("{{date}}").isNotEmpty())
        assertTrue(icuBraceProblems("x}").isNotEmpty())
        assertTrue(icuBraceProblems("""\{\{\s*(date|time|title)\s*\}\}""").isEmpty())
        assertTrue(icuBraceProblems("""\p{L}{2,}[{}]a{3}""").isEmpty())
        assertTrue(icuBraceProblems("""a{2,""").isNotEmpty())
    }

    @Test
    fun everyRegularExpressionInDropRunsOnAndroid() {
        val all = patterns()
        assertTrue("found ${all.size} patterns", all.size >= 30)
        val bad = all.filter { (_, p) -> icuBraceProblems(p).isNotEmpty() }
        assertTrue("Not portable to Android's ICU: $bad", bad.isEmpty())
        // And every one compiles.
        all.forEach { (file, p) -> runCatching { Regex(p) }.onFailure { throw AssertionError("$file: $p", it) } }
    }
}
