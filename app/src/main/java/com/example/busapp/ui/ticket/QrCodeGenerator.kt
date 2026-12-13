package com.example.busapp.ui.ticket

import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Tiện ích sinh hình ảnh mã QR (Bitmap) hoàn toàn offline từ chuỗi `ma_qr`
 * bằng thư viện ZXing Core (không gọi dịch vụ mạng bên ngoài).
 */
object QrCodeGenerator {

    private const val DEFAULT_QR_SIZE_PX = 512
    private const val MAX_CACHED_BITMAPS = 32

    private val qrWriter = QRCodeWriter()
    private val bitmapCache = object : LruCache<String, Bitmap>(MAX_CACHED_BITMAPS) {}

    /**
     * Chuyển đổi chuỗi `ma_qr` thành [Bitmap] QR Code chạy hoàn toàn offline.
     * Trả về `null` nếu chuỗi rỗng hoặc không thể mã hóa.
     */
    fun generateQrBitmap(
        maQr: String?,
        sizePx: Int = DEFAULT_QR_SIZE_PX,
    ): Bitmap? {
        val content = maQr?.trim().orEmpty()
        if ((content.isEmpty()) || (sizePx <= 0)) return null

        val cacheKey = "$sizePx:$content"
        bitmapCache[cacheKey]?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val bitMatrix = encodeBitMatrix(content, sizePx) ?: return null
        val width = bitMatrix.width
        val height = bitMatrix.height
        val pixels = IntArray(width * height)

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
            }
        }

        val bitmap = createBitmap(width, height, Bitmap.Config.RGB_565)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        bitmapCache.put(cacheKey, bitmap)
        return bitmap
    }

    internal fun encodeBitMatrix(content: String, sizePx: Int): BitMatrix? {
        val trimmed = content.trim()
        if ((trimmed.isEmpty()) || (sizePx <= 0)) return null
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to Charsets.UTF_8.name(),
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1
            )
            qrWriter.encode(trimmed, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        } catch (_: Exception) {
            null
        }
    }
}
