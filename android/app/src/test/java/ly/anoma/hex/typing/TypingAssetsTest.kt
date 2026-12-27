package ly.anoma.hex.typing

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingAssetsTest {
    /** TypingModel.asset maps every model file with openFd, which throws on a compressed asset, and the keyboard
     * then quietly types letters as tapped (#2998). Every file it maps must be stored uncompressed. */
    @Test fun everyMappedTypingFileIsStoredUncompressed() {
        val line = File("build.gradle.kts").readLines().single { "noCompress" in it }
        val stored = Regex("\"([a-z0-9]+)\"").findAll(line).map { it.groupValues[1] }.toSet()
        val read = setOf("never-suggest.tsv", "SHA256SUMS") // Streamed with open(), or not read at all.
        val mapped = File("src/main/assets/typing").listFiles().orEmpty().map { it.name }.filter { it !in read }
        assertTrue(mapped.isNotEmpty())
        for (name in mapped) assertTrue("$name would be compressed; add its extension to noCompress",
            name.substringAfterLast('.') in stored)
    }

    @Test fun russianModelHasTheExpectedHeaderAlphabetAndSurfaceForms() {
        val asset = File("src/main/assets/typing/ru.hextm")
        assertTrue("Russian model asset is missing", asset.isFile)
        val header = ByteBuffer.wrap(asset.inputStream().use { it.readNBytes(28) }).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x4d545848, header.int) // HXTM, little-endian
        assertEquals(3, header.int)
        header.int // words
        header.int // pairs
        header.int // code blob bytes
        assertEquals(33, header.int) // Russian letters remain distinct, including ё and ъ
        assertEquals("ru", String(byteArrayOf(header.get(), header.get()), Charsets.US_ASCII))

        val model = TypingModel.file(asset, "ru")
        for (letter in "абвгдеёжзийклмнопрстуфхцчшщъыьэюя")
            assertNotEquals("missing Russian letter code $letter", 0, model.code(letter))
        for (word in listOf("привет", "съезд", "мой", "все", "всё", "ёлка", "книга", "книгу", "книгой"))
            assertTrue("sample word missing: $word", model.index(word) >= 0)
    }
}
