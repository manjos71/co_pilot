package ai.gcodeflow

import java.util.Calendar
import kotlin.math.roundToInt

/**
 * "Caminho reverso" do histórico: lê o print da tela de DETALHES de uma corrida já feita (inDrive, Uber, 99) e
 * extrai o que houver — plataforma, valor, data/hora, duração, distância, embarque, paradas e destino.
 * Uber e 99 precisam de 2 prints (o 2º com os endereços ou a duração/distância): cada print vira um
 * [TripImport] e [merge] junta os dois.
 */
object TripDetailsParser {

    data class Line(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val h get() = (bottom - top).coerceAtLeast(1)
    }

    data class TripImport(
        val source: String? = null,
        val price: Double? = null,
        /** Início da corrida (ou a hora que a plataforma mostra). */
        val startMs: Long? = null,
        val endMs: Long? = null,
        val durationMin: Int? = null,
        val distanceKm: Double? = null,
        val pickup: String? = null,
        val dropoff: String? = null,
        val stops: List<String> = emptyList(),
    ) {
        fun toMap(): Map<String, Any?> = mapOf(
            "source" to source, "price" to price, "startMs" to startMs, "endMs" to endMs,
            "durationMin" to durationMin, "distanceKm" to distanceKm,
            "pickup" to pickup, "dropoff" to dropoff, "stops" to stops,
        )
    }

    /** Junta 2 prints da mesma corrida: o 1º manda, o 2º preenche o que faltou. */
    fun merge(a: TripImport, b: TripImport): TripImport {
        val start = a.startMs ?: b.startMs
        val dur = a.durationMin ?: b.durationMin
        return TripImport(
            source = a.source ?: b.source,
            price = a.price ?: b.price,
            startMs = start,
            endMs = a.endMs ?: b.endMs ?: if (start != null && dur != null) start + dur * 60_000L else null,
            durationMin = dur,
            distanceKm = a.distanceKm ?: b.distanceKm,
            pickup = a.pickup ?: b.pickup,
            dropoff = a.dropoff ?: b.dropoff,
            stops = a.stops.ifEmpty { b.stops },
        )
    }

