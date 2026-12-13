package com.example.busapp.ui.ticket

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun encodeBitMatrix_validMaQr_roundTripsOfflineWithUtf8() {
        val maQr = """{"code":"TCK-101-A05","booking":"BK20261208","seat":"A05","route":"Hà Nội - Nam Định"}"""
        val size = 512

        val matrix = QrCodeGenerator.encodeBitMatrix(maQr, size)
        assertNotNull(matrix)
        assertEquals(size, matrix!!.width)
        assertEquals(size, matrix.height)

        // Giải mã lại hoàn toàn offline bằng ZXing để xác nhận QR quét được chính xác
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val rowOffset = y * size
            for (x in 0 until size) {
                pixels[rowOffset + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val source = RGBLuminanceSource(size, size, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val decoded = QRCodeReader().decode(
            binaryBitmap,
            mapOf(DecodeHintType.CHARACTER_SET to Charsets.UTF_8.name()),
        )

        assertEquals(maQr, decoded.text)
    }

    @Test
    fun encodeBitMatrix_blankOrInvalidSize_returnsNull() {
        assertNull(QrCodeGenerator.encodeBitMatrix("", 512))
        assertNull(QrCodeGenerator.encodeBitMatrix("   ", 512))
        assertNull(QrCodeGenerator.encodeBitMatrix("TCK-101-A05", 0))
    }
}
