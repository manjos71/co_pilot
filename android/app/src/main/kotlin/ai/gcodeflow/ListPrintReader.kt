package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Texto de um print da lista da 99 ([RideList99]), com a posição de cada linha. A captura com rolagem é comprida demais para o
 * leitor (ele reduz a imagem, e a letra some): vai em pedaços com sobra. Chamar fora da thread principal.
 */
object ListPrintReader {
    /** Altura ÷ largura a partir da qual a imagem é lida em pedaços. */
    private const val TALL = 2.6

    private fun size(context: Context, uri: Uri): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) }
        return o.outWidth to o.outHeight
    }

    fun height(context: Context, uri: Uri): Int = size(context, uri).second.coerceAtLeast(0)

    fun read(context: Context, uri: Uri): List<Line> {
        val (w, h) = size(context, uri)
        if (w <= 0 || h <= 0) throw IllegalArgumentException("imagem ilegível")
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            if (h <= w * TALL) return lines(client, InputImage.fromFilePath(context, uri))
            val tile = (w * 2.0).toInt()
            val step = (w * 1.6).toInt()
            val decoder = context.contentResolver.openInputStream(uri).use { input ->
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(input!!, false)
            } ?: throw IllegalArgumentException("imagem ilegível")
            try {
                val tiles = ArrayList<Pair<Int, List<Line>>>()
                var y = 0
                while (true) {
                    val bottom = minOf(h, y + tile)
                    val bmp = decoder.decodeRegion(Rect(0, y, w, bottom), null)
                    tiles += y to lines(client, InputImage.fromBitmap(bmp, 0))
                    bmp.recycle()
                    if (bottom >= h) break
                    y += step
                }
                return RideList99.joinTiles(tiles, tile, h, margin = w / 60)
            } finally { decoder.recycle() }
        } finally { client.close() }
    }

    private fun lines(client: TextRecognizer, image: InputImage): List<Line> =
        Tasks.await(client.process(image), 60, TimeUnit.SECONDS).textBlocks.flatMap { it.lines }.mapNotNull { ln ->
            val b = ln.boundingBox ?: return@mapNotNull null
            Line(ln.text, b.left, b.top, b.right, b.bottom)
        }

    /** Por que o print não foi lido, em palavras do motorista. */
    fun reason(e: Exception): String {
        val c = (e as? ExecutionException)?.cause ?: e
        return if (c is MlKitException && c.errorCode == MlKitException.UNAVAILABLE) "O leitor de imagens do Google ainda está sendo baixado. Tente de novo em um minuto."
        else "Não consegui ler este print."
    }
}
