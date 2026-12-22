package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Conferência em lote dos cards da 99 (pedido de 21/12): os prints da lista "Histórico de corridas" da plataforma viram
 * corridas (data, hora, valor e endereços), cada corrida acha o card dela e o que falta ou está diferente vira uma proposta
 * que o motorista aceita ou não.
 *
 * Os prints vêm em qualquer ordem e cortam corridas ao meio: a data no fim de um e os endereços no começo do outro. A leitura
 * é pela posição das linhas, porque o OCR devolve o texto embaralhado. Tudo puro, para teste.
 */
object RideList99 {
    /** Linha de endereço: [icon] = tem o desenho que abre um endereço; [gap] = distância da de cima, em alturas de letra (0 = não se sabe). */
    data class Row(val text: String, val icon: Boolean = false, val gap: Double = 0.0)

    /** O que um print mostra de uma corrida. [at] null = a data dela ficou no print anterior; [extra] = não é corrida ("Recompensa"). */
    data class Block(val at: Long?, val price: Double?, val rows: List<Row>, val status: String?, val cash: Boolean?, val extra: String? = null)

    /** Um print: [top] é o resto da corrida que começou no print anterior. */
    data class Page(val top: Block?, val rides: List<Block>)

    /** Corrida da lista, já inteira. */
    data class Ride(
        val at: Long, val price: Double?, val pickup: String?, val dropoff: String?,
        val stops: List<String> = emptyList(), val status: String? = null, val cash: Boolean? = null, val extra: String? = null,
        /** Plataforma da lista ([RideListApps]): no inDrive, [at] é a hora do FIM. [tripKm]/[tripMin]: a viagem, como a Uber mostra. */
        val app: String = "99", val tripKm: Double? = null, val tripMin: Int? = null, val raised: Boolean = false,
    ) {
        val canceled get() = status?.contains("cancel", ignoreCase = true) == true
        val running get() = status?.contains("andamento", ignoreCase = true) == true
    }

    // ------------------------------------------------------------------ leitura de um print

    private val dateRe = Regex("""(?<!\d)(\d{1,2})\s?/\s?(\d{1,2})\s?/\s?(20\d{2})(?:\s*[,•\-–]?\s*(\d{1,2})\s?[:h.]\s?(\d{2})(?!\d))?""")
    private val clockRe = Regex("""^\D{0,2}(\d{1,2})\s?[:h]\s?(\d{2})\D{0,2}$""")
    private val priceRe = Regex("""R\s?[${'$'}S5]\s*(\d{1,3}(?:\.\d{3})+|\d{1,4})\s?[,.]\s?(\d{2})(?!\d)""")
    private val payRe = Regex("""ganhos?\s+pagos?|pagos?\s+(?:no\s+app|em\s+dinheiro)""", RegexOption.IGNORE_CASE)
    private val statusRe = Regex(
        """^(?:[^\p{L}\d]*|[O0Qv©@]\s*)(n[aã]o pago|pago|pedido finalizado|finalizad[oa]|conclu[ií]d[oa]|cancelad[oa].*|cancelamento.*|pendente|""" +
            """a receber|em an[aá]lise|em andamento|processando|estornad[oa]|reembolsad[oa])\s*\W*$""", RegexOption.IGNORE_CASE)
    /** Cabeçalho da tela, que fica parado enquanto a lista rola. */
    private val headerRe = Regex(
        """hist[oó]rico de corridas|^\W*(?:corridas|entregas)(?:\W+(?:corridas|entregas))?\W*$|(?:^|\W)taxas\s*v?\s*(?:pagamento|\W*$)|""" +
            """^\W*pagamento\s*v?\W*$|\d{2}/\d{2}\s?[-–]\s?\d{2}/\d{2}(?!/)""", RegexOption.IGNORE_CASE)
    /** Categoria sozinha na linha (o valor ficou no outro print ou não foi lido). */
    private val categoryRe = Regex("""^\W*(?:A\s+)?(?:99\s?)?(?:pop|plus|comfort|top|negocia|moto|entrega|t[aá]xi|electric)\s*(?:expresso|max|pro)?\W*$""", RegexOption.IGNORE_CASE)