    private val months = mapOf("jan" to 0, "fev" to 1, "mar" to 2, "abr" to 3, "mai" to 4, "jun" to 5,
        "jul" to 6, "ago" to 7, "set" to 8, "out" to 9, "nov" to 10, "dez" to 11)
    private val dateWordRe = Regex("""(\d{1,2})\s*(?:de\s+)?(jan|fev|mar|abr|mai|jun|jul|ago|set|out|nov|dez)[a-zç]*\.?\s*(?:de\s+)?(\d{4})""", RegexOption.IGNORE_CASE)
    private val dateNumRe = Regex("""\b(\d{1,2})/(\d{1,2})/(\d{4})\b""")
    private val timeRe = Regex("""(?<![\d/,.])([01]?\d|2[0-3])[:h]([0-5]\d)(?![\d/])""")
    private val priceRe = Regex("""R\s*\$\s*(\d{1,4}(?:[.,]\d{2})?)""")
    private val durationRe = Regex("""(?:(\d{1,2})\s*h(?:ora)?s?\s*(?:e\s*)?)?(\d{1,3})\s*min(?:utos?)?(?:\s*(?:e\s*)?(\d{1,2})(?![\d.,]|\s*km)(?:\s*(?:s\b|seg))?)?""", RegexOption.IGNORE_CASE)
    /** 99: "8m26s" / "12m" (sem a palavra min). */
    private val durationMsRe = Regex("""\b(\d{1,3})\s*m\s*(\d{1,2})\s*s\b|\b(\d{1,3})m\b""", RegexOption.IGNORE_CASE)
    private val durationHoursOnlyRe = Regex("""\b(\d{1,2})\s*h\b(?!\s*\d)""", RegexOption.IGNORE_CASE)
    private val distanceRe = Regex("""(?<![/\d])(\d{1,3}(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
    private val metersRe = Regex("""(?<![/\d.,])(\d{2,4})\s*m\b""")
    private val addressEndRe = Regex("""(?:-\s*[A-Z]{2}|(?:,\s*|^)Brasil|\bSP)\s*[.,]?$""")

    /** Rótulos do mapa: tudo em maiúsculas/números ("JARDIM BRASIL", "SP-070", "116"). */
    private val mapLabelRe = Regex("""^[\p{Lu}\d\s.\-]+$""")
    private val creditRe = Regex("""google|dados cartogr|termos""", RegexOption.IGNORE_CASE)
    private val streetRe = Regex("""\b(?:rua|r|av|avenida|al|alameda|estr|estrada|rod|rodovia|pra[cç]a|p[cç]|travessa|tv|largo|viela|via|viaduto|rodoanel)\b""", RegexOption.IGNORE_CASE)
    private val stateRe = Regex("""-\s*[A-Z]{2}\b|\b\d{5}-?\d{3}\b""")

    /** Textos que nunca são endereço. */
    private val labelRe = Regex(
        """^(detalhes da viagem|detalhes da corrida|seus ganhos.*|pontos ganhos.*|tipo de corrida.*|m[eé]todo de.*|pagamento|reembolsos.*|tarifa base.*|pre[cç]o din[aâ]mico.*|pre[cç]o\b.*|online|dura[cç][aã]o|dist[aâ]ncia|pre[cç]o antecipado.*|ganhos pagos.*|valor da corrida.*|pagamento.*|""" +
            """corrida urbana|viagem\s*[·•.-]?\s*conclu[ií]d[ao]|conclu[ií]d[ao]|voc[eê] avaliou.*|segundos|minutos|""" +
            """pop.*|uber\s*x.*|uberx.*|comfort.*|black.*|flash.*|moto.*|99\s*pop.*|\?|ajuda|recibo|.*voc[eê] ganhou.*|.*taxa.*)$""",
        RegexOption.IGNORE_CASE,
    )

    fun detectSource(all: String): String? {
        val l = all.lowercase()
        return when {
            l.contains("corrida urbana") || l.contains("você avaliou") || l.contains("voce avaliou") -> "inDrive"
            l.contains("preço antecipado") || l.contains("preco antecipado") || Regex("""\buber\s*x\b|\buberx\b|\buber\s+comfort""").containsMatchIn(l) -> "Uber"
            l.contains("ganhos pagos no app") || Regex("""\bpop\b|\b99\s*pop\b|\b99\b""").containsMatchIn(l) -> "99"
            else -> null
        }
    }

    fun parse(linesIn: List<Line>, imageHeight: Int, now: Calendar = Calendar.getInstance()): TripImport {
        // Barra de status (hora do celular) fora
        val lines = linesIn.filter { imageHeight <= 0 || it.top > imageHeight * 0.035 }.sortedWith(compareBy({ it.top }, { it.left }))
        val all = lines.joinToString(" | ") { it.text }
        val source = detectSource(all)

        // Data
        var day: Calendar? = null
        dateWordRe.find(all)?.let { m ->
            day = (now.clone() as Calendar).apply {
                set(m.groupValues[3].toInt(), months[m.groupValues[2].lowercase().take(3)] ?: 0, m.groupValues[1].toInt(), 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
        } ?: dateNumRe.find(all)?.let { m ->
            day = (now.clone() as Calendar).apply {
                set(m.groupValues[3].toInt(), m.groupValues[2].toInt() - 1, m.groupValues[1].toInt(), 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
        fun at(t: MatchResult): Long? {
            val d = (day ?: return null).clone() as Calendar
            d.set(Calendar.HOUR_OF_DAY, t.groupValues[1].toInt())
            d.set(Calendar.MINUTE, t.groupValues[2].toInt())
            return d.timeInMillis
        }

        // Horários: linha da data (Uber "16 de nov. de 2026 • 6:51", 99 "12/11/2026 17:02") e, no inDrive, a
        // coluna de horários ao lado dos endereços (05:56 início, 06:10 fim)
        val statusIdx = lines.indexOfFirst { Regex("""conclu[ií]d""", RegexOption.IGNORE_CASE).containsMatchIn(it.text) }
        val labelDurIdx = lines.indexOfFirst { Regex("""^dura[cç][aã]o""", RegexOption.IGNORE_CASE).containsMatchIn(it.text.trim()) }
        var startMs: Long? = null
        var endMs: Long? = null
        if (source == "inDrive" && statusIdx >= 0) {
            val stop = if (labelDurIdx > statusIdx) labelDurIdx else lines.size
            val times = (statusIdx + 1 until stop).flatMap { i -> timeRe.findAll(lines[i].text).toList() }
            startMs = times.firstOrNull()?.let { at(it) }
            endMs = times.drop(1).lastOrNull()?.let { at(it) }
        }
        if (startMs == null) {
            val dateLine = lines.firstOrNull { dateWordRe.containsMatchIn(it.text) || dateNumRe.containsMatchIn(it.text) }
            val sameLineTime = dateLine?.let { dl -> timeRe.findAll(dl.text).lastOrNull() }
            val nextLineTime = dateLine?.let { dl ->
                lines.firstOrNull { it.top > dl.top && it.top < dl.bottom + 2 * dl.h && timeRe.matches(it.text.trim()) }
                    ?.let { timeRe.find(it.text) }
            }
            val t = sameLineTime ?: nextLineTime
            if (t != null) {
                if (source == "inDrive") endMs = at(t) else startMs = at(t)
            }
        }

        // Valor: primeiro "R$" que não é o "Preço antecipado"
        val price = lines.firstNotNullOfOrNull { l ->
            if (Regex("""antecipado""", RegexOption.IGNORE_CASE).containsMatchIn(l.text)) null
            else priceRe.find(l.text)?.let { OfferParser.toDouble(it.groupValues[1]) }?.takeIf { it in 2.0..2000.0 }
        }

        // Duração e distância: a partir dos rótulos (valores na mesma linha ou logo abaixo)
        val afterDur = if (labelDurIdx >= 0) lines.drop(labelDurIdx).take(6).joinToString(" | ") { it.text } else all
        val durationMin = durationRe.find(afterDur)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: 0
            val min = m.groupValues[2].toInt()
            val sec = m.groupValues[3].toIntOrNull() ?: 0
            h * 60 + min + if (sec >= 30) 1 else 0
        }?.takeIf { labelDurIdx >= 0 || source == "inDrive" } // sem rótulo, "N min" pode ser outra coisa
            ?: if (labelDurIdx >= 0) durationMsRe.find(afterDur)?.let { m ->
                val min = (m.groupValues[1].ifEmpty { m.groupValues[3] }).toInt()
                val sec = m.groupValues[2].toIntOrNull() ?: 0
                min + if (sec >= 30) 1 else 0
            } else null
            ?: if (labelDurIdx >= 0) durationHoursOnlyRe.find(afterDur)?.let { it.groupValues[1].toInt() * 60 } else null
        val labelDistIdx = lines.indexOfFirst { Regex("""^dist[aâ]ncia""", RegexOption.IGNORE_CASE).containsMatchIn(it.text.trim()) }
        val afterDist = if (labelDistIdx >= 0) lines.drop(labelDistIdx).take(6).joinToString(" | ") { it.text } else ""
        val distanceKm = distanceRe.find(afterDist)?.let { OfferParser.toDouble(it.groupValues[1]) }
            ?: metersRe.find(afterDist)?.let { it.groupValues[1].toDouble() / 1000.0 }

        // Endereços
        // inDrive: a linha que tinha horário ao lado (06:49 / 07:06) começa um endereço novo
        val timedLines = HashSet<Line>()
        val addrLines = run {
            val from = if (source == "inDrive" && statusIdx >= 0) statusIdx + 1 else 0
            val to = when {
                source == "inDrive" && labelDurIdx > from -> labelDurIdx
                labelDurIdx > 0 -> labelDurIdx
                else -> lines.size
            }
            (from until to).map { lines[it] }.mapNotNull { l ->
                var t = l.text.trim()
                // tira horário do lado (inDrive) e ícones lidos como letra solta no início ("© Rua", "O Rua")
                t = timeRe.replace(t, "").trim()
                t = t.replace(Regex("""^(?:[^\p{L}\d]+|[Oo0©®]\s+(?=\p{Lu}|\d))"""), "").trim()
                // inDrive quebra o endereço e deixa o número sozinho numa linha ("Lobo Botelho" / "13")
                val houseNumber = source == "inDrive" && Regex("""^\d{1,5}[A-Za-z]?$""").matches(t)
                if (!houseNumber && (t.length < 3 || t.count { it.isLetter() } < 2)) return@mapNotNull null
                if (labelRe.matches(t) || priceRe.containsMatchIn(t) || dateWordRe.containsMatchIn(t) || dateNumRe.containsMatchIn(t)) return@mapNotNull null
                if (durationRe.containsMatchIn(t) && t.length < 25) return@mapNotNull null
                if (source != "inDrive" && (mapLabelRe.matches(t) || creditRe.containsMatchIn(t))) return@mapNotNull null
                l.copy(text = t).also { if (timeRe.containsMatchIn(l.text)) timedLines.add(it) }
            }
        }
        val groups = ArrayList<StringBuilder>()
        var prev: Line? = null
        for (l in addrLines) {
            val p = prev
            val newGroup = p == null || l.top - p.bottom > 0.9 * p.h || addressEndRe.containsMatchIn(p.text) ||
                (source == "inDrive" && l in timedLines)
            if (newGroup) groups.add(StringBuilder(l.text)) else groups.last().append(' ').append(l.text)
            prev = l
        }
        val addresses = groups.asSequence().map { it.toString().replace(Regex("""\s{2,}"""), " ").replace(Regex("""-\s+(\d)"""), "-$1").trim(' ', ',') }
            .filter { it.length >= 4 }
            // Uber/99: nome do passageiro e lugares do mapa ("Rogerio", "Guarulhos", "Hospital…") não são endereço
            .filter { source == "inDrive" || streetRe.containsMatchIn(it) || stateRe.containsMatchIn(it) }
            .toList()

        val start = startMs
        val end = endMs ?: if (start != null && durationMin != null) start + durationMin * 60_000L else null
        val begin = start ?: if (end != null && durationMin != null) end - durationMin * 60_000L else null
        return TripImport(
            source = source,
            price = price,
            startMs = begin,
            endMs = end,
            durationMin = durationMin ?: if (begin != null && end != null && end > begin) ((end - begin) / 60_000.0).roundToInt() else null,
            distanceKm = distanceKm,
            pickup = addresses.firstOrNull(),
            dropoff = addresses.drop(1).lastOrNull(),
            stops = if (addresses.size > 2) addresses.subList(1, addresses.size - 1) else emptyList(),
        )
    }
}
