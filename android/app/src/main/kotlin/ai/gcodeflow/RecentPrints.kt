package ai.gcodeflow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Prints recentes das plataformas, na pasta privada do app: oferta lida, tela com valor (99), a tela no toque em Aceitar
 * (a oferta ainda à vista, 22/12), a tela no momento do aceite e a do fim da viagem. O pop-up "Preencher card" mostra o mais novo e navega para os anteriores, para o
 * motorista achar o valor de uma corrida que escapou. Guarda até [MAX] arquivos de até 24 h.
 */
object RecentPrints {
    data class Item(val file: File, val at: Long, val source: String, val kind: String) {
        /** Rótulo curto do tipo de print. */
        val kindLabel: String get() = when (kind) {
            "oferta" -> "oferta lida"
            "toque" -> "toque em Aceitar"
            "aceite" -> "tela no aceite"
            "fim" -> "tela no fim"
            else -> "tela com valor"
        }
    }

    private const val MAX = 30
    private const val MAX_AGE_MS = 24 * 3600_000L
    /** Lado maior do arquivo: legível no pop-up e leve (≈100 KB). */
    private const val MAX_SIDE = 1280
    private val writer = Executors.newSingleThreadExecutor()
    private val lastSavedAt = ConcurrentHashMap<String, Long>()
    private val lastSig = ConcurrentHashMap<String, String>()

    fun dir(context: Context): File = File(context.applicationContext.filesDir, "prints_recentes").apply { mkdirs() }

    /**
     * Guarda uma cópia reduzida de [bitmap] (não o recicla nem o altera). [minGapMs]: no máximo um por tipo nesse
     * intervalo; [sig]: o mesmo conteúdo seguido (ex.: a oferta relida) não se repete.
     */
    fun save(context: Context, bitmap: Bitmap, source: String, kind: String, sig: String? = null, minGapMs: Long = 0L) {
        val key = "$source|$kind"
        val now = System.currentTimeMillis()
        val last = lastSavedAt[key] ?: 0L
        if (minGapMs > 0L && now - last < minGapMs) return
        // A mesma tela (ex.: os ganhos do dia na tela inicial da 99) não se repete enquanto não mudar
        if (sig != null && lastSig[key] == sig) return
        lastSavedAt[key] = now
        if (sig != null) lastSig[key] = sig else lastSig.remove(key)
        val small = try { scaled(bitmap) } catch (_: Throwable) { return }
        val app = context.applicationContext
        writer.execute {
            try {
                val f = File(dir(app), "${now}_${source.replace(Regex("[^A-Za-z0-9]"), "")}_$kind.jpg")
                FileOutputStream(f).use { small.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                prune(app, now)
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Print recente não gravado: ${e.message}")
            } finally {
                small.recycle()
            }
        }
    }

    /** Cópia em software, com o lado maior até [MAX_SIDE]. */
    private fun scaled(b: Bitmap): Bitmap {
        val src = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val side = maxOf(src.width, src.height)
        val out = if (side > MAX_SIDE) {
            val f = MAX_SIDE.toFloat() / side
            Bitmap.createScaledBitmap(src, (src.width * f).toInt().coerceAtLeast(1), (src.height * f).toInt().coerceAtLeast(1), true)
        } else src.copy(Bitmap.Config.ARGB_8888, false)
        if (src !== b && src !== out) src.recycle()
        return out
    }

    /** Prints guardados, do mais novo ao mais antigo. */
    fun list(context: Context): List<Item> = (dir(context).listFiles() ?: emptyArray())
        .mapNotNull { parse(it) }
        .sortedByDescending { it.at }

    /** "1765450000000_99_aceite.jpg" → Item. Pura, para teste. */
    fun parse(f: File): Item? {
        if (!f.name.endsWith(".jpg")) return null
        val parts = f.name.removeSuffix(".jpg").split('_')
        if (parts.size < 3) return null
        val at = parts[0].toLongOrNull() ?: return null
        return Item(f, at, parts[1].let { if (it.equals("indrive", true)) "inDrive" else it }, parts[2])
    }

    /** A mesma oferta relida (endereços variam no OCR) não vira outro print: valor e trecho. */
    fun offerSig(o: Offer): String = "${o.price}|${o.tripKm}|${o.tripMin}"

    private val moneyRe = Regex("""R\s?[${'$'}S]\s?\d{1,4}[.,]\d{2}""")

    /** Valores em reais da tela ("R$ 7,50"), juntos: assinatura de uma tela com valor; null se não houver. Pura, para teste. */
    fun moneySig(texts: List<String>): String? =
        moneyRe.findAll(texts.joinToString(" | ")).map { it.value.replace(" ", "") }.toList().takeIf { it.isNotEmpty() }?.joinToString("|")

    /** Lista do pop-up: os da plataforma [source] (todos, se ela não tiver nenhum). Pura, para teste. */
    fun forSource(all: List<Item>, source: String): List<Item> =
        all.filter { it.source.equals(source, ignoreCase = true) }.ifEmpty { all }

    private fun prune(context: Context, now: Long) {
        list(context).forEachIndexed { i, it -> if (i >= MAX || now - it.at > MAX_AGE_MS) it.file.delete() }
    }

    /** Abre o print reduzido para caber em [reqW]×[reqH] (sem estourar a memória). */
    fun decode(item: Item, reqW: Int, reqH: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(item.file.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= reqW.coerceAtLeast(1) && o.outHeight / (sample * 2) >= reqH.coerceAtLeast(1)) sample *= 2
        return BitmapFactory.decodeFile(item.file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