    /** Linha da lista que não é corrida: o bônus que a 99 pagou ("Recompensa R$51,42", 21/12 06:56), gorjeta, ajuste. */
    private val extraRe = Regex("""(?<!\p{L})(recompensas?|b[oô]nus|incentivos?|pr[eê]mio|indica[cç][aã]o|campanha|promo[cç][aã]o|gorjeta|ajuste|reembolso|""" +
        """estorno|multa|desconto|taxa de cancelamento)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val extraRowRe = Regex("""^\W*(?:\p{L}\s+)?(?:recompensas?|b[oô]nus|incentivos?|pr[eê]mio|gorjeta|ajuste|reembolso|estorno)\W*$""", RegexOption.IGNORE_CASE)

    /** O desenho do endereço (seta no círculo) que o OCR lê como letra: "O Rua Granito", "© 823 , Vila Antonieta". */
    private val iconRe = Regex("""^(?:[Oo0QΩ©®●•◦○◉@]|\(\S{0,2}\)|[↑↓⬆⬇])\s+(?=[\p{Lu}\d])""")
    private val gluedIconRe = Regex("""^[O0Q©®●•](?=(?:Rua|Avenida|Av\.|Estrada|Alameda|Travessa|Rodovia|Pra[cç]a|Largo|Viela)\b)""")

    /** Letra ou número trocado pelo OCR no meio de uma data, hora ou valor. */
    private fun digits(s: String) = s.replace(Regex("""(?<=[\d/:,])[Oo]+(?=[\d/:,\s]|$)""")) { "0".repeat(it.value.length) }
        .replace(Regex("""(?<=[\d/:,])[lI|](?=[\d/:,])"""), "1")

    private fun priceOf(s: String): Double? = priceRe.findAll(digits(s)).lastOrNull()?.let {
        (it.groupValues[1].replace(".", "") + "." + it.groupValues[2]).toDoubleOrNull()
    }

    private fun statusOf(s: String): String? = statusRe.find(s.trim())?.groupValues?.get(1)?.trim()?.replaceFirstChar { it.uppercase() }

    /** Data e hora da linha; a hora pode estar na linha de baixo ([next]). */
    private fun dateOf(s: String, next: String? = null): Long? {
        val m = dateRe.find(digits(s)) ?: return null
        val clock = if (m.groupValues[4].isNotEmpty()) m.groupValues[4] to m.groupValues[5]
        else next?.let { clockRe.find(digits(it).trim()) }?.let { it.groupValues[1] to it.groupValues[2] } ?: return null
        val (d, mo) = m.groupValues[1].toInt() to m.groupValues[2].toInt()
        val (h, mi) = clock.first.toInt() to clock.second.toInt()
        if (d !in 1..31 || mo !in 1..12 || h !in 0..23 || mi !in 0..59) return null
        return Calendar.getInstance().apply { clear(); set(m.groupValues[3].toInt(), mo - 1, d, h, mi, 0) }.timeInMillis
    }

    private class VRow(pieces: List<Line>) {
        val text = pieces.joinToString(" ") { it.text.trim() }
        val left = pieces.minOf { it.left }
        val cy = pieces.map { (it.top + it.bottom) / 2.0 }.average()
    }

    /** Pedaços na mesma altura são uma linha só ("Pop" e "R$13,90 >"). */
    private fun rowsOf(lines: List<Line>, h: Double): List<VRow> {
        val out = ArrayList<MutableList<Line>>()
        for (l in lines.sortedBy { it.top + it.bottom }) {
            val last = out.lastOrNull()
            val near = last != null && abs((l.top + l.bottom) / 2.0 - last.map { (it.top + it.bottom) / 2.0 }.average()) < 0.5 * h
            if (near) last!!.add(l) else out.add(mutableListOf(l))
        }
        return out.map { r -> VRow(r.sortedBy { it.left }) }
    }

    /** Corridas de um print. [imageHeight] serve para jogar fora a linha cortada pela borda. */
    fun parse(lines: List<Line>, imageHeight: Int = 0): Page {
        val sizes = lines.filter { l -> l.text.count { it.isLetterOrDigit() } >= 5 }.map { it.h }.sorted()
        val h = (sizes.getOrNull(sizes.size / 2) ?: return Page(null, emptyList())).toDouble()
        val rows = rowsOf(lines.filter { l ->
            val cut = imageHeight > 0 && l.h < 0.75 * h && (l.top <= 2 || l.bottom >= imageHeight - 2)
            l.h >= 0.5 * h && l.h <= 2.5 * h && !cut
        }, h)
        val dates = rows.indices.mapNotNull { i -> dateOf(rows[i].text, rows.getOrNull(i + 1)?.text)?.let { i to it } }
        val firstDate = dates.firstOrNull()?.first ?: rows.size
        val from = ((0 until firstDate).lastOrNull { headerRe.containsMatchIn(rows[it].text) } ?: -1) + 1
        val top = block(null, rows.subList(from, firstDate), h).takeIf { b ->
            // Print sem nenhuma data só vale com o rodapé ou o valor de uma corrida: outra tela qualquer não é a lista
            (b.rows.isNotEmpty() && (dates.isNotEmpty() || b.status != null || b.price != null)) || b.status != null || b.price != null
        }
        return Page(top, dates.mapIndexed { i, (r, at) -> block(at, rows.subList(r + 1, dates.getOrNull(i + 1)?.first ?: rows.size), h) })
    }

    private fun block(at: Long?, rows: List<VRow>, h: Double): Block {
        val pay = rows.indexOfFirst { payRe.containsMatchIn(it.text) }
        val priceAt = rows.indexOfFirst { priceOf(it.text) != null }
        val from = maxOf(pay, priceAt) + 1
        val end = (from until rows.size).firstOrNull { statusOf(rows[it].text) != null }
        // O nome ("Pop", "Recompensa") está na linha do valor, ou logo acima dela
        val extra = (maxOf(pay, -1) + 1..priceAt).firstNotNullOfOrNull { extraRe.find(rows[it].text)?.value }
            ?: rows.subList(from, end ?: rows.size).firstOrNull { extraRowRe.matches(it.text) }?.let { extraRe.find(it.text)?.value }
        val out = ArrayList<Row>()
        var prev = 0.0
        val column = rows.subList(from, end ?: rows.size).maxOfOrNull { it.left } ?: 0
        for (r in rows.subList(from, end ?: rows.size)) {
            val t = r.text.trim()
            if (t.count { it.isLetter() } < 2 || categoryRe.matches(t) || clockRe.matches(t) || extraRowRe.matches(t)) continue
            val gap = if (out.isEmpty()) 0.0 else (r.cy - prev) / h
            // Depois dos endereços vem a linha divisória: o que está longe é outra coisa
            if (gap > 2.6) break
            val clean = t.replace(iconRe, "").replace(gluedIconRe, "")
            out += Row(clean, icon = clean != t || r.left < column - 0.9 * h && r.left <= rows.minOf { it.left } + h, gap = gap)
            prev = r.cy
            if (out.size == 8) break
        }
        return Block(at, if (priceAt >= 0) priceOf(rows[priceAt].text) else null, out, end?.let { statusOf(rows[it].text) },
            if (pay >= 0) rows[pay].text.contains("dinheiro", ignoreCase = true) else null, extra?.lowercase()?.replaceFirstChar { it.uppercase() })
    }

    /**
     * Print comprido (captura com rolagem) lido em pedaços: junta as linhas na posição da imagem inteira. O pedaço seguinte
     * repete o fim do anterior; a linha encostada no corte fica com quem a tem inteira. [tiles]: (topo do pedaço, linhas).
     */
    fun joinTiles(tiles: List<Pair<Int, List<Line>>>, tileHeight: Int, imageHeight: Int, margin: Int): List<Line> {
        val out = ArrayList<Line>()
        for ((y, lines) in tiles) for (l in lines) {
            val cutTop = y > 0 && l.top <= margin
            val cutBottom = y + tileHeight < imageHeight && l.bottom >= tileHeight - margin
            if (cutTop || cutBottom) continue
            val a = l.copy(top = l.top + y, bottom = l.bottom + y)
            if (out.none { abs(it.top + it.bottom - a.top - a.bottom) < a.h && it.left < a.right && a.left < it.right }) out += a
        }
        return out
    }

    // ------------------------------------------------------------------ prints → corridas

    /** Fim de um endereço: "… - SP", ou cortado pela plataforma ("São Paul..."). */
    private val addressEndRe = Regex("""[-–]\s?[A-Z]{2}\s*,?\s*$|\.{2,}\s*$|…\s*$""")
    /** Linha que continua a de cima: "- Jardim Paraiso", "SP", "da Juta". */
    private val continuesRe = Regex("""^(?:[-–,]|[A-Z]{2}\s*,?\s*$|\p{Ll})""")

    /** Separa as linhas em endereços: pelo desenho, pelo fim do de cima ("- SP") e pelo espaço maior entre dois endereços. */
    fun split(rows: List<Row>): List<List<Row>> {
        if (rows.size < 2) return if (rows.isEmpty()) emptyList() else listOf(rows)
        val gaps = rows.drop(1).map { it.gap }.filter { it > 0 }
        val min = if (gaps.size >= 2) gaps.min() else null
        val score = (1 until rows.size).associateWith { k ->
            val a = rows[k - 1]; val b = rows[k]
            var s = 0.0
            if (b.icon) s += 3
            if (addressEndRe.containsMatchIn(a.text)) s += 2
            if (b.gap > 0 && min != null && b.gap >= 1.2 * min) s += 2
            if (min == null && b.gap >= 1.55) s += 1
            if (CardAddress.street("99", b.text) != null && Regex("""^\p{Lu}""").containsMatchIn(b.text)) s += 1
            if (Regex("""^\d{1,5}\s*,""").containsMatchIn(b.text)) s += 1
            if (continuesRe.containsMatchIn(b.text)) s -= 3
            s
        }
        val strong = score.filterValues { it >= 4 }.keys.sorted()
        val cuts = if (strong.size >= 2) strong else listOfNotNull(score.maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.key)
        val out = ArrayList<List<Row>>()
        var from = 0
        for (c in cuts) { out += rows.subList(from, c); from = c }
        out += rows.subList(from, rows.size)
        return out
    }

    private fun sameRow(a: Row, b: Row): Boolean {
        val x = CardAddress.nameKey(a.text); val y = CardAddress.nameKey(b.text)
        return x == y || (minOf(x.length, y.length) >= 6 && CardAddress.distance(x, y) <= maxOf(x.length, y.length) / 6)
    }

    /** Linhas da mesma corrida em dois prints: as repetidas (rolagem com sobra) entram uma vez só. */
    fun joinRows(a: List<Row>, b: List<Row>): List<Row> {
        if (a.isEmpty() || b.isEmpty()) return a.ifEmpty { b }
        val at = b.indexOfFirst { sameRow(it, a[0]) }
        if (at >= 0 && b.size - at >= a.size) return b.drop(at)
        for (k in minOf(a.size, b.size) downTo 1) {
            if ((0 until k).all { sameRow(a[a.size - k + it], b[it]) }) return a + b.drop(k)
        }
        if (a.any { x -> b.any { sameRow(x, it) } }) return if (b.size > a.size) b else a
        return a + b
    }

    /** Os dois endereços já estão inteiros nestas linhas? */
    private fun isWhole(rows: List<Row>): Boolean {
        val parts = split(rows)
        return parts.size >= 2 && parts.last().let { it.size >= 2 || addressEndRe.containsMatchIn(it.last().text) }
    }

    /** Junção dos prints: [rides] da mais recente para a mais antiga; [lost] = corridas cuja data não apareceu em nenhum print. */
    data class Joined(val rides: List<Ride>, val lost: Int)

    private class Acc(val at: Long, var price: Double?, var rows: List<Row>, var status: String?, var cash: Boolean?, var extra: String?, var open: Boolean) {
        fun add(b: Block) {
            price = price ?: b.price; status = status ?: b.status; cash = cash ?: b.cash; extra = extra ?: b.extra
            rows = joinRows(rows, b.rows)
        }
    }

    fun join(pages: List<Page>): Joined {
        val all = ArrayList<Acc>()
        for (p in pages) for ((i, b) in p.rides.withIndex()) {
            val at = b.at ?: continue
            val last = i == p.rides.lastIndex
            val same = all.firstOrNull { it.at == at && (it.price == null || b.price == null || abs(it.price!! - b.price) < 0.01) }
            if (same == null) all += Acc(at, b.price, b.rows, b.status, b.cash, b.extra, last)
            else { same.add(b); same.open = same.open && last }
        }
        all.sortByDescending { it.at }
        var lost = 0
        for (p in pages) {
            val t = p.top ?: continue
            val first = p.rides.firstOrNull()?.at
            // O começo da corrida cortada está logo acima da primeira deste print: a que vem antes dela na lista
            val owner = if (first != null) all.filter { it.at > first }.minByOrNull { it.at }
            else all.filter { it.open && (it.status == null || it.rows.size < 2) }.singleOrNull()
            val seen = owner?.rows?.any { x -> t.rows.any { sameRow(x, it) } } == true
            val fits = owner != null && owner.open && (owner.price == null || t.price == null || abs(owner.price!! - t.price) < 0.01) &&
                (t.rows.isEmpty() || seen || !isWhole(owner.rows))
            if (fits) owner!!.add(t)
            // Endereços de uma corrida cuja data não veio: não servem a nenhuma (falta o print de cima)
            else if (t.rows.isNotEmpty() && !seen) lost++
        }
        // Só a data, cortada no fim do último print: não diz nada da corrida
        all.removeAll { it.price == null && it.rows.isEmpty() && it.status == null }
        val cities = citiesOf(all.flatMap { a -> split(a.rows).map { s -> s.joinToString(" ") { it.text } } })
        return Joined(all.map { a ->
            val parts = split(a.rows).mapNotNull { address(it, cities) }
            Ride(a.at, a.price, parts.firstOrNull(), parts.drop(1).lastOrNull(), if (parts.size > 2) parts.subList(1, parts.size - 1) else emptyList(),
                a.status, a.cash, a.extra)
        }, lost)
    }

    // ------------------------------------------------------------------ endereço da lista

    private val cityRe = Regex("""(?:^|,|\s-)\s*([\p{L}][\p{L}\s'.]*?)\s*[-–]\s?([A-Z]{2})\s*,?\s*$""")
    private val cutTailRe = Regex("""^(.*?),\s*([^,]*?)\s*(?:\.{2,}|…)\s*$""")
    private val knownCities = listOf("São Paulo - SP", "Guarulhos - SP", "Arujá - SP", "Itaquaquecetuba - SP", "Mairiporã - SP", "Santa Isabel - SP",
        "Osasco - SP", "Santo André - SP", "Mauá - SP", "Suzano - SP", "Mogi das Cruzes - SP", "Ferraz de Vasconcelos - SP", "Poá - SP", "Diadema - SP")

    private fun citiesOf(addresses: List<String>): List<String> =
        (addresses.mapNotNull { cityRe.find(it) }.map { "${it.groupValues[1].trim()} - ${it.groupValues[2]}" } + knownCities).distinctBy { plain(it) }

    private fun plain(s: String) = CepBairro.norm(s)

    /** Linhas de um endereço em um texto só, com a cidade que a plataforma cortou ("São Paul...") por extenso. */
    private fun address(rows: List<Row>, cities: List<String>): String? {
        var s = CardAddress.undouble(rows.joinToString(" ") { it.text.trim() }).replace(Regex("""\s+"""), " ")
            .replace(Regex("""\s+,"""), ",").replace(Regex(""",(?:\s*,)+"""), ",").replace(Regex(""",(?=[^\s\d])"""), ", ").trim(' ', ',')
        cutTailRe.find(s)?.let { m ->
            val cut = plain(m.groupValues[2].replace(Regex("""\s*[-–]\s*[A-Z]?$"""), ""))
            val city = cities.filter { cut.length >= 3 && plain(it).startsWith(cut) }.singleOrNull()
            s = m.groupValues[1] + (if (city != null) ", $city" else "")
        }
        return s.trim(' ', ',', '.').takeIf { it.count(Char::isLetter) >= 3 }
    }

    /** Cidade ("Guarulhos - SP") no fim do endereço; null = não tem. */
    private fun cityOf(rest: String): String? = cityRe.find(rest)?.let { "${it.groupValues[1].trim()} - ${it.groupValues[2]}" }

    /** Bairro da lista: o que vem antes da cidade ("Conjunto Promorar Sapopemba, São Paulo - SP" → "Conjunto Promorar Sapopemba"). */
    private fun bairroOf(rest: String): String = (cityRe.find(rest)?.let { rest.substring(0, it.range.first) } ?: rest).trim(' ', ',', '-', '–')

    /**
     * O endereço do card ([cur], com rua e número) com o bairro e a cidade que a lista mostra. A rua, o número e o nome do lugar
     * são sempre os do card. O bairro do card fica quando a lista diz o mesmo, e dá lugar ao da lista quando está cortado ou é
     * outro ("Conjuntotrela", leitura da oferta, × "Conjunto Promorar Sapopemba" da lista, 21/12). Segundo valor: o bairro veio
     * da lista. Igual ao que já estava = nada a completar.
     */
    fun complete(cur: String, list: String, app: String = "99"): Pair<String, Boolean> {
        val c = CardAddress.street(app, cur) ?: return cur to false
        val l = CardAddress.street(app, list) ?: return cur to false
        val city = cityOf(l.rest)
        val hasCity = cityOf(c.rest) != null || (city != null && plain(city.substringBeforeLast(" -")).let { n -> plain(c.rest).contains(n) })
        if (hasCity) return cur to false
        val bairro = plain(bairroOf(l.rest))
        val cut = CardAddress.isCut(app, cur) || (c.number == null && c.rest.isBlank())
        val keep = bairro.isEmpty() || (!cut && plain(c.rest).contains(bairro))
        val rest = if (keep) listOfNotNull(c.rest.takeIf { !cut }?.ifBlank { null }, city).joinToString(", ") else l.rest
        return (if (plain(rest) == plain(c.rest)) cur else CardAddress.compose(c.place, c.type, c.name, c.number, rest)) to !keep
    }

    // ------------------------------------------------------------------ corrida ↔ card

    /** Corrida da lista e o card dela ([card] null = sem card). [sure] = valor e endereço (ou só ela na hora) confirmam. */
    class Found(val ride: Ride, val card: JSONObject?, val sure: Boolean)

    private fun at(o: JSONObject, k: String): Long = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
    private fun money(o: JSONObject, k: String): Double = if (o.has(k) && !o.isNull(k)) o.optDouble(k, 0.0) else 0.0
    private fun same(a: Double, b: Double) = abs(a - b) < 0.01
    private fun acceptedAt(o: JSONObject): Long = at(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time")
    private fun isApp(o: JSONObject, app: String) = o.optString("source").equals(app, ignoreCase = true) && o.optString("entryType", "offer") != "bonus"
    private fun is99(o: JSONObject) = isApp(o, "99")

    /** "a 99", "a Uber", "o inDrive": para os textos. */
    private fun the(app: String) = if (app == RideListApps.INDRIVE) "o inDrive" else "a $app"
    private fun ofThe(app: String) = if (app == RideListApps.INDRIVE) "do inDrive" else "da $app"

    /** Desconto da taxa do incentivo na lista do inDrive (R$ 24 → R$ 23,73; R$ 16 → R$ 15,82): uns 1,1%. */
    private const val INDRIVE_LIST_CUT = 0.01125

    /** O valor da lista já está no card: no preço, no preço com a gorjeta ou na taxa de deslocamento. */
    private fun sameValue(o: JSONObject, v: Double): Boolean {
        val p = money(o, "price")
        if (o.optString("source").equals(RideListApps.INDRIVE, ignoreCase = true) && p > 0 && v < p && p - v <= p * 0.02 + 0.02) return true
        return same(v, p) || (money(o, "tip") > 0 && same(v, p + money(o, "tip"))) || (money(o, "cancelFee") > 0 && same(v, money(o, "cancelFee")))
    }

    /** Valor oferecido de uma corrida do inDrive pelo da lista: "R$ 23,73" é R$ 24 sem a taxa do incentivo; "R$ 43,00" já é o inteiro. */
    fun grossInDrive(v: Double): Double {
        val cents = Math.round(v * 100) % 100
        if (cents == 0L) return v
        val g = v / (1 - INDRIVE_LIST_CUT)
        return if (abs(g - Math.round(g)) <= 0.06) Math.round(g).toDouble() else v
    }

    /** "Ligeiramente maior": a compensação da 99 pela espera do passageiro (R$ 10,40 → R$ 11,20; R$ 9,60 → R$ 12,00). */
    fun isCompensation(card: Double, list: Double): Boolean = card > 0 && list - card >= 0.01 && list - card <= maxOf(6.0, card * 0.35)

    /** O endereço da lista confere com o do card? 2 = mesma rua (ou o número e o bairro, quando a lista só mostra isso); 0 = não dá para saber. */
    private fun leg(list: String?, o: JSONObject, key: String): Int {
        val cur = CardAddress.str(o, key) ?: CardAddress.str(o, key + "Raw") ?: return 0
        if (list == null) return 0
        val src = o.optString("source").ifBlank { "99" }
        val c = CardAddress.street(src, cur) ?: return 0
        val l = CardAddress.street(src, list)
        if (l != null) return if (CardAddress.sameStreet(c, l)) 2 else -1
        val head = list.substringBefore(',').trim()
        // "823 , Vila Antonieta": só o número; "Hunnicutt, Vila Rio de Janeiro": só o fim do nome da rua
        if (head.isNotEmpty() && head.all { it.isDigit() }) return if (CardAddress.numberKey(head) == CardAddress.numberKey(c.number)) 2 else -1
        return if (CardAddress.sameName(head, c.name)) 2 else 0
    }

    private class Score(val total: Double, val legs: Int, val priceSame: Boolean, val priceNear: Boolean)

    /**
     * Quanto o card [o] parece a corrida [r]; null = não é. A hora da lista é a do pedido do passageiro: vem de 0 a 11 min antes
     * do aceite nas corridas de 21/12. Oferta lida sem aceite só vale com o endereço igual.
     */
    private fun score(r: Ride, o: JSONObject): Score? {
        val min = if (r.app != RideListApps.INDRIVE) (acceptedAt(o) - r.at) / 60_000.0
        else {
            // inDrive: a hora da lista é a do fim, sem os segundos (fim 07:31:46 → "07:31")
            val end = at(o, "tripEndedAt")
            if (end > 0L) (end - r.at) / 60_000.0
            else ((r.at - acceptedAt(o)) / 60_000.0).let { d -> if (d < 0 || d > 120) return null else 6.0 }
        }
        if (min < -3 || min > 25) return null
        val v = r.price
        val price = money(o, "price")
        val base = money(o, "listedPrice").takeIf { it > 0 } ?: price
        val priceSame = v != null && sameValue(o, v)
        val near = v != null && (same(v, base) || isCompensation(price, v))
        var s = when {
            v == null || price <= 0 -> 0.0
            priceSame -> 3.0
            near -> 1.5
            else -> -2.0
        }
        val a = leg(r.pickup, o, "pickupAddress"); val b = leg(r.dropoff, o, "dropoffAddress")
        s += a + b
        val taken = Store.liveAccepted(o)
        if (!taken && maxOf(a, b) < 2) return null
        s += if (at(o, "canceledAt") > 0) -1.0 else if (taken) 1.5 else 0.0
        s -= if (min < 0) -min * 0.3 else if (min > 12) (min - 12) * 0.15 + 0.24 else min * 0.02
        return if (s < 0.5) null else Score(s, maxOf(a, b), priceSame, near)
    }

    /** Cada corrida com o card que mais parece com ela; um card serve a uma corrida só. */
    fun match(arr: JSONArray, rides: List<Ride>): List<Found> {
        val app = rides.firstOrNull()?.app ?: "99"
        val cards = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { isApp(it, app) }
        class Pair3(val r: Int, val o: JSONObject, val s: Score)
        val pairs = rides.indices.filter { rides[it].extra == null }
            .flatMap { r -> cards.mapNotNull { o -> score(rides[r], o)?.let { Pair3(r, o, it) } } }.sortedByDescending { it.s.total }
        val byRide = HashMap<Int, Pair3>()
        val used = HashSet<Long>()
        for (p in pairs) {
            if (byRide.containsKey(p.r) || !used.add(p.o.optLong("time"))) continue
            byRide[p.r] = p
        }
        return rides.indices.map { r ->
            val p = byRide[r] ?: return@map Found(rides[r], null, false)
            val rival = pairs.any { it.r == r && it.o !== p.o && it.o.optLong("time") !in used && it.s.total >= p.s.total - 1.0 }
            val ok = (p.s.legs == 2 && (p.s.priceSame || p.s.priceNear || rides[r].price == null)) || (p.s.priceSame && !rival)
            Found(rides[r], p.o, ok && at(p.o, "canceledAt") <= 0L)
        }
    }

    // ------------------------------------------------------------------ propostas

    /**
     * Uma mudança proposta para o card. [key]: "price", "pickupAddress", "dropoffAddress", "minutes", "done" (marcar como
     * feita), "create" (card novo) ou "paid" (valor pago do bônus). [sure] = já vem marcada na tela; as duvidosas o motorista marca.
     */
    data class Change(val key: String, val label: String, val before: String?, val after: String, val why: String, val sure: Boolean,
                      val value: Any? = null) {
        fun toMap(): Map<String, Any?> = mapOf("key" to key, "label" to label, "before" to before, "after" to after, "why" to why, "sure" to sure, "value" to value)
    }

    /**
     * Endereço que a lista mostra sem o número: pela regra do motorista, sem ele não completa nem troca nada. A tela oferece
     * "Informar número". [street] e [rest]: "Rua Granito" e "Vila União, Guarulhos - SP" (null = a lista nem mostrou a rua).
     * [same]: o card já tem essa rua, também sem o número. [optional]: a rua já entra pela lista (Uber, inDrive); o número, só se o
     * motorista quiser.
     */
    data class Ask(val key: String, val seen: String, val street: String?, val rest: String?, val current: String?, val same: Boolean = false,
                   val optional: Boolean = false, val app: String = "99") {
        fun toMap(): Map<String, Any?> = mapOf("key" to key, "seen" to seen, "street" to street, "rest" to rest, "current" to current, "same" to same,
            "optional" to optional, "app" to app)
    }

    /**
     * Linha da conferência. [state]: "card" (achou o card), "new" (sem card), "archived" (já está nos ganhos guardados do histórico
     * limpo: criar contaria em dobro), "running" (ainda em andamento) ou "extra" (recompensa: não é corrida).
     */
    data class Item(val ride: Ride, val card: JSONObject?, val state: String, val sure: Boolean, val changes: List<Change>, val asks: List<Ask>, val note: String?)

    /** [missing]: corridas concluídas no Amigão, entre a primeira e a última conferidas, que não apareceram na lista. */
    data class Review(val items: List<Item>, val missing: List<JSONObject>, val lost: Int)

    fun brl(v: Double): String = "R$ " + String.format(Locale.US, "%.2f", v).replace('.', ',')
    private fun hhmm(ms: Long): String = Calendar.getInstance().apply { timeInMillis = ms }.let { String.format(Locale.US, "%02d:%02d", it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

    /** Valor da lista × card: o inicial fica riscado e o da plataforma vale ("segue a regra do tachado", 21/12). null = nada a mudar. */
    fun priceChange(o: JSONObject, v: Double, app: String = "99"): Change? {
        if (v <= 0.0 || sameValue(o, v)) return null
        val price = money(o, "price")
        val base = money(o, "listedPrice").takeIf { it > 0 } ?: price
        val name = if (app == RideListApps.INDRIVE) "o inDrive" else "a $app"
        if (app == RideListApps.INDRIVE) {
            // O card fica com o valor oferecido ao passageiro (21/12); a lista mostra o que sobra da taxa do incentivo
            val g = grossInDrive(v)
            val seen = if (g != v) " (a lista mostra ${brl(v)}, já sem a taxa de 1%)" else ""
            return if (price <= 0) Change("price", "Valor", null, brl(g), "O card estava sem valor$seen.", true, g)
            else if (same(g, price)) null
            else Change("price", "Valor", brl(base), brl(g), "Valor diferente na lista do inDrive$seen: confira. O inicial fica riscado.", false, g)
        }
        return when {
            price <= 0 -> Change("price", "Valor", null, brl(v), "O card estava sem valor.", true, v)
            same(v, base) -> Change("price", "Valor", brl(price), brl(v), "A lista ${ofThe(app)} mostra o valor inicial, sem o ajuste.", !o.optBoolean("edited"), v)
            isCompensation(base, v) -> Change("price", "Valor", brl(base), brl(v), "Ajustado pel${name.take(1)} ${name.drop(2)} (compensação pela espera). O inicial fica riscado.", true, v)
            v > price -> Change("price", "Valor", brl(base), brl(v), "Diferença grande: confira n${name.take(1)} ${name.drop(2)}. O inicial fica riscado.", false, v)
            else -> Change("price", "Valor", brl(base), brl(v), "${name.replaceFirstChar { it.uppercase() }} pagou menos que o card. O inicial fica riscado.", !o.optBoolean("edited"), v)
        }
    }

    /**
     * Endereço da lista × card, pela regra do motorista (21/12): só completa ou troca com tipo de logradouro, nome e número. A
     * lista da 99 não mostra o número, então ele vem do card (mesma rua) ou o motorista informa. O que ele escreveu e o que veio
     * da coordenada do GPS não entram na conferência.
     */
    fun addressChange(o: JSONObject, key: String, list: String?, app: String = "99"): Pair<Change?, Ask?> {
        val none = null to null
        if (list == null || CardAddress.isProtected(o, key)) return none
        val label = if (key == "pickupAddress") "Embarque" else "Destino"
        val of = ofThe(app)
        val cur = CardAddress.str(o, key)
        val kind = CardAddress.classify(app, list)
        val l = CardAddress.street(app, list)
        val c = CardAddress.street(app, cur)
        val seen = CardAddress.tidy(list) ?: list
        if (kind == CardAddress.Kind.INVALID || l == null) {
            if (kind == CardAddress.Kind.PLACE && cur == null) return Change(key, label, null, seen, "O card estava sem endereço.", true, seen) to null
            val poor = cur == null || CardAddress.kindOf(app, cur) == CardAddress.Kind.STREET_ONLY
            return if (poor) null to Ask(key, list, null, list.substringAfter(',', "").trim().ifEmpty { null }, cur, app = app) else none
        }
        if (l.number != null) {
            if (cur != null && CardAddress.sameAddress(app, cur, list) && !CardAddress.moreComplete(app, cur, list)) return none
            return Change(key, label, cur, seen, if (cur == null) "O card estava sem endereço." else "Endereço completo da lista $of.", true, seen) to null
        }
        val same = CardAddress.sameStreet(c, l)
        if ((c?.number != null || app != "99") && same) {
            val (after, bairroFromList) = complete(cur!!, list, app)
            val why = when {
                bairroFromList -> "Bairro e cidade pela lista $of; rua e número do card."
                CardAddress.isCut(app, cur) || c?.rest.isNullOrBlank() -> "Cidade pela lista $of; rua e número do card."
                else -> "Cidade pela lista $of; rua, número e bairro do card."
            }.let { if (c?.number == null) it.replace("rua e número", "rua").replace("rua, número e bairro", "rua e bairro") else it }
            return if (after == cur) none else Change(key, label, cur, after, why, true, after) to null
        }
        if (kind == CardAddress.Kind.PLACE && cur == null) return Change(key, label, null, seen, "O card estava sem endereço.", true, seen) to null
        // Uber e inDrive não mostram o número (21/12): o card sem endereço fica com a rua da lista, e o número o motorista informa
        // se quiser
        if (app != "99" && (cur == null || CardAddress.kindOf(app, cur) == CardAddress.Kind.INVALID)) {
            return Change(key, label, null, seen, "O card estava sem endereço. ${the(app).replaceFirstChar { it.uppercase() }} não mostra o número.", true, seen) to
                Ask(key, seen, "${CardAddress.fullType(l.type)} ${l.name}", l.rest.ifBlank { null }, null, optional = true, app = app)
        }
        // Lugar com nome no card ("UPA Paraiso Guarulhos, Avenida Silvestre Pires de Freitas") já vale, mesmo que a lista diga só
        // a rua: na mesma rua, ou quando o card nem diz a rua (21/12, card das 11:35)
        if (cur != null && (c == null || same) && CardAddress.kindOf(app, cur) == CardAddress.Kind.PLACE) return none
        return null to Ask(key, seen, "${CardAddress.fullType(l.type)} ${l.name}", l.rest.ifBlank { null }, cur, same, app = app)
    }

    /**
     * Conferência inteira. [archive]: ganhos guardados do histórico limpo; [deleted]: horas dos cards excluídos; [minutes]: tempo do
     * card pelos horários dele, do começo do deslocamento até a entrega ([Store.minutesFromStamps]).
     */
    fun review(arr: JSONArray, joined: Joined, archive: JSONArray, deleted: Set<Long>, minutes: (JSONObject) -> Pair<Int, Int>?): Review {
        val found = match(arr, joined.rides)
        val matched = found.mapNotNull { it.card?.optLong("time") }.toHashSet()
        val items = found.map { f ->
            val r = f.ride
            val o = f.card
            if (r.extra != null) return@map extra(r, arr)
            val app = r.app
            val on = if (app == RideListApps.INDRIVE) "no inDrive" else "na $app"
            if (r.running) return@map Item(r, o, "running", false, emptyList(), emptyList(), "Ainda em andamento $on.")
            if (o == null) return@map withoutCard(r, archive, deleted, arr, matched)
            if (at(o, "canceledAt") > 0) {
                return@map Item(r, o, "card", false, emptyList(), emptyList(), if (r.canceled) null else "No Amigão ela está como cancelada. Se foi feita, desmarque o cancelamento no card.")
            }
            if (r.canceled) return@map Item(r, o, "card", false, emptyList(), emptyList(), "${on.replaceFirstChar { it.uppercase() }} ela aparece como cancelada.")
            val changes = ArrayList<Change>()
            val asks = ArrayList<Ask>()
            val open = Store.liveAccepted(o) && at(o, "tripEndedAt") <= 0L
            if (!Store.liveAccepted(o) || open) {
                val from = acceptedAt(o)
                val total = o.optInt("pickupMin", 0) + o.optInt("tripMin", 0)
                // inDrive: a lista mostra a hora do fim
                val listEnd = if (app == RideListApps.INDRIVE && r.at > from) r.at else 0L
                val end = at(o, "tripEndedAt").takeIf { it > 0L } ?: listEnd.takeIf { it > 0L } ?: (from + maxOf(total, 1) * 60_000L)
                val estimated = at(o, "tripEndedAt") <= 0L && listEnd <= 0L
                changes += Change("done", "Corrida feita", if (open) "sem o fim" else "só a oferta", "aceite ${hhmm(from)} · fim ${hhmm(end)}",
                    "Está na lista ${ofThe(app)}" + (if (app == "99") " como \"${r.status ?: "feita"}\"." else ".") +
                        (if (estimated) " Fim estimado pelo tempo da oferta." else ""), true, end)
            }
            r.price?.let { v -> priceChange(o, v, app)?.let { changes += it } }
            for ((k, text) in listOf("pickupAddress" to r.pickup, "dropoffAddress" to r.dropoff)) {
                val (c, a) = addressChange(o, k, text, app)
                c?.let { changes += it }; a?.let { asks += it }
            }
            tripChange(o, r)?.let { changes += it }
            if (o.optInt("pickupMin", 0) + o.optInt("tripMin", 0) <= 0) minutes(o)?.let { (go, trip) ->
                changes += Change("minutes", "Tempo", null, "$go min até o embarque + $trip min de viagem",
                    "Do começo do deslocamento até a entrega, pelos horários do card.", true, listOf(go, trip))
            }
            Item(r, o, "card", f.sure, if (f.sure) changes else changes.map { it.copy(sure = false) }, asks, if (f.sure) null else "Confira se é a mesma corrida.")
        }
        // Só entre a primeira e a última conferidas: fora daí o print não chegou
        val app = joined.rides.firstOrNull()?.app ?: "99"
        val times = found.mapNotNull { it.card }.map { acceptedAt(it) }
        val missing = if (times.size < 2) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { o ->
            isApp(o, app) && Store.liveAccepted(o) && at(o, "canceledAt") <= 0L && at(o, "tripEndedAt") > 0L && o.optLong("time") !in matched &&
                acceptedAt(o) in times.min()..times.max()
        }
        return Review(items, missing, joined.lost)
    }

    /** Distância e duração da viagem que a lista da Uber mostra ("5 min 29 segundos · 1.78 km"), quando o card diz outra coisa. */
    private fun tripChange(o: JSONObject, r: Ride): Change? {
        val km = r.tripKm?.takeIf { it > 0 }
        val min = r.tripMin?.takeIf { it > 0 }
        if (km == null && min == null) return null
        val kmNow = money(o, "tripKm"); val minNow = o.optInt("tripMin", 0)
        val kmDiff = km != null && abs(km - kmNow) >= 0.1
        val minDiff = min != null && min != minNow
        if (!kmDiff && !minDiff) return null
        fun km(v: Double) = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').replace('.', ',')
        val before = if (kmNow <= 0 && minNow <= 0) null else "${km(kmNow)} km · $minNow min"
        return Change("listTrip", "Viagem", before, "${km(km ?: kmNow)} km · ${min ?: minNow} min",
            "Distância e duração da viagem pela lista ${ofThe(r.app)}.", true, listOf(km ?: kmNow, min ?: minNow))
    }

    /**
     * Recompensa na lista: não é corrida. A 99 credita no dia seguinte o bônus conquistado na véspera, e ele conta só no dia da
     * conquista (21/12): quando o card desse bônus existe, a lista só acerta o valor dele.
     */
    private fun extra(r: Ride, arr: JSONArray): Item {
        val day = Campaign99.startOfDay(r.at)
        val v = r.price ?: return Item(r, null, "extra", false, emptyList(), emptyList(), "Não é corrida.")
        val ddmm = { t: Long -> Store.formatDateTime(t).take(5) }
        val bonuses = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter {
            it.optString("entryType") == "bonus" && it.optString("source").equals("99", ignoreCase = true) && it.optLong("time") in day - 3 * DAY until day + DAY
        }
        fun value(o: JSONObject) = if (o.has("campaign99Paid")) money(o, "campaign99Paid") else money(o, "price")
        val done = bonuses.firstOrNull { same(value(it), v) && (it.optLong("time") >= day || at(it, "campaign99PaidDay") in listOf(0L, day)) }
        if (done != null) {
            val own = done.optLong("time") >= day
            return Item(r, null, "extra", true, emptyList(), emptyList(),
                if (own) "Já está no Amigão, como bônus deste dia." else "É o bônus de ${ddmm(done.optLong("time"))}, que já conta no dia em que você o conquistou.")
        }
        // Campanha da véspera ainda com o valor estimado: a lista mostra quanto a 99 pagou
        val late = Campaign99.lateBonus(bonuses.filter { it.optLong("time") < day }, v)
        if (late != null) {
            val before = money(late, "price")
            return Item(r, late, "extra", true, listOf(Change("paid", "Bônus de ${ddmm(late.optLong("time"))}", brl(before), brl(v),
                "O que a 99 pagou. Conta só no dia em que você o conquistou.", true, v)), emptyList(), null)
        }
        return Item(r, null, "extra", false, emptyList(), emptyList(),
            "Não é corrida. Se é de uma campanha de outro dia, o bônus conta naquele dia: confira se ele está lá.")
    }

    private const val DAY = 24 * 3600_000L

    private fun withoutCard(r: Ride, archive: JSONArray, deleted: Set<Long>, arr: JSONArray, matched: Set<Long>): Item {
        val app = r.app
        val ended = app == RideListApps.INDRIVE
        val on = if (ended) "no inDrive" else "na $app"
        if (r.canceled) return Item(r, null, "new", false, emptyList(), emptyList(), "Cancelada $on e sem card no Amigão: nada a fazer.")
        // inDrive: a hora da lista é a do fim, até umas 2 h depois do aceite
        val near = { t: Long -> if (ended) (r.at - t) / 60_000.0 in -3.0..120.0 else (t - r.at) / 60_000.0 in -3.0..25.0 }
        val old = (0 until archive.length()).mapNotNull { archive.optJSONObject(it) }.filter { isApp(it, app) }
        if (old.any { near(acceptedAt(it)) && (r.price == null || sameValue(it, r.price) || same(money(it, "listedPrice"), r.price) || isCompensation(money(it, "price"), r.price)) }) {
            return Item(r, null, "archived", false, emptyList(), emptyList(), "Já está nos ganhos do mês (histórico limpo).")
        }
        val day = { t: Long -> Calendar.getInstance().apply { timeInMillis = t }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) } }
        val cleared = old.any { day(it.optLong("time")) == day(r.at) }
        val gone = deleted.any { near(it) }
        // Card da 99 aceito perto dali, com o mesmo valor, e que nenhuma corrida da lista usou: pode ser ela com a hora errada
        val twin = r.price != null && (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.any { o ->
            isApp(o, app) && Store.liveAccepted(o) && o.optLong("time") !in matched && abs(acceptedAt(o) - r.at) <= 90 * 60_000L && sameValue(o, r.price)
        }
        val asks = ArrayList<Ask>()
        val ready = LinkedHashMap<String, Any?>()
        for ((k, text) in listOf("pickupAddress" to r.pickup, "dropoffAddress" to r.dropoff)) {
            val (c, a) = addressChange(JSONObject(), k, text, app)
            c?.let { ready[k] = it.value }; a?.let { asks += it }
        }
        ready["source"] = app
        if (ended) ready["ended"] = true
        r.tripKm?.let { ready["tripKm"] = it }
        r.tripMin?.let { ready["tripMin"] = it }
        val why = when {
            cleared -> "Este dia já saiu do histórico, e ela não estava nos ganhos guardados."
            twin -> "Há um card com o mesmo valor em outra hora: confira antes de criar."
            gone -> "Você excluiu um card dessa hora."
            else -> "O Amigão não registrou esta corrida."
        } + if (ended) " A lista mostra só a hora do fim: a do aceite fica estimada." else " A lista não mostra a hora do fim: confira no card."
        val shown = if (ended) grossInDrive(r.price ?: 0.0) else r.price
        val create = if (r.price == null) emptyList() else listOf(Change("create", "Criar o card", null, "${brl(shown ?: 0.0)} ${if (ended) "com fim às" else "às"} ${hhmm(r.at)}", why,
            !cleared && !twin && !gone, ready))
        return Item(r, null, "new", false, create, asks, if (r.price == null) "O valor não apareceu no print." else null)
    }

    // ------------------------------------------------------------------ o que o motorista aceitou

    /**
     * Leva ao card [o] o que o motorista aceitou ([m]): "price" (o inicial fica riscado), "pickupAddress"/"dropoffAddress" (com
     * "…Typed" = ele informou o número), "minutes" [ida, viagem], "tripKm"/"tripMin" (rota entre os endereços) e "done" (fim da
     * corrida que está na lista). Retorna true se o card mudou.
     */
    fun applyTo(o: JSONObject, m: Map<*, *>, now: Long): Boolean {
        fun num(k: String): Double? = (m[k] as? Number)?.toDouble()
        val before = o.toString()
        val src = o.optString("source").ifBlank { "99" }
        num("paid")?.takeIf { it > 0 && o.optString("entryType") == "bonus" }?.let { Campaign99.markPaid(o, it, Campaign99.startOfDay((m["at"] as Number).toLong())) }
        num("price")?.takeIf { it > 0 }?.let { v ->
            if (money(o, "price") <= 0) o.put("price", v) else Store.setAdjustedPrice(o, null, v)
        }
        for (k in listOf("pickupAddress", "dropoffAddress")) {
            val text = (m[k] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (CardAddress.isProtected(o, k)) continue
            val old = CardAddress.str(o, k)
            if (m[k + "Typed"] == true) CardAddress.putTyped(o, k, text)
            else {
                if (CardAddress.forCard(src, text).text == null) continue
                CardAddress.put(o, k, src, text, via = CardAddress.VIA_LIST)
            }
            o.remove(k + "Confirmed")
            // Bairro dos Correios era da rua antiga
            if (!CardAddress.sameStreet(src, old, text)) for (x in listOf("BairroCorreios", "BairroDiffers")) o.remove(k.removeSuffix("Address") + x)
        }
        (m["minutes"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }?.takeIf { it.size == 2 && it.sum() > 0 }?.let { (go, trip) ->
            o.put("pickupMin", go).put("tripMin", trip).put("minutesVia", "horários")
        }
        num("tripKm")?.takeIf { it > 0 }?.let { o.put("tripKm", it).put("kmVia", "rota") }
        num("tripMin")?.takeIf { it > 0 }?.let { o.put("tripMin", it.toInt()).put("minutesVia", "rota") }
        // Viagem como a lista da Uber mostra: [km, min]
        (m["listTrip"] as? List<*>)?.mapNotNull { (it as? Number)?.toDouble() }?.takeIf { it.size == 2 }?.let { (km, min) ->
            if (km > 0) o.put("tripKm", km).put("kmVia", "lista")
            if (min > 0) o.put("tripMin", min.toInt()).put("minutesVia", "lista")
        }
        num("done")?.toLong()?.takeIf { it > 0L }?.let { end ->
            val from = acceptedAt(o)
            if (!Store.liveAccepted(o)) {
                o.put("accepted", true).put("acceptEditedAt", now).remove("bidNotTakenAt")
                if (at(o, "acceptedAt") <= 0L) o.put("acceptedAt", from).put("acceptedAtText", Store.formatDateTime(from))
            }
            // Sem o início visto, quem prova que ela foi feita é a lista (o mesmo que vale para o card importado de print)
            if (at(o, "tripStartedAt") <= 0L) o.put("acceptedVia", "print")
            if (at(o, "tripEndedAt") <= 0L) maxOf(end, from + 60_000L).let {
                o.put("tripEndedAt", it).put("tripEndedAtText", Store.formatDateTime(it)).put("tripEndedVia", "lista ${ofThe(src)}")
            }
        }
        if (o.toString() == before) return false
        o.put("edited", true).put("list99At", now)
        return true
    }

    /** Campos vazios em [back] (o card antes da conferência) que ela preencheu: desfeitos, não voltam pela sincronização. */
    fun markCleared(back: JSONObject, applied: JSONObject, now: Long) {
        val cleared = back.optJSONObject("cleared") ?: JSONObject()
        for (k in listOf("pickupAddress", "dropoffAddress")) if (CardAddress.str(back, k) == null && CardAddress.str(applied, k) != null) cleared.put(k, now)
        if (money(back, "price") <= 0 && money(applied, "price") > 0) cleared.put("price", now)
        if (at(back, "tripEndedAt") <= 0L && at(applied, "tripEndedAt") > 0L) cleared.put("tripEndedAt", now)
        if (cleared.length() > 0) back.put("cleared", cleared)
        if (!back.optBoolean("accepted", false) && applied.optBoolean("accepted", false)) back.put("acceptEditedAt", now)
    }

    /** Prints de mais de uma plataforma na mesma conferência: uma lista de cada vez, juntas na tela. */
    fun merge(reviews: List<Review>): Review =
        Review(reviews.flatMap { it.items }.sortedByDescending { it.ride.at }, reviews.flatMap { it.missing }, reviews.sumOf { it.lost })

    // ------------------------------------------------------------------ ida e volta da tela

    fun toJson(p: Page): String {
        fun block(b: Block) = JSONObject().put("at", b.at ?: JSONObject.NULL).put("price", b.price ?: JSONObject.NULL).put("status", b.status ?: JSONObject.NULL)
            .put("cash", b.cash ?: JSONObject.NULL).put("extra", b.extra ?: JSONObject.NULL).put("rows", JSONArray(b.rows.map { JSONObject().put("t", it.text).put("i", it.icon).put("g", it.gap) }))
        return JSONObject().put("top", p.top?.let { block(it) } ?: JSONObject.NULL).put("rides", JSONArray(p.rides.map { block(it) })).toString()
    }

    fun fromJson(s: String): Page {
        fun block(o: JSONObject): Block {
            val rows = o.optJSONArray("rows") ?: JSONArray()
            return Block(at(o, "at").takeIf { it > 0L }, money(o, "price").takeIf { it > 0 },
                (0 until rows.length()).map { rows.getJSONObject(it) }.map { Row(it.optString("t"), it.optBoolean("i"), it.optDouble("g", 0.0)) },
                if (o.isNull("status")) null else o.optString("status"), if (o.isNull("cash")) null else o.optBoolean("cash"), CardAddress.str(o, "extra"))
        }
        val o = JSONObject(s)
        val rides = o.optJSONArray("rides") ?: JSONArray()
        return Page(o.optJSONObject("top")?.let { block(it) }, (0 until rides.length()).map { block(rides.getJSONObject(it)) })
    }

    private fun ready(o: JSONObject, k: String): Boolean = CardAddress.str(o, k)?.let {
        o.optString(k + "Via") == CardAddress.VIA_MANUAL || CardAddress.kindOf(o.optString("source").ifBlank { "99" }, it) in listOf(CardAddress.Kind.NUMBERED, CardAddress.Kind.PLACE)
    } ?: false

    /** A conferência para a tela. */
    fun toMap(v: Review): Map<String, Any?> {
        fun card(o: JSONObject): Map<String, Any?> = mapOf(
            "time" to o.optLong("time"), "acceptedAt" to acceptedAt(o), "endedAt" to at(o, "tripEndedAt"), "price" to money(o, "price"),
            "listedPrice" to money(o, "listedPrice"), "tip" to money(o, "tip"), "edited" to o.optBoolean("edited"),
            "pickup" to CardAddress.str(o, "pickupAddress"), "dropoff" to CardAddress.str(o, "dropoffAddress"),
            // Endereço que serve para calcular a rota: com número, ou o nome de um lugar
            "pickupOk" to ready(o, "pickupAddress"), "dropoffOk" to ready(o, "dropoffAddress"),
            "pickupLat" to (if (o.has("pickupLat")) o.optDouble("pickupLat") else null), "pickupLng" to (if (o.has("pickupLng")) o.optDouble("pickupLng") else null),
            "dropoffLat" to (if (o.has("dropoffLat")) o.optDouble("dropoffLat") else null), "dropoffLng" to (if (o.has("dropoffLng")) o.optDouble("dropoffLng") else null),
            "pickupKm" to money(o, "pickupKm"), "tripKm" to money(o, "tripKm"), "pickupMin" to o.optInt("pickupMin", 0), "tripMin" to o.optInt("tripMin", 0),
        )
        return mapOf(
            "items" to v.items.map { i -> mapOf(
                "at" to i.ride.at, "price" to i.ride.price, "pickup" to i.ride.pickup, "dropoff" to i.ride.dropoff, "status" to i.ride.status,
                "cash" to i.ride.cash, "canceled" to i.ride.canceled, "extra" to i.ride.extra, "state" to i.state, "sure" to i.sure, "note" to i.note,
                "app" to i.ride.app, "listKm" to i.ride.tripKm,
                "card" to i.card?.let { card(it) }, "changes" to i.changes.map { it.toMap() }, "asks" to i.asks.map { it.toMap() })
            },
            "missing" to v.missing.map { card(it) }, "lost" to v.lost,
            "apps" to v.items.map { it.ride.app }.distinct(),
        )
    }
}
