package io.nayuki.qrcodegen

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Golden tests for the vendored QR encoder. Hashes were captured from the original Java library before
 * it was converted, so the Kotlin port must produce the exact same matrix.
 */
class QrCodeGoldenTest {
    private data class Case(val text: String, val ecc: QrCode.Ecc, val size: Int, val hash: String)

    private val cases = listOf(
        Case("", QrCode.Ecc.LOW, 21, "053e5586690f54e592f2c0d938b0445e5eba967b027f6e8c2b1e02b41b2ff40d"),
        Case("", QrCode.Ecc.HIGH, 21, "053e5586690f54e592f2c0d938b0445e5eba967b027f6e8c2b1e02b41b2ff40d"),
        Case("HELLO WORLD", QrCode.Ecc.MEDIUM, 21, "5b1f2eecfa13abdd705f446614e6515916a82fc300d31569199c200b12980ef6"),
        Case("HELLO WORLD", QrCode.Ecc.HIGH, 25, "e45a67a7d38af5b71e7b122932868866db048e98bdfce0f693f87fe2286f9f50"),
        Case(
            "https://github.com/lordnordic-debug/StradaOS/releases/latest",
            QrCode.Ecc.LOW,
            33,
            "b337d17711e5b02f6c3f3d1157cf281417abb65751e7805fbea45f6903e082c0"
        ),
        Case(
            "https://github.com/lordnordic-debug/StradaOS/releases/latest",
            QrCode.Ecc.QUARTILE,
            37,
            "199eccae1aae0aa5daf3e1a63bc316f00b372c39a20a7203c02688ffd2fc02c0"
        ),
        Case(
            "StradaOS \uD83D\uDE97 0123456789 áéíóú",
            QrCode.Ecc.MEDIUM,
            29,
            "0a8e92e3aa7595cd51b6b33321afe46aaba704ca9603908fb79ab98ad9821a2b"
        ),
        Case(
            "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.",
            QrCode.Ecc.HIGH,
            61,
            "313949eeb424b91ef240b48005652d3572521dd45de4224298f2511f365b6533"
        )
    )

    private fun hash(q: QrCode): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update((q.size shr 8).toByte())
        md.update(q.size.toByte())
        for (y in 0 until q.size) {
            for (x in 0 until q.size) md.update((if (q.getModule(x, y)) 1 else 0).toByte())
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun matricesMatchTheJavaLibrary() {
        for (c in cases) {
            val q = QrCode.encodeText(c.text, c.ecc)
            assertEquals("size for ${c.text.take(20)}/${c.ecc}", c.size, q.size)
            assertEquals("matrix for ${c.text.take(20)}/${c.ecc}", c.hash, hash(q))
        }
    }
}
