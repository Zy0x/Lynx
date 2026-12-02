package com.noir.lynx.core.locale

import java.io.File
import java.util.regex.Pattern
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Enforces permanent 1:1 ID/EN string parity across XML resources and Kotlin lookup tables. */
class LocalizationParityTest {

    private fun resolveResRoot(): File =
        listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    private fun resolveLocaleJavaRoot(): File =
        listOf(
            File("src/main/java/com/noir/lynx/core/locale"),
            File("app/src/main/java/com/noir/lynx/core/locale")
        ).first { it.isDirectory }

    private fun loadStringMap(xmlFile: File): LinkedHashMap<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes.getNamedItem("name").nodeValue
            assertTrue("Duplicate <string name=\"$name\"> in ${xmlFile.path}", !map.containsKey(name))
            map[name] = node.textContent
        }
        return map
    }

    private fun loadPluralsSet(xmlFile: File): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("plurals")
        val set = LinkedHashSet<String>()
        for (i in 0 until nodes.length) {
            val name = nodes.item(i).attributes.getNamedItem("name").nodeValue
            assertTrue("Duplicate <plurals name=\"$name\"> in ${xmlFile.path}", set.add(name))
        }
        return set
    }

    @Test
    fun xmlStringAndPluralKeysAreStrictlyIdenticalAcrossDefaultIdAndEn() {
        val resRoot = resolveResRoot()
        val defMap = loadStringMap(File(resRoot, "values/strings.xml"))
        val idMap = loadStringMap(File(resRoot, "values-id/strings.xml"))
        val enMap = loadStringMap(File(resRoot, "values-en/strings.xml"))

        assertEquals(
            "Keys missing in values-id/strings.xml: ${defMap.keys - idMap.keys}",
            defMap.keys,
            idMap.keys
        )
        assertEquals(
            "Keys missing in values-en/strings.xml: ${defMap.keys - enMap.keys}",
            defMap.keys,
            enMap.keys
        )

        val defPlurals = loadPluralsSet(File(resRoot, "values/strings.xml"))
        val idPlurals = loadPluralsSet(File(resRoot, "values-id/strings.xml"))
        val enPlurals = loadPluralsSet(File(resRoot, "values-en/strings.xml"))
        assertEquals(defPlurals, idPlurals)
        assertEquals(defPlurals, enPlurals)
    }

    @Test
    fun englishTranslationsHaveMatchingPlaceholdersAndNoLeakedIndonesianStopwords() {
        val resRoot = resolveResRoot()
        val defMap = loadStringMap(File(resRoot, "values/strings.xml"))
        val enMap = loadStringMap(File(resRoot, "values-en/strings.xml"))

        val fmtSpec = Regex("%\\d+\\$[sdf]|%[sdf]")
        val leakedStopwords = Regex(
            """\b(yang|untuk|atau|tidak|pada|dengan|saat|agar|pengaturan|perangkat|bawaan|pulihkan|cadangan|jaringan|grafis|kustom|otomatis|harian|maksimal|simpan|hapus|batal|lanjutkan|pilihan|mesin|tampilan|warna|bahasa|notifikasi|ekspor|salin|keamanan|aplikasi|memori|penyimpanan|partisi|cadangkan|terdeteksi|didukung|tersimpan|diatur|diubah|diterapkan|berhasil|gagal|peringatan|konfirmasi|semua|hanya|ketika|selama|sebelum|sesudah|lebih|cepat|hemat|ringan|batas|skala|jendela|animasi|transisi|dekoder|kompresi|frekuensi|jeda|latensi|beban|arus|daya|inti|seimbang|ekstrem|menonaktifkan|mengaktifkan|mengembalikan|mengubah|memastikan|memuat|menjalankan|memperbarui|membuka|menutup|mencari|menunggu|selesai|tersedia|standar|pabrik|terputus|terhubung|bersihkan|periksa|pindai)\b""",
            RegexOption.IGNORE_CASE
        )

        val mismatches = mutableListOf<String>()
        val leaks = mutableListOf<String>()

        for ((key, defVal) in defMap) {
            val enVal = enMap[key].orEmpty()
            val defSpecs = fmtSpec.findAll(defVal).map { it.value }.sorted().toList()
            val enSpecs = fmtSpec.findAll(enVal).map { it.value }.sorted().toList()
            if (defSpecs != enSpecs) {
                mismatches.add("$key: def=$defSpecs vs en=$enSpecs")
            }
            if (key != "language_indonesian" &&
                !defVal.contains("dumpsys ") &&
                !defVal.contains("SELECT ") &&
                leakedStopwords.containsMatchIn(enVal)
            ) {
                leaks.add("$key => $enVal")
            }
        }

        assertTrue("Format specifier mismatches (${mismatches.size}): ${mismatches.take(10)}", mismatches.isEmpty())
        assertTrue("Suspected Indonesian leaks in values-en (${leaks.size}): ${leaks.take(10)}", leaks.isEmpty())
    }

    @Test
    fun legacyAndDynamicLookupTablesResolveOnlyValidXmlStringResourcesAndRegexes() {
        val resRoot = resolveResRoot()
        val localeRoot = resolveLocaleJavaRoot()
        val validKeys = loadStringMap(File(resRoot, "values/strings.xml")).keys

        val refRegex = Regex("""R\.string\.([a-zA-Z0-9_]+)""")
        for (fileName in listOf("LegacyUiTextResources.kt", "LynxText.kt")) {
            val text = File(localeRoot, fileName).readText()
            val missingRefs = refRegex.findAll(text)
                .map { it.groupValues[1] }
                .filter { it !in validKeys }
                .distinct()
                .toList()
            assertTrue("Missing R.string keys referenced in $fileName: $missingRefs", missingRefs.isEmpty())
        }

        val lynxText = File(localeRoot, "LynxText.kt").readText()
        val dynRegex = Regex("""DynamicUiText\(Regex\("((?:[^"\\]|\\.)+)"\)""")
        var count = 0
        for (match in dynRegex.findAll(lynxText)) {
            val rawPat = match.groupValues[1].replace("\\\\", "\\").replace("\\\"", "\"")
            Pattern.compile(rawPat)
            count++
        }
        assertTrue("Expected dynamic patterns > 200, got $count", count > 200)
    }
}
