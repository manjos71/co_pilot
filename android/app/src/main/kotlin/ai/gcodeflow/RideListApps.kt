package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Listas de corridas da Uber e do inDrive na mesma conferência em lote da 99 ([RideList99.review]; pedido de 21/12). Pelos
 * prints de 21/12:
 * - **Uber** ("Atividade"): o dia no cabeçalho ("seg., 21 de dez."), o valor, "UberX · 5 min 29 segundos · 1.78 km" com a hora
 *   do pedido à direita, o mapa e os dois endereços sem número, com CEP e "Brasil". Uma corrida passa de um print para o outro,
 *   e o print de baixo pode nem ter o dia.
 * - **inDrive** ("Histórico de pedidos"): o dia ("21 Dec"), o embarque (às vezes com número, às vezes o nome do lugar), o destino
 *   e, na mesma linha, a hora do FIM e o valor já sem a taxa de 1% ("R$ 24" → "R$ 23,73").
 * O OCR devolve as linhas embaralhadas: a leitura é pela posição. Tudo puro, para teste.
 */
object RideListApps {
    const val UBER = "Uber"
    const val INDRIVE = "inDrive"
    private const val DAY = 24 * 3600_000L
    private val I = RegexOption.IGNORE_CASE
    private val IM = setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)

    // ------------------------------------------------------------------ qual lista é

    private val uberMarks = listOf(
        Regex("""pre[cç]o\s+din[aâ]mico""", I), Regex("""\d\s*segundos?\b""", I), Regex("""\buber\s?(?:x|comfort|black|flash|moto|bag)\b|\bprioridade\b""", I),
        Regex("""fim das atividades|editar per[ií]odo""", I), Regex(""",\s*Brasil\W*$""", IM),
        Regex("""\b(?:seg|ter|qua|qui|sex|s[aá]b|dom)\.?,?\s*\d{1,2}\s+de\s+\p{L}{3}""", I),
    )
    private val inDriveMarks = listOf(
        Regex("""hist[oó]rico de pedidos""", I), Regex("""corridas urbanas""", I),
        Regex("""^\W*\d{1,2}\s+(?:jan|feb|fev|mar|apr|abr|may|mai|jun|jul|aug|ago|sep|set|oct|out|nov|dec|dez)\p{L}{0,7}\.?\W*$""", IM),
        Regex("""^\W*\d{1,2}\s?:\s?\d{2}\s+R\s?\$""", IM),
    )
    private val list99Re = Regex("""ganhos?\s+pagos?|hist[oó]rico de corridas|\d{1,2}/\d{1,2}/20\d{2}""", I)

    /** Plataforma do print: [UBER], [INDRIVE] ou null (a da 99, ou outra tela). */
    fun detect(lines: List<Line>): String? {
        val t = lines.joinToString("\n") { it.text.trim() }
        if (list99Re.containsMatchIn(t)) return null
        val uber = uberMarks.count { it.containsMatchIn(t) }
        val inDrive = inDriveMarks.count { it.containsMatchIn(t) }
        return when {
            uber >= 2 && uber >= inDrive -> UBER
            inDrive >= 2 -> INDRIVE
            else -> null
        }
    }

    // ------------------------------------------------------------------ o que um print mostra

    /** Endereço em linhas; [closed] = chegou ao fim ("…, Brasil"). */
    data class Group(val rows: List<String>, val closed: Boolean)

    /**
     * Uma corrida no print. [day]: começo do dia (null = o dia ficou em outro print); [minute]: hora do dia em minutos (Uber: do
     * pedido; inDrive: do fim). [open]: a última do print, com os endereços cortados pela borda.
     */
    data class Item(val day: Long?, val minute: Int, val price: Double?, val km: Double?, val min: Int?, val raised: Boolean,
                    val groups: List<Group>, val open: Boolean = false)

    /** Um print: [top] = endereços da corrida que começou no print anterior (só na Uber). */
    data class Page(val app: String, val top: List<Group>, val items: List<Item>)

    private class Row(val text: String, val left: Int, val cy: Double)

    /** Pedaços na mesma altura são uma linha só; a linha cortada pela borda da imagem fica de fora. */
    private fun rowsOf(lines: List<Line>, imageHeight: Int): Pair<List<Row>, Double> {
        val sizes = lines.filter { l -> l.text.count { it.isLetterOrDigit() } >= 4 }.map { it.h }.sorted()
        val h = (sizes.getOrNull(sizes.size / 2) ?: return emptyList<Row>() to 0.0).toDouble()
        val groups = ArrayList<MutableList<Line>>()
        for (l in lines.filter { l ->
            val cut = imageHeight > 0 && l.h < 0.75 * h && (l.top <= 2 || l.bottom >= imageHeight - 2)
            l.h <= 3 * h && !cut && l.text.isNotBlank()
        }.sortedBy { it.top + it.bottom }) {
            val last = groups.lastOrNull()
            if (last != null && abs((l.top + l.bottom) / 2.0 - last.map { (it.top + it.bottom) / 2.0 }.average()) < 0.5 * h) last += l
            else groups += mutableListOf(l)
        }
        return groups.map { g ->
            val s = g.sortedBy { it.left }
            Row(s.joinToString(" ") { it.text.trim() }, s.first().left, g.map { (it.top + it.bottom) / 2.0 }.average())
        } to h
    }

    private val monthOf = mapOf("jan" to 1, "fev" to 2, "feb" to 2, "mar" to 3, "abr" to 4, "apr" to 4, "mai" to 5, "may" to 5, "jun" to 6,
        "jul" to 7, "ago" to 8, "aug" to 8, "set" to 9, "sep" to 9, "out" to 10, "oct" to 10, "nov" to 11, "dez" to 12, "dec" to 12)

    /** Começo do dia [d]/[m] no ano que faz sentido: a lista nunca mostra dia futuro. */
    fun dayStart(d: Int, m: Int, now: Long): Long? {
        if (d !in 1..31 || m !in 1..12) return null
        val y = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
        val c = Calendar.getInstance().apply { clear(); set(y, m - 1, d) }
        if (c.get(Calendar.DAY_OF_MONTH) != d) return null
        if (c.timeInMillis > now + 2 * DAY) c.add(Calendar.YEAR, -1)
        return c.timeInMillis
    }

    private fun relativeDay(word: String, now: Long): Long? {
        val today = Campaign99.startOfDay(now)
        return when (word.lowercase()) {
            "hoje", "today" -> today
            "ontem", "yesterday" -> Campaign99.startOfDay(today - DAY / 2)
            else -> null
        }
    }

    /** Valor com os centavos, como as duas listas mostram ("R$ 23,73"): "R$" seguido do "99" do botão flutuante não é valor. */
    private val priceRe = Regex("""R\s?[${'$'}S]\s*(\d{1,3}(?:\.\d{3})+|\d{1,4})\s?[,.]\s?(\d{2})(?!\d)""")
    private fun priceOf(s: String): Double? = priceRe.find(s)?.let {
        (it.groupValues[1].replace(".", "") + "." + it.groupValues[2]).toDoubleOrNull()
    }
    private val clockRe = Regex("""(?<![\d:,.])([01]?\d|2[0-3])\s?[h:]\s?([0-5]\d)(?![\d:])""")

    /**
     * Desenho na frente do endereço que o OCR lê como letra ("o Rua X", "• Av. Y") ou como sinal colado ("°R. Ilha", lista da
     * Uber no emulador, 21/12).
     */
    private val markRe = Regex("""^(?:[Oo0QΩ©®●•◦○◉@9]|\(\S{0,2}\))\s+(?=[\p{Lu}\d])""")
    private val leadRe = Regex("""^[^\p{L}\d(]+""")
    private fun unmark(s: String) = s.trim().replace(leadRe, "").replace(markRe, "")

    private const val TYPES = """rua|r\.|avenida|av\.?|estrada|estr\.|alameda|al\.|travessa|tv\.|trav\.|rodovia|rod\.|pra[cç]a|largo|viela|via|""" +
        """marginal|acesso|viaduto|ladeira|passagem|servid[aã]o|caminho"""
    private val startsStreetRe = Regex("""^(?:$TYPES)\s+\S""", I)
    private val groupEndRe = Regex("""\bBrasil\W*$|\b\d{5}-\d{3}\W*$""", I)

    /**
     * Endereços em linhas: começa pelo tipo de logradouro (o que vem antes, entre o valor e os endereços, é o mapa) e termina em
     * "Brasil". O destino vem logo depois do embarque. [anyStart]: o começo do print, que pode cortar um endereço ao meio.
     */
    private fun groupsOf(texts: List<String>, anyStart: Boolean): List<Group> {
        val out = ArrayList<Group>()
        var cur: MutableList<String>? = null
        for ((i, raw) in texts.withIndex()) {
            val t = unmark(raw)
            if (t.count { it.isLetterOrDigit() } < 2) continue
            val street = startsStreetRe.containsMatchIn(t)
            val afterClosed = out.lastOrNull()?.closed == true && cur == null && out.size < 2
            when {
                // Outro logradouro antes do "Brasil": o de antes era nome do mapa ("Praça Juscelino")
                street -> cur = mutableListOf(t)
                cur != null -> cur.add(t)
                afterClosed || (anyStart && i == 0) -> cur = mutableListOf(t)
                else -> continue
            }
            if (groupEndRe.containsMatchIn(t)) { out += Group(cur!!, true); cur = null }
        }
        cur?.let { out += Group(it, false) }
        // Só os endereços: no máximo o par embarque e destino (mais as paradas, que a lista não mostra)
        return out
    }

    // ------------------------------------------------------------------ Uber

    private val uberDayRe = Regex("""(?:^|\W)(?:seg|ter|qua|qui|sex|s[aá]b|dom)\p{L}*\.?,?\s*(\d{1,2})\s+de\s+(\p{L}{3})""", I)
    private val relDayRe = Regex("""^\W*(hoje|ontem|today|yesterday)\W*$""", I)
    private val dynamicRe = Regex("""din[aâ]mico|tarifa|gorjeta|promo""", I)
    private val durationRe = Regex("""(\d{1,3})\s*min(?:utos?)?\.?(?:\s*(\d{1,2})\s*s(?:eg(?:undos?)?)?\b)?""", I)
    private val kmRe = Regex("""(?<![\d.,])([lI|]?\d{1,4}(?:[.,]\d{1,2})?)\s*km\b""", I)

    /**
     * A Uber mostra a distância com dois decimais ("1.78 km"), e o OCR às vezes perde o ponto e lê o 1 como "l" ("178 km",
     * "l63 km"): sem separador e com 3 algarismos ou mais, os dois últimos são os decimais.
     */
    fun uberKm(raw: String): Double? {
        val t = raw.replace(Regex("""^[lI|]"""), "1").replace(',', '.')
        val v = t.toDoubleOrNull() ?: return null
        return if (!t.contains('.') && t.length >= 3) v / 100 else v
    }
    private val uberHeaderRe = Regex("""^\W*(?:tipo|recurso|atividade|ganhos|corridas)\W*(?:v|⌄)?\W*$|\d{1,2}/\d{1,2}\s*[-–]\s*\d{1,2}/\d{1,2}""", I)

    private fun uberPrice(t: String): Double? = if (dynamicRe.containsMatchIn(t)) null else
        Regex("""^\W{0,3}R\s?\$\s*\d""").find(t)?.let { priceOf(t) }

    /** Corridas de um print da lista da Uber. [now]: para o ano do dia. */
    fun parseUber(lines: List<Line>, imageHeight: Int = 0, now: Long = System.currentTimeMillis()): Page {
        val (rows, _) = rowsOf(lines, imageHeight)
        val days = rows.indices.mapNotNull { i ->
            val t = rows[i].text
            uberDayRe.find(t)?.let { m -> monthOf[m.groupValues[2].lowercase().take(3)]?.let { mo -> dayStart(m.groupValues[1].toInt(), mo, now) } }
                ?.let { i to it } ?: relDayRe.find(t)?.let { m -> relativeDay(m.groupValues[1], now)?.let { i to it } }
        }
        val prices = rows.indices.filter { uberPrice(rows[it].text) != null }
        val firstMark = listOfNotNull(days.firstOrNull()?.first, prices.firstOrNull()).minOrNull() ?: rows.size
        val top = groupsOf(rows.subList(0, firstMark).map { it.text }.filter { t ->
            !uberHeaderRe.containsMatchIn(t) && !Regex("""^\W*\d{1,2}:\d{2}\b""").containsMatchIn(t) && !(t.contains("·") && durationRe.containsMatchIn(t))
        }, anyStart = true)
        val items = ArrayList<Item>()
        for ((k, p) in prices.withIndex()) {
            val end = listOfNotNull(prices.getOrNull(k + 1), days.firstOrNull { it.first > p }?.first).minOrNull() ?: rows.size
            val block = rows.subList(p, end)
            val day = days.lastOrNull { it.first < p }?.second
            // O valor, o produto com a duração e a distância, e a hora: as linhas de cima do bloco, antes do mapa
            val info = block.take(4).takeWhile { r -> r === block.first() || !startsStreetRe.containsMatchIn(unmark(r.text)) }
            // Sem a hora, que fica entre o "13 min 10" e o "segundos" quando a linha quebra
            val infoText = info.joinToString(" ") { clockRe.replace(it.text, " ") }.replace(Regex("""\s+"""), " ")
            val minute = info.firstNotNullOfOrNull { r -> clockRe.findAll(r.text).lastOrNull() }?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() } ?: continue
            val dur = durationRe.find(infoText)
            val min = dur?.let { (it.groupValues[1].toInt() + (it.groupValues[2].toIntOrNull() ?: 0) / 60.0).roundToInt() }
            val km = kmRe.find(infoText)?.groupValues?.get(1)?.let { uberKm(it) }
            val raised = Regex("""aumentou""", I).containsMatchIn(infoText)
            val rest = block.drop(1).filter { r -> r !in info && uberPrice(r.text) == null && !dynamicRe.containsMatchIn(r.text) &&
                !Regex("""fim das atividades|editar per[ií]odo""", I).containsMatchIn(r.text) }
            val groups = groupsOf(rest.map { it.text }, anyStart = false)
            val last = k == prices.lastIndex && end == rows.size
            items += Item(day, minute, uberPrice(block.first().text), km, min, raised, groups, open = last && groups.count { it.closed } < 2)
        }
        return Page(UBER, top, items)
    }

    // ------------------------------------------------------------------ inDrive

    private val inDriveDayRe = Regex("""^\W*(\d{1,2})\s+(jan|feb|fev|mar|apr|abr|may|mai|jun|jul|aug|ago|sep|set|oct|out|nov|dec|dez)\p{L}{0,7}\.?\W*$""", I)
    private val inDriveEndRe = Regex("""^\W{0,3}([01]?\d|2[0-3])\s?:\s?([0-5]\d)\b(.*)$""")
    private val inDriveHeaderRe = Regex("""hist[oó]rico de pedidos|corridas urbanas|^\W*(?:todos|entregas?|frete|intermunicipal)\W*$""", I)

    /** Fim cortado pela tela ("Rua Doutor Artur Bernardes, 3..."): o número pela metade sai, a rua fica. */
    fun uncut(s: String): String {
        val t = s.trim()
        val m = Regex("""^(.*?)\s*(?:\.{2,}|…)\s*$""").find(t) ?: return t
        val body = m.groupValues[1].trim()
        return body.replace(Regex(""",\s*\d{1,5}\s*$"""), "").replace(Regex("""\s+\d{1,4}$"""), "").trim(' ', ',')
    }

    /** Corridas de um print do "Histórico de pedidos" do inDrive. */
    fun parseInDrive(lines: List<Line>, imageHeight: Int = 0, now: Long = System.currentTimeMillis()): Page {
        val (rows, _) = rowsOf(lines, imageHeight)
        var day: Long? = null
        val items = ArrayList<Item>()
        var pending = ArrayList<String>()
        for (r in rows) {
            val t = r.text.trim()
            inDriveDayRe.find(t)?.let { m -> monthOf[m.groupValues[2].lowercase().take(3)]?.let { mo -> dayStart(m.groupValues[1].toInt(), mo, now) } }
                ?.let { day = it; pending = ArrayList(); continue }
            relDayRe.find(t)?.let { m -> relativeDay(m.groupValues[1], now) }?.let { day = it; pending = ArrayList(); continue }
            if (inDriveHeaderRe.containsMatchIn(t)) { pending = ArrayList(); continue }
            val end = inDriveEndRe.find(t)
            if (end != null && (priceRe.containsMatchIn(end.groupValues[3]) || end.groupValues[3].contains("R$") || pending.size >= 1)) {
                val minute = end.groupValues[1].toInt() * 60 + end.groupValues[2].toInt()
                val texts = pending.takeLast(2).map { uncut(unmark(it)) }
                val groups = when (texts.size) {
                    2 -> listOf(Group(listOf(texts[0]), true), Group(listOf(texts[1]), true))
                    1 -> listOf(Group(emptyList(), true), Group(listOf(texts[0]), true))
                    else -> emptyList()
                }
                items += Item(day, minute, priceOf(end.groupValues[3]), null, null, false, groups)
                pending = ArrayList()
                continue
            }
            // Linha só com a hora no alto da tela (barra do sistema): não é endereço
            if (clockRe.matches(t.trim()) || t.count { it.isLetter() } < 3) continue
            pending += t
        }
        return Page(INDRIVE, emptyList(), items)
    }

    // ------------------------------------------------------------------ prints → corridas

    /** "R. Ilha Comprida, Distrito-sede de Guarulhos - Guarulhos - SP, 07131-170, Brasil" → "R. Ilha Comprida, Distrito-sede de Guarulhos, Guarulhos - SP". */
    fun address(rows: List<String>): String? {
        var s = CardAddress.undouble(rows.joinToString(" ") { it.trim() }).replace(Regex("""\s+"""), " ")
        // Letras trocadas pelo OCR: "llha" (Ilha) e "DistritO-sede" (Distrito)
        s = s.replace(Regex("""(?<![\p{L}])ll(?=\p{Ll})"""), "Il").replace(Regex("""(?<=\p{Ll}{2})O(?![\p{L}])"""), "o")
        s = s.replace(Regex(""",?\s*Brasil\W*$""", I), "").replace(Regex(""",?\s*\b\d{5}-?\d{3}\b"""), "").trim(' ', ',')
        // "Bairro - Cidade - SP" (ou "- Cidade SP", com o traço cortado pela borda) → "Bairro, Cidade - SP"
        s = s.replace(Regex("""\s+[-–]\s+([^,\-–]+?)\s+(?:[-–]\s+)?([A-Z]{2})$"""), ", $1 - $2")
        s = s.replace(Regex("""\s+,"""), ",").trim(' ', ',', '.')
        return s.takeIf { it.count(Char::isLetter) >= 3 }
    }

    private class Acc(var day: Long?, val minute: Int, val price: Double?, val km: Double?, val min: Int?, val raised: Boolean,
                      var groups: List<Group>, var open: Boolean, val page: Int)

    /** Junta os endereços do fim de um print com o começo do seguinte. */
    private fun joinGroups(a: List<Group>, b: List<Group>): List<Group> {
        if (b.isEmpty()) return a
        val out = a.toMutableList()
        val last = out.lastOrNull()
        var rest = b
        if (last != null && !last.closed) {
            val first = b.first()
            // O print de baixo começa um endereço (o que ficou aberto era nome do mapa, ou é repetido pela rolagem com sobra), ou
            // continua o que foi cortado
            out[out.lastIndex] = if (startsStreetRe.containsMatchIn(first.rows.firstOrNull().orEmpty())) first
                else Group(last.rows + first.rows, first.closed)
            rest = b.drop(1)
        }
        for (g in rest) if (out.none { o -> o.closed && address(o.rows) == address(g.rows) }) out += g
        return out
    }

    /**
     * Junção dos prints. [pages] na ordem em que vieram (a mais recente primeiro, como o motorista manda): o dia que faltou num
     * print vem da corrida de cima, que continua nele (Uber), ou do print anterior.
     */
    fun join(pages: List<Page>): RideList99.Joined {
        if (pages.isEmpty()) return RideList99.Joined(emptyList(), 0)
        val app = pages.first().app
        val all = ArrayList<Acc>()
        val byPage = pages.mapIndexed { pi, p -> p.items.map { Acc(it.day, it.minute, it.price, it.km, it.min, it.raised, it.groups, it.open, pi) } }
        var lost = 0
        for ((pi, p) in pages.withIndex()) {
            val mine = byPage[pi]
            // A corrida cortada no fim de outro print: a da página anterior, ou a única aberta
            val open = byPage.withIndex().filter { it.index != pi }.mapNotNull { (_, l) -> l.lastOrNull()?.takeIf { it.open } }
            val owner = open.firstOrNull { it.page == pi - 1 } ?: open.singleOrNull()
            if (p.top.isNotEmpty()) {
                if (owner != null) { owner.groups = joinGroups(owner.groups, p.top); owner.open = owner.groups.count { it.closed } < 2 }
                else if (p.top.any { g -> startsStreetRe.containsMatchIn(g.rows.firstOrNull().orEmpty()) }) lost++
            }
            val inherited = owner?.day ?: (pi - 1 downTo 0).firstNotNullOfOrNull { k -> byPage[k].lastOrNull { it.day != null }?.day }
            for (a in mine) if (a.day == null) a.day = inherited
        }
        // Sem dia nenhum: só vale se todos os prints são do mesmo dia
        val known = byPage.flatten().mapNotNull { it.day }.toSet()
        for (a in byPage.flatten()) if (a.day == null && known.size == 1) a.day = known.first()
        for (a in byPage.flatten()) {
            val d = a.day
            if (d == null) { lost++; continue }
            val dup = all.firstOrNull { it.day == d && it.minute == a.minute && (it.price == null || a.price == null || abs(it.price - a.price) < 0.01) }
            if (dup == null) all += a else if (dup.groups.count { it.closed } < a.groups.count { it.closed }) dup.groups = a.groups
        }
        val rides = all.map { a ->
            val parts = a.groups.filter { it.rows.isNotEmpty() || app == INDRIVE }.map { if (it.rows.isEmpty()) null else address(it.rows) }
            RideList99.Ride(a.day!! + a.minute * 60_000L, a.price, parts.getOrNull(0), parts.getOrNull(1), app = app,
                tripKm = a.km, tripMin = a.min, raised = a.raised)
        }.sortedByDescending { it.at }
        return RideList99.Joined(rides, lost)
    }

    // ------------------------------------------------------------------ ida e volta da tela

    fun toJson(p: Page): String {
        fun groups(l: List<Group>) = JSONArray(l.map { g -> JSONObject().put("r", JSONArray(g.rows)).put("c", g.closed) })
        return JSONObject().put("app", p.app).put("top", groups(p.top)).put("items", JSONArray(p.items.map { i ->
            JSONObject().put("day", i.day ?: JSONObject.NULL).put("minute", i.minute).put("price", i.price ?: JSONObject.NULL)
                .put("km", i.km ?: JSONObject.NULL).put("min", i.min ?: JSONObject.NULL).put("raised", i.raised).put("open", i.open).put("g", groups(i.groups))
        })).toString()
    }

    fun fromJson(s: String): Page {
        val o = JSONObject(s)
        fun groups(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { g ->
            val r = g.optJSONArray("r") ?: JSONArray()
            Group((0 until r.length()).map { r.optString(it) }, g.optBoolean("c"))
        }
        fun num(x: JSONObject, k: String) = if (x.has(k) && !x.isNull(k)) x.optDouble(k) else null
        val items = o.optJSONArray("items") ?: JSONArray()
        return Page(o.optString("app"), groups(o.optJSONArray("top")), (0 until items.length()).map { items.getJSONObject(it) }.map { i ->
            Item(num(i, "day")?.toLong(), i.optInt("minute"), num(i, "price"), num(i, "km"), num(i, "min")?.toInt(), i.optBoolean("raised"),
                groups(i.optJSONArray("g")), i.optBoolean("open"))
        })
    }

    /** A página veio de uma lista da Uber ou do inDrive (e não da 99)? */
    fun isAppPage(json: String): Boolean = try { JSONObject(json).has("app") } catch (_: Exception) { false }
}
