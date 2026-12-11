package ai.gcodeflow

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable

/**
 * Cores, fontes e vidro do tema escolhido no app (Configurações → Aparência) para as janelas nativas (pop-ups).
 * Espelha `lib/theme.dart` (Palette e Glass): mudou lá, muda aqui.
 */
object NativeTheme {
    data class Pal(
        val light: Boolean,
        val bg: Int,
        val surface: Int,
        val surfaceHi: Int,
        /** "cyan" do tema: a cor de destaque (ouro velho no Areia Nobre). */
        val accent: Int,
        val lime: Int,
        val amber: Int,
        val red: Int,
        val text: Int,
        val textDim: Int,
        val onAccent: Int,
    )

    private fun c(v: Long) = v.toInt()

    val NEON = Pal(false, c(0xFF07070D), c(0xFF10101C), c(0xFF181829), c(0xFF00F0FF), c(0xFFB6FF3B), c(0xFFFFC53D),
        c(0xFFFF3B5C), c(0xFFEAEAF5), c(0xFF8A8AA3), c(0xFF000000))
    val ESCURO = Pal(false, c(0xFF000000), c(0xFF1C1C1E), c(0xFF2C2C2E), c(0xFF0A84FF), c(0xFF30D158), c(0xFFFF9F0A),
        c(0xFFFF453A), c(0xFFF5F5F7), c(0xFF98989F), c(0xFFFFFFFF))
    val CLARO = Pal(true, c(0xFFF2F2F7), c(0xFFFFFFFF), c(0xFFE9E9EE), c(0xFF007AFF), c(0xFF248A3D), c(0xFFC93400),
        c(0xFFD70015), c(0xFF1D1D1F), c(0xFF6E6E73), c(0xFFFFFFFF))
    val CAPPUCCINO = Pal(true, c(0xFFF3EBE1), c(0xFFFBF6EF), c(0xFFE8DCCB), c(0xFF8B5E3C), c(0xFF5F8A4A), c(0xFFB7832F),
        c(0xFFB5523B), c(0xFF3E2C23), c(0xFF8A7566), c(0xFFFFFFFF))
    val AREIA_NOBRE = Pal(true, c(0xFFEEE6D8), c(0xFFFBF8F2), c(0xFFE5DCCB), c(0xFF7F5F26), c(0xFF466C33), c(0xFF8F5D10),
        c(0xFFA3302A), c(0xFF2A2520), c(0xFF6B6256), c(0xFFFFFFFF))

    /** Paleta do tema salvo pelo app ("sistema" segue o claro/escuro do aparelho). */
    fun of(context: Context): Pal {
        val name = context.getSharedPreferences("copilot", Context.MODE_PRIVATE).getString("app_theme", null) ?: "sistema"
        return when (name) {
            "neon" -> NEON
            "escuro" -> ESCURO
            "claro" -> CLARO
            "cappuccino" -> CAPPUCCINO
            "areiaNobre" -> AREIA_NOBRE
            else -> if ((context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES) ESCURO else CLARO
        }
    }

    /** Cor com opacidade [a] (0..1). */
    fun alpha(color: Int, a: Float): Int = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    /** [top] por cima de [base] (alfa de [top]). */
    fun blend(top: Int, base: Int): Int {
        val a = Color.alpha(top) / 255f
        fun ch(t: Int, b: Int) = (t * a + b * (1 - a)).toInt()
        return Color.argb(Color.alpha(base), ch(Color.red(top), Color.red(base)), ch(Color.green(top), Color.green(base)), ch(Color.blue(top), Color.blue(base)))
    }

    /** Preenchimento do vidro (Glass.fill): translúcido sobre o fundo desfocado. */
    fun glassFill(p: Pal, strength: Float = 1f): Int =
        if (p.light) alpha(Color.WHITE, 0.72f * strength) else alpha(p.surface, 0.78f * strength)

    /** Borda especular (Glass.edge). */
    fun glassEdge(p: Pal): Int = if (p.light) alpha(Color.WHITE, 0.9f) else alpha(Color.WHITE, 0.10f)

    /** Linha fina (Glass.hairline). */
    fun hairline(p: Pal): Int = if (p.light) alpha(Color.BLACK, 0.07f) else alpha(Color.WHITE, 0.08f)

    /** Superfície aninhada (Glass.inset): campos e moldura do print. */
    fun insetFill(p: Pal): Int = if (p.light) alpha(Color.BLACK, 0.035f) else alpha(Color.WHITE, 0.05f)

    /** Painel de vidro: preenchimento translúcido, reflexo no topo (Glass.sheen) e borda especular. */
    fun glassPanel(p: Pal, radiusPx: Float, strokePx: Int, strength: Float = 1f): GradientDrawable {
        val fill = glassFill(p, strength)
        val sheen = blend(alpha(Color.WHITE, if (p.light) 0.55f else 0.06f), fill)
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(sheen, fill, fill)).apply {
            cornerRadius = radiusPx
            setStroke(strokePx, glassEdge(p))
        }
    }

    private val fonts = HashMap<String, Typeface>()

    /** Inter ([weight]: "Regular", "Medium", "SemiBold", "Bold"): a do app (flutter_assets) ou a cópia nativa. */
    fun inter(context: Context, weight: String): Typeface = synchronized(fonts) {
        fonts[weight] ?: run {
            val tf = listOf("flutter_assets/assets/fonts/Inter-$weight.ttf", "fonts/Inter-$weight.ttf").firstNotNullOfOrNull { path ->
                try { Typeface.createFromAsset(context.assets, path) } catch (_: Exception) { null }
            } ?: when (weight) {
                "Bold" -> Typeface.DEFAULT_BOLD
                "SemiBold", "Medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                else -> Typeface.DEFAULT
            }
            fonts[weight] = tf
            tf
        }
    }
}
