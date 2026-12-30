package com.kanz

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.kanz.core.Rules
import com.kanz.feature.scan.Qr
import kotlin.test.*

class QrTest {
    @Test fun anotherReaderUnderstandsOurCodes() {
        val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; val random = kotlin.random.Random(7)
        repeat(100) {
            val id = "KZ" + (1..8).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
            val code = Qr.encode(Rules.qrText(id)); val scale = 8; val side = (Qr.SIZE + 8) * scale
            val pixels = IntArray(side * side) { i -> val r = i / side / scale - 4; val c = i % side / scale - 4; if (r in 0 until Qr.SIZE && c in 0 until Qr.SIZE && code[r][c]) 0xFF000000.toInt() else -1 }
            val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels))), mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
            assertEquals(id, Rules.kanzIdFromQr(read.text))
        }
    }
}
