package ai.gcodeflow

import kotlin.math.abs
import kotlin.math.roundToInt

data class Offer(
    val source: String,
    val price: Double,
    val pickupKm: Double,
    val pickupMin: Int,
    val tripKm: Double,
    val tripMin: Int,
    val rating: Double?,
    val rawTexts: List<String> = emptyList(),
    val pickupAddress: String? = null,
    val dropoffAddress: String? = null,
    /** Minutos da viagem não aparecem no card (ex: card compacto "Solicitações" da 99): R$/hora desconhecido. */
    val tripMinUnknown: Boolean = false,
    /** Paradas entre o embarque e o destino (inDrive mostra no card). */
    val stopAddresses: List<String> = emptyList(),
    /** Quantas paradas a corrida tem (Uber/99 mostram só a quantidade no card; o endereço vem depois). */
    val stopCount: Int = 0,
    /** Corridas do passageiro no card ("4,85 (438)" → 438; "+999 corridas" → 999 com [passengerTripsPlus]; novo → 0). */
    val passengerTrips: Int? = null,
    val passengerTripsPlus: Boolean = false,
) {
    /** Assinatura usada para ignorar a mesma oferta lida repetidas vezes seguidas. */
    fun signature(): String = "$source|$price|$pickupKm|$pickupMin|$tripKm|$tripMin|${rating ?: 0.0}|${pickupAddress ?: ""}|${dropoffAddress ?: ""}"
}

/**
 * Parser de texto especializado para extração de ofertas nos apps:
 * - inDrive (detalhes da corrida selecionada e pins do mapa)
 * - Uber Driver
 * - 99 Motorista
 */
object OfferParser {
    // 1. Padrões de Preço:
    // Captura R$ seguido do valor, aceitando separadores como espaço ou pipe entre o símbolo e o número
    // Ex: "R$ 15,20", "R$ | 15,20", "R$ 10", "R$ 28", "R$10.50"
    private val rawPricePattern = Regex(
        """R\$\s*(?:[-–•·|/\\,\s]*)\s*(\d{1,3}(?:\.\d{3})*|\d+)(?:[.,](\d{1,2}))?(\s*/\s*km|\s*por\s*km)?""",
        RegexOption.IGNORE_CASE,
    )

    // Preço exato da Uber quando acompanhado da taxa estimada por km (ex: "R$ 17,42 | Est. de R$2,23/km")
    private val uberPriceWithEstKmRe = Regex(
        """R\$\s*(\d+(?:\.\d{3})*|\d+)(?:[.,](\d{1,2}))?\s*(?:\||\r?\n|\s)*\s*Est\.?\s*de\s*R\$\s*(\d+(?:[.,]\d+)?)\s*/\s*km""",
        RegexOption.IGNORE_CASE,
    )

    // Elementos de cabeçalho e navegação do app da Uber onde o saldo do motorista costuma ficar posicionado
    private val headerBalanceContextRe = Regex(
        """\b(página inicial|pesquisar locais|recursos de segurança|reporte um problema|tendências de ganhos|uber pro|preferências|você está offline|procurando viagens|menu|caixa de entrada)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Preço específico no inDrive quando a corrida é selecionada (botão "Aceitar por R$ 28" ou "R$ 60 Preço justo")
    // 99: "R$14,21 1,9x", "R$19,20 12x" (vírgula do multiplicador perdida no OCR)
    private val price99WithMultiplierRe = Regex("""R\$\s*(\d{1,3})[.,](\d{2})\s+\d{1,2}(?:[.,]\d)?\s*x\b""", RegexOption.IGNORE_CASE)

    private val inDriveSelectedPriceRe = Regex(
        """aceitar\s+por\s*[-–•·|/\\,\s]*(?:R\$\s*)?(\d{1,3}(?:\.\d{3})*|\d+)(?:[.,](\d{1,2}))?""",
        RegexOption.IGNORE_CASE,
    )
    // O ícone de seleção (rádio) entre o valor e "Preço justo" costuma ser lido pelo OCR como "o", "O", "0" ou "○"
    private val inDrivePrecoJustoRe = Regex(
        """R\$\s*(\d{1,3}(?:\.\d{3})*|\d+)(?:[.,](\d{1,2}))?(?:\s*[-–•·|/\\,]?\s*[oO0○●◦◉]?\s*)preço\s+justo""",
        RegexOption.IGNORE_CASE,
    )
    private val inDrivePrecoJustoInvertidoRe = Regex(
        """preço\s+justo\s*[-–•·|/\\,\s]*\s*R\$\s*(\d{1,3}(?:\.\d{3})*|\d+)(?:[.,](\d{1,2}))?""",
        RegexOption.IGNORE_CASE,
    )

    // 2. Distância e Tempo Combinados (suporte nativo a Horas e Minutos, km e metros):
    // Formato A: Tempo primeiro, depois distância (ex: "1h e 44 min | 85 km", "17 min | 4,9 km", "16 min | 6,6 km", "3 min | 650 m")
    private val durationThenKmRe = Regex(
        """\b(?:(\d+)\s*(?:h|horas?)(?:\s*(?:e\s*)?|\s*)(\d+)\s*(?:min|minutos?)\b|(\d+)\s*(?:h|horas?)\b|(\d+)\s*(?:min|minutos?)\b)[^\d\n]{1,30}~?\s*(\d+(?:\s*[.,]\s*\d+)?|[.,]\d+)\s*(km|m)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Formato B: Distância primeiro, depois tempo (ex: "85 km • 1h 44 min", "2,1 km • 5 min", "17,4 km | B | 19 min", "650 m | 3 min")
    private val kmThenDurationRe = Regex(
        """~?\s*(\d+(?:\s*[.,]\s*\d+)?|[.,]\d+)\s*(km|m)\b[^\d\n]{1,30}\b(?:(\d+)\s*(?:h|horas?)(?:\s*(?:e\s*)?|\s*)(\d+)\s*(?:min|minutos?)\b|(\d+)\s*(?:h|horas?)\b|(\d+)\s*(?:min|minutos?)\b)""",
        RegexOption.IGNORE_CASE,
    )

    // Formato nativo ultrarrápido de ofertas da Uber e 99 com Horas e Minutos:
    // ex: "1h e 44 min (85 km)", "1 h 44 min (85 km)", "7 min (2.2 km)", "3 min (353 m)", "1 h (50 km)"
    private val durationKmOrMetersParenthesesRe = Regex(
        """\b(?:(\d+)\s*(?:h|horas?)(?:\s*(?:e\s*)?|\s*)(\d+)\s*(?:min|minutos?)\b|(\d+)\s*(?:h|horas?)\b|(\d+)\s*(?:min|minutos?)\b)\s*\(\s*(\d+(?:[.,]\d+)?)\s*(km|m)\s*\)""",
        RegexOption.IGNORE_CASE,
    )

    // Formato invertido ocasional: "85 km (1 h e 44 min)", "2.2 km (7 min)", "353 m (3 min)"
    private val kmOrMetersDurationParenthesesRe = Regex(
        """\b(\d+(?:[.,]\d+)?)\s*(km|m)\s*\(\s*(?:(\d+)\s*(?:h|horas?)(?:\s*(?:e\s*)?|\s*)(\d+)\s*(?:min|minutos?)\b|(\d+)\s*(?:h|horas?)\b|(\d+)\s*(?:min|minutos?)\b)\s*\)""",
        RegexOption.IGNORE_CASE,
    )

    // Padrões avulsos para captura de distâncias e duração isolada (com suporte a horas)
    private val kmRe = Regex("""~?\s*(\d+(?:\s*[.,]\s*\d+)?|[.,]\d+)\s*km\b""", RegexOption.IGNORE_CASE)
    private val metersRe = Regex("""\b(\d{2,4})\s*m\b""", RegexOption.IGNORE_CASE)
    private val standaloneDurationRe = Regex(
        """\b(?:(\d+)\s*(?:h|horas?)(?:\s*(?:e\s*)?|\s*)(\d+)\s*(?:min|minutos?)\b|(\d+)\s*(?:h|horas?)\b|(\d+)\s*(?:min|minutos?)\b)""",
        RegexOption.IGNORE_CASE,
    )

    // Formato de espera do passageiro no inDrive (ex: "★ 4.76 (42) | 2 min." ou "5.0 (36) | 5 min.")
    // Deve ser desconsiderado do cálculo de duração da viagem para não distorcer o tempo real.
    // NUNCA deve casar se houver distância associada (ex: "1 min (0.1 km)")
    private val passengerWaitTimerRe = Regex(
        """(?:[★⭐]\s*[345][.,]\d{1,2}(?:\s*[-–•·|/\\,\s]*\(\d+\))?|[345][.,]\d{1,2}\s*\(\d+\))\s*[-–•·|/\\,\s]{1,15}(\d{1,2})\s*min\.?(?!\s*[\(\[~]?\s*\d)""",
        RegexOption.IGNORE_CASE,
    )

    // Cronômetro de espera com a nota perdida pelo OCR: "(189) | 11 min." lido como "(100\ | 11 min."
    // Marca: contagem de corridas entre parênteses seguida de "N min." (os pinos do mapa usam "min" sem ponto)
    private val passengerWaitTimerDegradedRe = Regex(
        """\(\s*\d{1,4}\s*[)\]\\|Il1]?\s*[-–•·|/\\,\s]{0,8}(\d{1,2})\s*min\.""",
        RegexOption.IGNORE_CASE,
    )

    // Distância de busca/embarque informada explicitamente no card do inDrive (ex: "R$ 1,4/km ~2,7 km" ou "~2,7 km")
    private val inDriveCardPickupKmRe = Regex(
        """(?:R\$\s*[\d.,]+(?:\s*/\s*km)?\s*)~?\s*(\d+(?:[.,]\d+)?)\s*km|\b~?\s*(\d+(?:[.,]\d+)?)\s*km\b[^\n\r]*\b(?:aceitar|pix|dinheiro)""",
        RegexOption.IGNORE_CASE
    )

    private val ocrCurrencyRe = Regex("""\bR[S5]\s*(?=\d)""")

    // Formato explícito do card selecionado: "R$ 1,8/km ~3,5 km" (o "~X km" é a distância até o embarque)
    // Embarque curto vem em METROS ("R$ 2,1/km ~821 m"): sem isso a regex genérica pegava o km da VIAGEM no pino.
    private val inDriveCardPerKmTildeRe = Regex(
        """R\$\s*[\d.,]+\s*/\s*km\s*[~\-–]?\s*(\d+(?:[.,]\d+)?)\s*(km|m)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Palavra lida pelo OCR com a sua caixa na imagem. */
    data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** Balão do mapa do inDrive: "X min" em cima e "Y km" logo abaixo, com a caixa que cobre os dois. */
    data class BubbleLeg(val km: Double, val min: Int, val left: Int, val top: Int, val right: Int, val bottom: Int)

    // O OCR gruda restos do mapa no balão ("21 mine", "7,8 kmSẽ 2,6 km"): aceita 1 letra solta depois de "min"
    // e qualquer coisa depois de "km"; "m" (metros) continua exigindo fim de palavra (não confundir com "min")
    private val bubbleDurationRe = Regex(
        """(\d{1,2})\s*h\b(?:\s*(?:e\s*)?(\d{1,2})\s*min\b)?|(\d{1,3})\s*min\p{L}?(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val bubbleDistanceRe = Regex(
        """(?<![/\d.,~])(\d{1,3}(?:[.,]\d{1,2})?)\s*(km|krn|kn|m(?![\p{L}]))""", RegexOption.IGNORE_CASE)

    private class BubbleToken(val value: Double, val l: Int, val t: Int, val r: Int, val b: Int) {
        val cx get() = (l + r) / 2.0
        val h get() = (b - t).coerceAtLeast(1)
        val w get() = (r - l).coerceAtLeast(1)
    }

    /**
     * Pareia tempo e distância dos balões do mapa do inDrive pela POSIÇÃO na tela: a distância de um balão fica
     * logo abaixo do seu tempo. Com os dois balões lado a lado o OCR devolve "2 min 8 min" e "483 m 2,9 km" em
     * linhas únicas — parear pela ordem do texto trocava os minutos (e às vezes os km) de embarque e viagem.
     */
    /**
     * Tempo ou distância lido no mapa do inDrive. [kind] 'T' = minutos, 'D' = km. A caixa do NÚMERO (nl..nb)
     * fica sempre dentro do balão — é ali que se mede a cor; a caixa inteira pode pegar resto do mapa ("kmSẽ").
     */
    data class LegToken(
        val kind: Char, val value: Double,
        val nl: Int, val nt: Int, val nr: Int, val nb: Int,
        val l: Int, val t: Int, val r: Int, val b: Int,
    )

    /** Todos os "N min" e "X km"/"X m" da tela, com as caixas. */
    fun inDriveLegTokens(lines: List<List<OcrWord>>): List<LegToken> {
        val out = ArrayList<LegToken>()
        for (words in lines) {
            if (words.isEmpty()) continue
            val sb = StringBuilder()
            val starts = IntArray(words.size)
            for ((i, w) in words.withIndex()) {
                if (i > 0) sb.append(' ')
                starts[i] = sb.length
                sb.append(w.text)
            }
            val line = sb.toString()
            fun token(kind: Char, range: IntRange, value: Double): LegToken? {
                val hit = words.indices.filter { i -> starts[i] <= range.last && starts[i] + words[i].text.length > range.first }
                if (hit.isEmpty()) return null
                val n = words[hit.first()]
                return LegToken(kind, value, n.left, n.top, n.right, n.bottom,
                    hit.minOf { words[it].left }, hit.minOf { words[it].top },
                    hit.maxOf { words[it].right }, hit.maxOf { words[it].bottom })
            }
            for (m in bubbleDurationRe.findAll(line)) {
                val mins = if (m.groupValues[1].isNotEmpty()) {
                    m.groupValues[1].toInt() * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
                } else m.groupValues[3].toIntOrNull() ?: continue
                if (mins <= 0) continue
                token('T', m.range, mins.toDouble())?.let { out.add(it) }
            }
            for (m in bubbleDistanceRe.findAll(line)) {
                val raw = m.groupValues[1]
                val num = toDouble(raw) ?: continue
                var km = if (m.groupValues[2].equals("m", ignoreCase = true)) num / 1000.0 else num
                // Ponto decimal perdido pelo OCR ("225 km" → 22,5 km), como em extractLeg
                if (km in 60.0..999.0 && !raw.contains('.') && !raw.contains(',')) km /= 10.0
                if (km <= 0.0) continue
                token('D', m.range, km)?.let { out.add(it) }
            }
        }
        return out
    }

    /**
     * Regra da COR: o que está no retângulo AZUL é o embarque, no VERDE-LIMÃO é a viagem. [hints] tem a cor de
     * cada token ('B' azul, 'L' verde-limão, null = fundo do card/mapa). Decide só se cada cor tiver exatamente
     * um tempo e uma distância. Retorna (embarque, viagem) ou null.
     */
    fun assignInDriveLegsByColor(tokens: List<LegToken>, hints: List<Char?>): Pair<Pair<Double, Int>, Pair<Double, Int>>? {
        if (tokens.size != hints.size) return null
        fun one(kind: Char, color: Char): Double? {
            val v = tokens.indices.filter { tokens[it].kind == kind && hints[it] == color }.map { tokens[it].value }
            val distinct = v.fold(ArrayList<Double>()) { acc, x -> if (acc.none { abs(it - x) < 0.001 }) acc.add(x); acc }
            return distinct.singleOrNull()
        }
        val bt = one('T', 'B') ?: return null
        val bd = one('D', 'B') ?: return null
        val lt = one('T', 'L') ?: return null
        val ld = one('D', 'L') ?: return null
        return (bd to bt.toInt()) to (ld to lt.toInt())
    }

    fun pairInDriveBubbles(lines: List<List<OcrWord>>): List<BubbleLeg> {
        val all = inDriveLegTokens(lines)
        val durations = all.filter { it.kind == 'T' }.map { BubbleToken(it.value, it.l, it.t, it.r, it.b) }
        val distances = all.filter { it.kind == 'D' }.map { BubbleToken(it.value, it.l, it.t, it.r, it.b) }
        // Candidatos (tempo, distância logo abaixo e alinhada); fecha primeiro os pares mais próximos
        val candidates = ArrayList<Triple<Double, BubbleToken, BubbleToken>>()
        for (d in durations) for (k in distances) {
            val gap = k.t - d.b
            if (k.t <= d.t || gap > 1.6 * d.h || gap < -0.5 * d.h) continue
            val dx = abs(k.cx - d.cx)
            if (dx > 0.75 * maxOf(d.w, k.w)) continue
            candidates.add(Triple(dx + abs(gap), d, k))
        }
        val usedD = HashSet<BubbleToken>()
        val usedK = HashSet<BubbleToken>()
        val out = ArrayList<BubbleLeg>()
        for ((_, d, k) in candidates.sortedBy { it.first }) {
            if (d in usedD || k in usedK) continue
            usedD.add(d); usedK.add(k)
            out.add(BubbleLeg(k.value, d.value.toInt(), minOf(d.l, k.l), d.t, maxOf(d.r, k.r), k.b))
        }
        return out.sortedBy { it.left }
    }

    /**
     * Decide qual dos 2 balões é o EMBARQUE. Vale primeiro o "~X km" do card (é a distância até o embarque, o
     * mesmo número do balão); sem ele, a cor do balão ('B' azul = embarque, 'L' verde-limão = viagem).
     * Retorna (embarque, viagem) ou null quando não dá para decidir com segurança.
     */
    fun assignInDriveLegs(
        legs: List<Pair<Double, Int>>,
        colorHints: List<Char?>,
        cardPickupKm: Double?,
    ): Pair<Pair<Double, Int>, Pair<Double, Int>>? {
        if (legs.size != 2 || colorHints.size != 2) return null
        var pickupIdx: Int? = null
        // O OCR às vezes perde a vírgula do card ("~73 km" para 7,3 km): testa também o valor ÷ 10
        for (card in listOfNotNull(cardPickupKm, cardPickupKm?.takeIf { it >= 10.0 }?.div(10.0))) {
            if (pickupIdx != null) break
            val tol = maxOf(0.06, card * 0.04)
            val d0 = abs(legs[0].first - card)
            val d1 = abs(legs[1].first - card)
            pickupIdx = when {
                d0 <= tol && d1 > tol -> 0
                d1 <= tol && d0 > tol -> 1
                else -> null
            }
        }
        if (pickupIdx == null) {
            val (h0, h1) = colorHints
            pickupIdx = when {
                h0 == 'B' && h1 != 'B' -> 0
                h1 == 'B' && h0 != 'B' -> 1
                h0 == 'L' && h1 == null -> 1
                h1 == 'L' && h0 == null -> 0
                else -> null
            }
        }
        if (pickupIdx == null && cardPickupKm != null && abs(legs[0].first - legs[1].first) >= 0.15) {
            pickupIdx = if (abs(legs[0].first - cardPickupKm) <= abs(legs[1].first - cardPickupKm)) 0 else 1
        }
        val p = pickupIdx ?: return null
        return legs[p] to legs[1 - p]
    }

    private val inDrivePerKmLineRe = Regex("""R\$\s*[\d.,]+\s*/\s*km""", RegexOption.IGNORE_CASE)
    private val inDriveAcceptLineRe = Regex("""aceitar\s+por""", RegexOption.IGNORE_CASE)
    private val inDriveNotAddressRe = Regex(
        """^(pix|dinheiro|cart[aã]o.*|pre[cç]o justo|agora|\d+\s*min\.?|[\d.,()★*\s]+)$""", RegexOption.IGNORE_CASE)

    /**
     * Endereços do card do inDrive pela POSIÇÃO na tela: ficam entre a linha "R$ x/km ~y km" e o botão
     * "Aceitar por", à direita da coluna do passageiro (foto, nome, nota, "N min."). Linhas coladas formam um
     * endereço; um espaço maior separa o próximo. A ordem do texto do OCR não serve: ele mistura nomes do mapa
     * e a coluna do passageiro ("7 min. Rua Nino Fantini…"). Retorna na ordem: embarque, paradas…, destino.
     */
    fun extractInDriveAddressesByGeometry(lines: List<List<OcrWord>>, imageWidth: Int): List<String> {
        if (imageWidth <= 0) return emptyList()
        fun text(ws: List<OcrWord>) = ws.joinToString(" ") { it.text }
        val perKm = lines.filter { it.isNotEmpty() && inDrivePerKmLineRe.containsMatchIn(text(it)) }
            .minByOrNull { l -> l.minOf { it.top } } ?: return emptyList()
        val topLimit = perKm.maxOf { it.bottom }
        val bottomLimit = lines.filter { it.isNotEmpty() && inDriveAcceptLineRe.containsMatchIn(text(it)) && it.minOf { w -> w.top } > topLimit }
            .minOfOrNull { l -> l.minOf { it.top } } ?: Int.MAX_VALUE
        val minLeft = (imageWidth * 0.17).toInt()
        class Row(val text: String, val top: Int, val bottom: Int)
        val rows = ArrayList<Row>()
        for (ws in lines) {
            if (ws.isEmpty()) continue
            if (ws.minOf { it.top } < topLimit || ws.maxOf { it.bottom } > bottomLimit) continue
            // Linha do preço ("R$ 79,50 Preço justo") não é endereço
            if (Regex("""R\$\s*\d""").containsMatchIn(text(ws))) continue
            val kept = ws.filter { it.left >= minLeft }
            if (kept.isEmpty()) continue
            val t = text(kept).trim()
            if (t.count { it.isLetter() } < 2 || inDriveNotAddressRe.matches(t)) continue
            rows.add(Row(t, kept.minOf { it.top }, kept.maxOf { it.bottom }))
        }
        rows.sortBy { it.top }
        val out = ArrayList<String>()
        var cur = StringBuilder()
        var prev: Row? = null
        for (r in rows) {
            val p = prev
            if (p != null && r.top - p.bottom > 0.7 * (p.bottom - p.top).coerceAtLeast(1)) {
                out.add(cur.toString()); cur = StringBuilder()
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(r.text)
            prev = r
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        // Endereço quebrado em 2 linhas com espaço maior: "B Riro Salon (Alameda … - Jardim" + "America, São Paulo - SP)"
        // virava destino + "parada". Parêntese aberto = continua no grupo seguinte.
        val merged = ArrayList<String>()
        for (g in out) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.count { it == '(' } > prev.count { it == ')' }) merged[merged.size - 1] = "$prev $g"
            else merged.add(g)
        }
        out.clear(); out.addAll(merged.map { cleanAddress(it) })
        return out.map { it.replace(Regex("""\s+-\s+"""), " - ").replace(Regex("""\s{2,}"""), " ").replace(Regex("""\(\s+"""), "(").trim(' ', ',', '-') }
            .filter { it.length >= 5 }
    }

    private val leg99LineRe = Regex("""^[•●·o0©\s]*\d{1,3}\s*min\s*\(\s*\d+(?:[.,]\d+)?\s*(?:km|m)\s*\)""", RegexOption.IGNORE_CASE)
    private val map99LabelRe = Regex("""^[\p{Lu}\s'.\-]+$""")
    private val notAddress99Re = Regex("""r\$|tarifa|recompensa|corridas|perfil|pgto|pagamento|^x$|carregando|buscando|^\d+\s*m$""", RegexOption.IGNORE_CASE)

    /**
     * 99: endereços do card pela POSIÇÃO. Cada linha de trecho "6 min (1,1 km)" tem o seu endereço logo abaixo, na
     * mesma coluna. A ordem do texto do OCR mistura rótulos do mapa ("VILA GALVAO", "VIA DUTRA") e promoções
     * ("Recompensa combinada…") e trocava embarque/destino. Retorna (embarque, destino) ou null.
     */
    private val listPrice99Re = Regex("""R\$\s*\d{1,3}[.,]\d{2}(?!\s*/\s*km)""", RegexOption.IGNORE_CASE)
    private val listLeg99Re = Regex("""\d{1,3}\s*min\b""", RegexOption.IGNORE_CASE)

    /**
     * Lista "Solicitações" da 99 (cards com o botão amarelo "Escolher"): só o PRIMEIRO card inteiro na tela — do valor
     * até o "Escolher" dele (valor, embarque "(6 min 1,2 km)", viagem "(28 min 7,4 km)"). O card de cima, cortado,
     * não tem o valor à vista e misturava os trechos dele com o valor do de baixo (03/12: R$ 19,20 lido com
     * 4,3 km/19 min em vez de 8,6 km/34 min). null = não é a lista; vazia = lista sem card inteiro à vista.
     */
    fun crop99RequestList(lines: List<OcrWord>): List<OcrWord>? {
        val sorted = lines.sortedWith(compareBy({ it.top }, { it.left }))
        val chooses = sorted.filter { it.text.trim().equals("Escolher", ignoreCase = true) }
        if (chooses.isEmpty()) {
            // "Escolha uma" sem nenhum "Escolher" à vista (15/12 06:21: o card de R$ 20,70 ficou "Cancelada pelo
            // passageiro" e o de cima saiu sem o botão): os cards pelos valores, sem o cancelado. Antes a tela inteira
            // virava uma oferta só, com o valor do cancelado e os trechos do outro.
            if (sorted.none { listHeader99Re.containsMatchIn(it.text) }) return null
            // Nenhum valor reconhecido: fica como antes (a tela inteira), para não perder a oferta
            val cards = listCardsByPrice(sorted).takeIf { it.isNotEmpty() } ?: return null
            return cards.firstOrNull { !it.canceled && it.legs >= 2 }?.body ?: emptyList()
        }
        var prevBottom = Int.MIN_VALUE
        for (c in chooses) {
            val segment = sorted.filter { it !== c && it.top >= prevBottom && it.bottom <= c.top + (c.bottom - c.top) / 2 }
            prevBottom = c.bottom
            // O card do botão começa no ÚLTIMO valor com os dois trechos depois dele: um card sem botão logo acima
            // (cancelado) não entra junto
            val start = segment.indices.filter { isListPrice99(segment[it].text) }
                .lastOrNull { i -> segment.drop(i).count { listLeg99Re.containsMatchIn(it.text) } >= 2 } ?: continue
            val card = segment.drop(start)
            if (listCardsByPrice(segment.drop(maxOf(0, start - 3))).lastOrNull()?.canceled == true) continue
            return card
        }
        return emptyList()
    }

    private val listHeader99Re = Regex("""escolha\s+uma""", RegexOption.IGNORE_CASE)
    private val listCanceled99Re = Regex("""cancelad[ao]\s+pel[oa]""", RegexOption.IGNORE_CASE)
    private val notListPrice99Re = Regex("""tarifa|taxa|recompensa|b[oô]nus|ganh|/\s*km\s*$""", RegexOption.IGNORE_CASE)

    // "R$" lido como "RS"/"R5" pelo OCR ("RS1,97/km")
    private val listPriceOcr99Re = Regex("""R[${'$'}S5]\s*\d{1,3}[.,]\d{2}(?!\s*/\s*km)""")

    /** Valor do card na lista ("R$25,50 R$1,97/km"), não tarifa base, recompensa nem o R$/km sozinho. */
    private fun isListPrice99(t: String): Boolean {
        val m = listPriceOcr99Re.find(t) ?: return false
        return !notListPrice99Re.containsMatchIn(t.substring(0, m.range.first) + t.substring(m.range.last + 1).substringBefore("/km"))
    }

    /** Card da lista: do valor em diante ([body]), trechos min/km e se está "Cancelada pelo passageiro". */
    private data class ListCard(val body: List<OcrWord>, val legs: Int, val canceled: Boolean)

    /**
     * Cards da lista pelos valores: cada um vai do seu cabeçalho (a linha logo acima do valor: "Pop Nova", "Cancelada pelo
     * passageiro") até o cabeçalho do seguinte.
     */
    private fun listCardsByPrice(sorted: List<OcrWord>): List<ListCard> {
        val prices = sorted.filter { isListPrice99(it.text) }
        fun headerTop(p: OcrWord) = p.top - (p.bottom - p.top).coerceAtLeast(1) * 5 / 2
        return prices.mapIndexed { i, p ->
            val until = prices.getOrNull(i + 1)?.let(::headerTop) ?: Int.MAX_VALUE
            val region = sorted.filter { it.top >= headerTop(p) && it.top < until }
            val body = region.filter { it.top >= p.top }
            ListCard(body, body.count { listLeg99Re.containsMatchIn(it.text) }, region.any { listCanceled99Re.containsMatchIn(it.text) })
        }
    }

    fun extract99AddressesByGeometry(lines: List<OcrWord>): Pair<String?, String?>? {
        val legs = lines.filter { leg99LineRe.containsMatchIn(it.text.trim()) }.sortedBy { it.top }
        if (legs.size < 2) return null
        fun under(i: Int): String? {
            val leg = legs[i]
            val h = (leg.bottom - leg.top).coerceAtLeast(1)
            val limit = legs.getOrNull(i + 1)?.top ?: (leg.bottom + 5 * h)
            val cands = lines.filter { l ->
                l !== leg && l.top >= leg.bottom - h / 3 && l.top < limit &&
                    kotlin.math.abs(l.left - leg.left) <= 2 * h && !leg99LineRe.containsMatchIn(l.text.trim())
            }.sortedBy { it.top }
            val parts = ArrayList<String>()
            var prevBottom = leg.bottom
            for (l in cands) {
                val t = l.text.trim().replace(Regex("""^[•●·o©]\s+"""), "")
                if (l.top - prevBottom > 1.2 * h) break
                if (t.length < 3 || notAddress99Re.containsMatchIn(t) || (map99LabelRe.matches(t) && t.count { it.isLetter() } >= 3)) continue
                parts.add(t)
                prevBottom = l.bottom
            }
            return parts.joinToString(", ").replace(Regex(""",\s*,"""), ",").trim(' ', ',').takeIf { it.length >= 5 && isLikelyAddress(it) }
        }
        val p = under(0); val d = under(legs.size - 1)
        return if (p == null && d == null) null else p to d
    }

    /** "~X km" / "~X m" do card do inDrive a partir do texto bruto do OCR. */
    fun inDriveCardPickupKmFromOcr(ocrJoined: String): Double? = inDriveCardPickupKm(sanitizeOcrText(ocrJoined))

    /**
     * Distância até o embarque informada no card do inDrive. Prioriza o formato explícito "R$ x/km ~y km";
     * a regex genérica casava antes com o km de um pino do mapa ("2,0 km | 7 min | ... | PIX") e invertia
     * embarque e viagem.
     */
    /**
     * Pinos do inDrive lidos por BLOCO do OCR (cada balão do mapa traz o seu "X min" e "Y km" juntos).
     * O embarque é o balão cuja distância bate com o "~X km" do card. Evita casar tempos e distâncias pela
     * ordem em que o OCR leu as linhas — o que invertia o tempo de embarque e o de viagem.
     * Retorna (embarque, viagem) ou null.
     */
    fun assignInDriveBubbleLegs(bubbleLegs: List<Pair<Double, Int>>, ocrJoined: String): Pair<Pair<Double, Int>, Pair<Double, Int>>? {
        val legs = bubbleLegs.distinct()
        if (legs.size != 2) return null
        val cardKm = inDriveCardPickupKm(sanitizeOcrText(ocrJoined)) ?: return null
        val pickup = legs.minByOrNull { abs(it.first - cardKm) } ?: return null
        val trip = legs.first { it !== pickup && it != pickup }
        // Se as duas distâncias forem quase iguais, o "~X km" não decide com segurança
        if (abs(legs[0].first - legs[1].first) < 0.15) return null
        return pickup to trip
    }

    fun inDriveCardPickupKm(text: String): Double? {
        inDriveCardPerKmTildeRe.find(text)?.let { m ->
            toDouble(m.groupValues[1])?.let { return if (m.groupValues[2].equals("m", ignoreCase = true)) it / 1000.0 else it }
        }
        val m = inDriveCardPickupKmRe.find(text) ?: return null
        return toDouble(m.groupValues[1].ifEmpty { m.groupValues[2] })
    }

    // Formatos de avaliação do passageiro: "4.76 (42)", "★ 4.95", "4.95 ★", "4,94 395 corridas", "4,90 +999 corridas"
    private val ratingWithCountRe = Regex("""\b([345][.,]\d{1,2})\s*(?:\(\d+\)|\+?\d+\s*corridas)""")
    private val ratingWithStarRe = Regex("""(?:★|⭐)\s*([345][.,]\d{1,2})|([345][.,]\d{1,2})\s*(?:★|⭐)""")

    // Palavras que caracterizam um card legítimo de oferta nos apps (Uber e 99)
    private val uberDestinationModeRe = Regex("""modo\s+(?:de\s+)?destino""", RegexOption.IGNORE_CASE)

    private val offerCardIndicatorsRe = Regex(
        """\b(aceitar|atender|confirmar|responder|receber|deslize|deslizar|tocar|corrida|corridas|chamada|passageiro|embarque|desembarque|destino|tenho\s*interesse|fazer\s*viagem|exclusivo|radar|solicitação|solicitacao|proposta|nova\s*viagem|nova\s*corrida|oferta|pgto|tarifa\s*base|99|99pop|99plus|99moto|99comfort|99poupa|99negocia|99entrega|confort|táxi|taxi|entrega|uberx|comfort|black|flash|vip|uberpromo)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Palavras que indicam corrida já em andamento, navegação em rota ou abastecimento (NÃO são ofertas)
    private val activeNavigationIndicatorsRe = Regex(
        """\b(navegar|iniciar|destino\s*de|posto\s*|abastece|gasolina|etanol|limite\s*\d+|dirija-se|rota)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isScheduledReservation(texts: List<String>, joined: String = texts.joinToString(" | ")): Boolean {
        val lower = joined.lowercase()

        // Se NÃO contém nenhuma menção a reserva, agendada ou reserve, não é reserva
        val hasMention = lower.contains("reserva") || lower.contains("reserve") || lower.contains("agendad")
        if (!hasMention) return false

        // Padrões explícitos de corrida agendada / Uber Reserve:
        val explicitReservePattern = Regex(
            """\b(uber\s*reserve|comfort\s*reserve|black\s*reserve|corrida\s*reservada|viagem\s*reservada|próxima\s*reserva|proxima\s*reserva|viagem\s*agendada|corrida\s*agendada|partida\s*programada|partida\s*no\s*dia|partida\s*amanh[ãa]|partida\s*às\s*\d{1,2}h|\d{1,2}/\d{1,2}\s*às\s*\d{1,2}h)\b""",
            RegexOption.IGNORE_CASE
        )

        if (!explicitReservePattern.containsMatchIn(joined)) {
            // Apenas menção informativa no fundo (ex: "Agenda de viagens", "14 novas solicitações de reserva", "Promoções + Aeroportos Reservas")
            // NÃO é uma oferta de reserva!
            return false
        }

        // Se possui categoria de corrida instantânea padrão (UberX, Comfort, Black, Flash, 99Pop, etc.)
        // E NÃO tem "Uber Reserve" / "Comfort Reserve" / "Black Reserve" como tipo de corrida:
        val isInstantCategory = Regex("""\b(uberx|99pop|99plus|99comfort|99moto|99poupa|99negocia|flash|uberpromo|prioridade)\b""", RegexOption.IGNORE_CASE).containsMatchIn(joined)
        val hasReserveCategory = Regex("""\b(?:uber|comfort|black)\s*reserve\b""", RegexOption.IGNORE_CASE).containsMatchIn(joined)

        if (isInstantCategory && !hasReserveCategory) {
            // É uma corrida instantânea legítima com banner informativo no fundo. Permite processar normalmente!
            return false
        }

        return true
    }

    /** Motivo do último descarte em [parse] (diagnóstico). */
    @Volatile
    var lastRejectReason: String? = null
        private set

    private val oddSpacesRe = Regex("[\u00a0\u2007\u202f]")

    /** Espaços não separáveis (\u00a0, \u202f…) viram espaço comum. */
    fun normalizeSpaces(t: String): String = if (t.any { it == '\u00a0' || it == '\u2007' || it == '\u202f' }) oddSpacesRe.replace(t, " ") else t

    private fun reject(reason: String): Offer? {
        lastRejectReason = reason
        return null
    }

    private val cardRateRe = Regex("""R\$\s*(\d+)(?:[.,](\d{1,2}))?\s*/\s*km""", RegexOption.IGNORE_CASE)

    /**
     * 99 (OCR): vírgula perdida no valor — 27/11 15:15 "RS2100R" (R$ 21,00) lido como R$ 210. O R$/km do próprio card
     * ("RS305/km" = R$ 3,05) confere: se o valor não bate com ele e o valor ÷ 10 ou ÷ 100 bate, fica o que bate.
     */
    /** R$/km impresso no card da 99 ("R$2,76/km", "RS280/km" = 2,80); null se ilegível. */
    private fun card99Rate(joined: String): Double? {
        val m = cardRateRe.find(joined) ?: return null
        var rate = (m.groupValues[1] + if (m.groupValues[2].isNotEmpty()) "." + m.groupValues[2] else "").toDoubleOrNull() ?: return null
        if (m.groupValues[2].isEmpty() && rate >= 20.0) rate /= 100.0
        return rate.takeIf { it in 0.5..15.0 }
    }

    private fun fix99PriceByRate(price: Double, joined: String, totalKm: Double): Double {
        if (totalKm <= 0.1) return price
        val m = cardRateRe.find(joined) ?: return price
        var rate = (m.groupValues[1] + if (m.groupValues[2].isNotEmpty()) "." + m.groupValues[2] else "").toDoubleOrNull() ?: return price
        if (m.groupValues[2].isEmpty() && rate >= 20.0) rate /= 100.0
        if (rate !in 0.5..15.0) return price
        fun fits(p: Double) = kotlin.math.abs(p / totalKm - rate) / rate <= 0.15
        if (fits(price)) return price
        return listOf(price / 10.0, price / 100.0).firstOrNull { it >= 4.0 && fits(it) } ?: price
    }

    private val iconDigitTripRe = Regex("""(?<![\d,.])(\d)(\d{1,3})\s*min\s*\((\d+(?:,\d+)?)\s*(km|m)\)""", RegexOption.IGNORE_CASE)

    // Ícone do trecho lido como letra colada ("O3 min (319 m)") ou como "9" solto ("9 18 min (5,3 km)") — 04/12 no A11
    private val iconPrefixLegRe = Regex("""^\s*(?:[OoQD@©®]|9\s)\s*(?=\d{1,3}\s*min\s*\()""")

    private fun fix99IconPrefix(t: String): String = iconPrefixLegRe.replace(t, "")

    // Card de oferta da Uber que aparece por cima do painel da 99 (tela dividida em 3 no A11, 04/12): R$ 16,07 e
    // R$ 25,01 da Uber viraram "ofertas da 99", e o R$ 51,42 da Uber estragou a leitura do R$ 15,38 da 99.
    private val uberCardMarkerRe = Regex(
        """\bUber\s?X\b|\bComfort\b|\bUber\s?(?:Black|Flash|Moto|Bag)\b|Est\.?\s*de\s*R|\+\s*R\S{0,2}\s*\d+[.,]\d+\s*inclu[íi]do|Tenho interesse|Radar de Viagens""",
        RegexOption.IGNORE_CASE,
    )
    private val uberCardEndRe = Regex("""^\W{0,2}(?:Aceitar|Tenho interesse)\W{0,2}$""", RegexOption.IGNORE_CASE)
    private val priceOnlyRe = Regex("""^\W{0,2}\d?\s*R\S{0,2}\s*\d+[.,]?\d*\W{0,2}$""")
    private val strong99OfferRe = Regex("""pgto|pagto|dinheiro|corridas|negocia|aceitar por|perfil premium|cart[aã]o verif|tarifa base|escolher""", RegexOption.IGNORE_CASE)

    // Tela do próprio Amigão (histórico) lida pelo OCR quando cobre a 99: virava "oferta da 99" de R$ 14,06 (04/12). Com
    // a barra de abas: a versão ao lado do título ("v1.5.118 (245)"), "📮 Correios: Gopoúva" sob os endereços, os
    // horários "(1º marcador)" e as abas "Corridas Semáforo Assistente Ajustes" (14/12 10:23, aceite falso)
    private val amigaoScreenRe = Regex(
        """Toque longo no card|\$/Hora:|Busca:\s*[\d.,]+\s*km|HIST[OÓ]RIC\w*\s*\|\s*v1\.\d|""" +
            """(?:^|\|)\s*v1\.\d+\.\d+\s*\(\d+\)\s*(?:\||$)|(?:^|\|)[^|]{0,4}Correios:\s|\d\s*[°º]\s*marcador\)|""" +
            """Sem[aá]foro[\s|]+Assistente|""" +
            // Página da campanha da 99: "Finalização: sem corrida aceita ainda" virou aceite falso (15/12 10:54)
            """sem corrida aceita ainda|Fase\s*\d+\s*:\s*\d+\s*corridas""",
        RegexOption.IGNORE_CASE)

    /** Tela do próprio Amigão lida no lugar da plataforma (histórico com "CORRIDA ACEITA" nos cards: 07/12 04:19 e 06:23). */
    fun isAmigaoScreen(texts: List<String>): Boolean = amigaoScreenRe.containsMatchIn(texts.joinToString(" | "))

    // Apps recentes do Android ("Fechar tudo", "3 aplicativos ativos"): miniaturas de vários apps juntas, nada é a tela
    // viva da plataforma (15/12 10:54: a página da campanha do Amigão na miniatura virou aceite falso na 99)
    private val recentsScreenRe = Regex("""(?:^|\|)\s*Fechar tudo\s*(?:\||$)|\b\d+\s+aplicativos?\s+ativos?\b""", RegexOption.IGNORE_CASE)

    fun isRecentsScreen(texts: List<String>): Boolean = recentsScreenRe.containsMatchIn(texts.joinToString(" | "))

    /** Índices dos textos do card da Uber (do nome do produto até o "Aceitar"/"Tenho interesse"). Vazio = sem card. */
    fun uberCardIndices(texts: List<String>): IntRange {
        val first = texts.indexOfFirst { uberCardMarkerRe.containsMatchIn(it) }
        if (first < 0) return IntRange.EMPTY
        val start = if (first > 0 && priceOnlyRe.matches(texts[first - 1].trim())) first - 1 else first
        val end = (first until texts.size).firstOrNull { uberCardEndRe.matches(texts[it].trim()) } ?: texts.lastIndex
        return start..end
    }

    /**
     * 99 (OCR): o ícone do trecho vira um dígito colado ao tempo — 27/11 15:15 "917 min (6,3 km)" = 17 min, descartada
     * como leitura absurda e a corrida ficou com R$ 0. Só tira o dígito quando o tempo sem ele fica coerente com a
     * distância (3 a 90 km/h) e com ele não fica.
     */
    private fun fix99IconDigit(t: String): String = iconDigitTripRe.replace(t) { m ->
        val (_, rest, dist, unit) = m.destructured
        val km = (dist.replace(',', '.').toDoubleOrNull() ?: return@replace m.value) / (if (unit.equals("m", true)) 1000.0 else 1.0)
        fun plausible(min: Int) = min > 0 && (km / (min / 60.0)) in 3.0..90.0
        // 2 dígitos: só o "9" do ícone ("99 min (2,9 km)" = 9 min, 04/12 no A11); "19 min (500 m)" fica como está
        if (rest.length == 1 && m.groupValues[1] != "9") return@replace m.value
        val full = (m.groupValues[1] + rest).toInt()
        if (!plausible(full) && plausible(rest.toInt())) "$rest min ($dist $unit)" else m.value
    }

    fun parse(
        texts: List<String>,
        source: String,
        explicitPickupKm: Double? = null,
        explicitPickupMin: Int? = null,
        explicitTripKm: Double? = null,
        explicitTripMin: Int? = null,
        // A seleção da corrida no inDrive já foi confirmada pela árvore de acessibilidade ("Aceitar por",
        // PointA/PointB). O OCR pode não enxergar o botão (cortado na tela dividida / lido como "Preço justo").
        inDriveSelectionConfirmed: Boolean = false,
    ): Offer? {
        if (texts.isEmpty()) return reject("sem textos")
        // Uber 4.60x separa "R$ 47,07" e "17.8 km" com espaço não separável: o \s das regras não casa com ele
        val plainTexts = texts.map(::normalizeSpaces)
        // OCR (inDrive e 99) costuma ler "R$" como "RS"/"R5" (ex: "RS 10 o Preço justo", "RS7,80")
        val fixedTexts = if (source.equals("inDrive", ignoreCase = true) || source.equals("99", ignoreCase = true)) {
            plainTexts.map { t -> t.replace(ocrCurrencyRe) { "R\$ " } }
                .let { l -> if (source.equals("99", ignoreCase = true)) l.map(::fix99IconDigit).map(::fix99IconPrefix) else l }
        } else plainTexts
        if (source.equals("99", ignoreCase = true) && amigaoScreenRe.containsMatchIn(fixedTexts.joinToString(" | "))) {
            return reject("99: tela do Amigão na área da 99")
        }
        if (source.equals("99", ignoreCase = true) && recentsScreenRe.containsMatchIn(fixedTexts.joinToString(" | "))) {
            return reject("99: tela de apps recentes")
        }
        val texts = if (source.equals("99", ignoreCase = true)) {
            val uber = uberCardIndices(fixedTexts)
            if (uber.isEmpty()) fixedTexts else {
                val rest = fixedTexts.filterIndexed { i, _ -> i !in uber }
                if (!strong99OfferRe.containsMatchIn(rest.joinToString(" | "))) return reject("99: só o card da Uber na área da 99")
                rest
            }
        } else fixedTexts
        val joined = texts.joinToString(" | ")

        // Regra de Exclusão: Reservas da Uber (Uber Reserve / Próxima reserva / Viagens agendadas futuras)
        // Reservas são agendadas para horários futuros ou dia seguinte. Não devem ser interpretadas como ofertas de corrida instantâneas do dia!
        // Não descarta se for corrida instantânea legítima (UberX, Comfort, 99Pop) apenas com banner informativo no fundo!
        if (isScheduledReservation(texts, joined)) {
            android.util.Log.i("amigão", "Ignorando oferta/card de corrida agendada (Uber Reserve) em $source")
            return reject("reserva agendada")
        }

        // 1. REGRA ESPECÍFICA DO INDRIVE:
        // Na lista geral do inDrive aparecem dezenas de corridas juntas.
        // Só devemos analisar e exibir a tarja quando o motorista TOCAR / SELECIONAR uma corrida
        // (a tela de detalhes da corrida selecionada SEMPRE tem o botão "Aceitar por R$ XX").
        if (source.equals("inDrive", ignoreCase = true)) {
            val isSelectedRide = inDriveSelectionConfirmed || joined.contains("Aceitar por", ignoreCase = true)
            if (!isSelectedRide) {
                // Está na lista geral de ofertas: não exibe a tarja
                return reject("inDrive: lista geral (corrida não selecionada)")
            }
        } else {
            // Regra para Uber e 99:
            // Se for tela de navegação de corrida já em andamento (ex: botão "Navegar" com "Destino de..."), ignora!
            val hasNavigate = joined.contains("navegar", ignoreCase = true)
            val hasActiveTrip = joined.contains("destino de", ignoreCase = true) || joined.contains("iniciar", ignoreCase = true)
            if (hasNavigate && hasActiveTrip && !joined.contains("aceitar", ignoreCase = true)) {
                return reject("tela de navegação (navegar + iniciar/destino de, sem aceitar)")
            }

            // Uber no Modo Destino: a tela inicial navega até o destino do motorista ("15 min | 4,5 km") com o ganho do
            // dia no topo ("Página inicial | R$ 42,45") — virava oferta de R$ 32,08 a cada 30 s (03/12). Oferta de
            // verdade nesse modo chega com o botão Aceitar.
            if (source.equals("Uber", ignoreCase = true) && uberDestinationModeRe.containsMatchIn(joined) &&
                !joined.contains("aceitar", ignoreCase = true)) {
                return reject("Uber: Modo Destino (navegação até o destino do motorista, sem oferta)")
            }
            val isOfferCard = offerCardIndicatorsRe.containsMatchIn(joined)
            // No 99, se não encontrou palavra-chave exata mas tem preço e trechos válidos, permite prosseguir
            if (!isOfferCard && !source.equals("99", ignoreCase = true)) {
                return reject("sem indicador de card de oferta")
            }
        }

        // 99: navegação de uma corrida JÁ aceita ("Chegue antes de", "Corrida aceita", "km/h", "Tempo semelhante")
        // não é card de oferta — a rota e o valor da corrida em andamento viravam tarja sem oferta.
        if (source.equals("99", ignoreCase = true) && is99NavigationScreen(joined)) {
            return reject("99: tela de navegação (corrida em andamento)")
        }

        // 2. Extração do Preço da Corrida
        var price = parsePrice(texts, joined, source) ?: return reject("preço não encontrado")
        if (price < 4.0) return reject("preço < R$ 4")

        // 3. Extração da Nota do Passageiro
        val rating = parseRating(joined)
        val trips = passengerTrips(joined)

        // 4a. 99 — card compacto ("Solicitações (1) Nova"): só o trecho de EMBARQUE + R$/km da corrida inteira.
        // Antes, o embarque era tomado como a corrida toda (R$ 24,80 / 1,4 km = R$ 17,7/km → descartada).
        val compact99 = if (source.equals("99", ignoreCase = true)) parse99Compact(joined, price) else null
        val tripMinUnknown = compact99 != null

        // 4. Extração de Distância e Tempo (considerando balões do mapa, trechos e fallback do inDrive)
        val dt = if (compact99 != null) {
            compact99
        } else if (explicitPickupKm != null && explicitTripKm != null) {
            DistanceTimeResult(
                explicitPickupKm,
                explicitPickupMin ?: 0,
                explicitTripKm,
                explicitTripMin ?: 0
            )
        } else {
            parseDistanceAndTime(joined, source, price, explicitPickupKm, explicitTripKm)
        } ?: return reject("trechos (km/min) não encontrados")
        val totalKm = dt.pickupKm + dt.tripKm
        val totalMin = dt.pickupMin + dt.tripMin
        if (totalKm <= 0.1 || totalMin <= 0) return reject("total km/min zerado")
        // Leitura absurda = texto que não é card de oferta (ex: tela do próprio Amigão lida como 99:
        // "130 km" de embarque e "3000 min"). Nenhuma oferta real tem embarque > 60 km/120 min ou total > 300 km/360 min.
        if (dt.pickupKm > 60.0 || dt.pickupMin > 120 || totalKm > 300.0 || totalMin > 360) {
            android.util.Log.w("amigão", "Descartando leitura absurda de $source: ${dt.pickupKm}km/${dt.pickupMin}min + ${dt.tripKm}km/${dt.tripMin}min")
            return reject("leitura absurda")
        }

        if (source.equals("99", ignoreCase = true)) {
            price = fix99PriceByRate(price, joined, totalKm)
            // O R$/km do próprio card confere os trechos: "47 min (11 km)" no lugar de "7 min (1,1 km)" dava 16,6 km
            // numa corrida de R$ 26,20 a R$ 3,87/km (6,8 km) — 27/11
            card99Rate(joined)?.let { rate ->
                val off = abs(price / totalKm - rate) / rate
                if (off > 0.4) return reject("99: km não confere com o R$/km do card (%.2f/km lido, card %.2f/km)".format(price / totalKm, rate))
            }
        }

        // 5. Validação de Sanidade e Detecção de Leitura Parcial:
        val calcPerHour = price / (totalMin / 60.0)
        val calcPerKm = price / totalKm

        // Regra de Ouro: Na Uber, uma oferta completa consiste OBRIGATORIAMENTE em:
        // 1. Trecho de Embarque (tempo e distância até o passageiro)
        // 2. Trecho de Viagem (tempo e distância com o passageiro)
        // Se a leitura contiver apenas 1 trecho na Uber, trata-se de leitura parcial (apenas embarque):
        if (source.equals("Uber", ignoreCase = true)) {
            val hasPickup = (dt.pickupKm > 0.01 || dt.pickupMin > 0)
            val hasTrip = (dt.tripKm > 0.05 && dt.tripMin > 0)
            if (!hasPickup || !hasTrip) {
                android.util.Log.w("amigão", "Descartando leitura parcial da Uber (requer Embarque + Viagem): pickup=${dt.pickupKm}km/${dt.pickupMin}min, trip=${dt.tripKm}km/${dt.tripMin}min")
                return reject("Uber: falta embarque ou viagem")
            }
        }

        // Regra Estrita inDrive: OBRIGATORIAMENTE 2 leituras de tempo e 2 leituras de deslocamento (Embarque e Viagem)!
        // Se faltar embarque ou viagem, ou se a leitura for parcial, descarta e não exibe a tarja para não gerar valor errado!
        if (source.equals("inDrive", ignoreCase = true)) {
            val hasPickup = (dt.pickupKm > 0.01 && dt.pickupMin > 0)
            val hasTrip = (dt.tripKm > 0.05 && dt.tripMin > 0)
            if (!hasPickup || !hasTrip) {
                android.util.Log.w("amigão", "Descartando leitura parcial do inDrive (requer 2 leituras de tempo e 2 de deslocamento): pickup=${dt.pickupKm}km/${dt.pickupMin}min, trip=${dt.tripKm}km/${dt.tripMin}min")
                return reject("inDrive: falta embarque ou viagem")
            }
        }

        // Na 99, se o preço for moderado/alto (>= R$ 12) e apenas um trecho minúsculo (< 1.2km) foi capturado,
        // é comprovadamente leitura parcial do embarque:
        if (source.equals("99", ignoreCase = true)) {
            if ((dt.pickupKm <= 0.01 || dt.pickupMin <= 0) && dt.tripKm < 1.2 && price >= 12.0) {
                android.util.Log.w("amigão", "Descartando leitura parcial da 99 (preço R$ $price com trecho único de ${dt.tripKm}km)")
                return reject("99: só trecho minúsculo com preço alto")
            }
        }

        // Plausibilidade física de cada trecho (minutos mal lidos pelo OCR: "23,7 km em 2 min", "0,2 km em 92 min")
        implausibleLeg(dt.pickupKm, dt.pickupMin)?.let { return reject("embarque implausível: $it") }
        if (!tripMinUnknown) implausibleLeg(dt.tripKm, dt.tripMin)?.let { return reject("viagem implausível: $it") }

        // R$/hora acima de 150 não é real (confirmado pelo motorista): leitura parcial de tempo
        if (!tripMinUnknown && calcPerHour > MAX_PLAUSIBLE_PER_HOUR) {
            return reject("R$/hora irreal (${calcPerHour.toInt()}/h > ${MAX_PLAUSIBLE_PER_HOUR.toInt()})")
        }

        // Valor hora absurdo gerado por leitura parcial de tempo (ex: R$ 36 lendo apenas 2 min de busca)
        if (!tripMinUnknown && calcPerHour > 300.0) {
            return reject("R$/hora absurdo")
        }

        // Tarifa por km absurda em corridas médias/longas (ex: R$ 36 lendo apenas 0.5 km de busca -> R$ 72/km)
        if (price >= 12.0 && calcPerKm > 12.0) {
            return reject("R$/km absurdo (>12)")
        }
        if (price >= 20.0 && calcPerKm > 7.0) {
            return reject("R$/km absurdo (>7)")
        }

        // Corrida de R$ 15+ no Brasil nunca tem percurso total menor que 1.2km
        if (price >= 15.0 && totalKm < 1.2) {
            return reject("percurso curto demais para o preço")
        }

        // Extrai endereços de embarque e destino para notificações estilo Zeca e Street View
        // "Rua Laranjal, Bela Vista, Guarulhos, 1 parada": a contagem de paradas não faz parte do endereço
        val stopTagRe = Regex(""",?\s*\+?\s*\d\s*paradas?\b\.?""", RegexOption.IGNORE_CASE)
        val (pickupAddr, dropoffAddr) = extractAddresses(texts, source).let { (p, d) ->
            p?.replace(stopTagRe, "")?.let { cleanAddress(it) }?.trim(' ', ',')?.takeIf { isLikelyAddress(it) } to
                d?.replace(stopTagRe, "")?.let { cleanAddress(it) }?.trim(' ', ',')?.takeIf { isLikelyAddress(it) }
        }

        return Offer(
            source = source,
            price = price,
            pickupKm = dt.pickupKm,
            pickupMin = dt.pickupMin,
            tripKm = dt.tripKm,
            tripMin = dt.tripMin,
            rating = rating,
            rawTexts = texts,
            tripMinUnknown = tripMinUnknown,
            pickupAddress = pickupAddr,
            dropoffAddress = dropoffAddr,
            stopCount = if (source.equals("inDrive", ignoreCase = true)) 0 else countStops(texts.joinToString(" | ")),
            passengerTrips = trips?.count,
            passengerTripsPlus = trips?.plus ?: false,
        )
    }

    /** Corridas do passageiro: [count] e se é "mais de" ("+999 corridas"). */
    data class PassengerTrips(val count: Int, val plus: Boolean)

    // Depois da nota: "4,85 (438)" / "t4.94 (589)" (Uber/inDrive), "4,97 * +999 corridas" / "4,94*613 corridas" (99; o OCR lê a estrela como * ou t)
    private val passengerTripsRe = Regex(
        """(?<![\d.,])[345][.,]\d{1,2}\s*[*★⭐]?\s*(?:\((\d{1,5})\)|(\+)?\s*(\d{1,5})\s*corridas\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val newPassengerRe = Regex("""\bpassageir[oa]\s+nov[oa]\b|\bnov[oa]\s+passageir[oa]\b""", RegexOption.IGNORE_CASE)

    fun passengerTrips(text: String): PassengerTrips? {
        passengerTripsRe.find(text)?.let { m ->
            m.groupValues[1].toIntOrNull()?.let { return PassengerTrips(it, false) }
            m.groupValues[3].toIntOrNull()?.let { return PassengerTrips(it, m.groupValues[2].isNotEmpty()) }
        }
        return if (newPassengerRe.containsMatchIn(text)) PassengerTrips(0, false) else null
    }

    private val pinRequestRe = Regex(
        """\bpin\s+d[oa]\s+(?:passageir|usu[aá]ri|cliente)|(?:digite|insira|inserir|informe|pe[cç]a|solicite|pedir|confirme|confirmar)\s+(?:o\s+)?(?:pin|c[oó]digo)\b|""" +
            """c[oó]digo\s+d[oa]\s+(?:passageir|usu[aá]ri|cliente)|\bpin\s+de\s+(?:4|quatro)\s+d[ií]gitos|^pin\s+de\s+(?:seguran[cç]a|verifica[cç][aã]o)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Uber e 99 pedem, em algumas viagens, o PIN do passageiro — que substitui o botão "Iniciar viagem".
     * O pedido do PIN marca o INÍCIO da viagem (o passageiro está no carro).
     */
    fun isPinRequest(text: String): Boolean = pinRequestRe.containsMatchIn(text.trim())

    private val moneyOnlyRe = Regex("""^R\$\s?(\d{1,3}(?:\.\d{3})*|\d+),(\d{2})$""")

    /**
     * Ganhos de HOJE na tela inicial da Uber ("Página inicial | R$ 87,39 | HOJE"). Quando sobe, a corrida com
     * aquele valor foi paga = concluída (22/11 14:21: R$ 79,32 → R$ 87,39 = R$ 8,07). Null fora dessa tela.
     */
    fun uberDayEarnings(texts: List<String>): Double? {
        val head = texts.take(4).map { it.trim() }
        val i = head.indexOfFirst { it.equals("Página inicial", ignoreCase = true) || it.equals("Pagina inicial", ignoreCase = true) }
        if (i < 0) return null
        val m = moneyOnlyRe.find(texts.getOrNull(i + 1)?.trim() ?: return null) ?: return null
        return "${m.groupValues[1].replace(".", "")}.${m.groupValues[2]}".toDoubleOrNull()
    }

    private val rewardRe = Regex("""inclui\s*r[s$]\s?(\d{1,3}(?:\.\d{3})*|\d+),(\d{2})\s*em\s*recomp""", RegexOption.IGNORE_CASE)
    private val earnDayRe = Regex("""ganhos\s+do\s+dia\s*\((\d{1,2})\s+de\s+([a-zç]{3})[^)]*\)\s*\|?\s*r[s$]\s?(\d{1,3}(?:\.\d{3})*|\d+),(\d{2})""", RegexOption.IGNORE_CASE)
    private val months = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

    data class DayEarnings99(val day: Int, val month: Int, val total: Double, val rewards: Double)

    /**
     * 99 "Central de ganhos": "Ganhos do dia (30 de nov) | R$302,09 | Inclui R$52,54 em recompensas". O valor das
     * corridas no histórico é o da oferta, sem o extra das recompensas (30/11: corridas R$ 249 + R$ 52,54 = R$ 302,09).
     */
    fun dayEarnings99(joined: String): DayEarnings99? {
        val r = rewardRe.find(joined) ?: return null
        val rewards = "${r.groupValues[1].replace(".", "")}.${r.groupValues[2]}".toDoubleOrNull() ?: return null
        val d = earnDayRe.find(joined) ?: return null
        val day = d.groupValues[1].toIntOrNull() ?: return null
        val month = months.indexOf(d.groupValues[2].lowercase()).takeIf { it >= 0 }?.plus(1) ?: return null
        val total = "${d.groupValues[3].replace(".", "")}.${d.groupValues[4]}".toDoubleOrNull() ?: return null
        if (rewards > total) return null
        return DayEarnings99(day, month, total, rewards)
    }

    private val cancelFeeLabelRe = Regex("""taxa\s*de\s*(?:\|\s*)?desloc""", RegexOption.IGNORE_CASE)
    private val cancelFeeMoneyRe = Regex("""r[s$]\s*(?:\|\s*)?(\d{1,3}),(\d{2})""", RegexOption.IGNORE_CASE)
    private val detailDateRe = Regex("""(\d{2})/(\d{2})/(\d{4})\s+(\d{2}):(\d{2})""")

    private val historyMoneyRe = Regex("""^\W*r[s$]\s?(\d{1,3}),(\d{2})\b""", RegexOption.IGNORE_CASE)

    /**
     * 99 "Histórico de corridas": "27/11/2026 06:32 | … | R$14,80 >". O OCR embaralha a ordem (27/11 11:45), então só
     * vale a leitura com o MESMO número de datas e de valores, casados na ordem em que aparecem. Retorna (instante, valor).
     */
    fun rideHistory99(texts: List<String>): List<Pair<Long, Double>> {
        if (texts.none { it.contains("histórico de corridas", true) || it.contains("historico de corridas", true) }) return emptyList()
        val dates = texts.mapNotNull { t ->
            detailDateRe.find(t)?.destructured?.let { (dd, mm, yyyy, hh, mi) ->
                java.util.Calendar.getInstance().apply { clear(); set(yyyy.toInt(), mm.toInt() - 1, dd.toInt(), hh.toInt(), mi.toInt(), 0) }.timeInMillis
            }
        }
        val values = texts.mapNotNull { t -> historyMoneyRe.find(t.trim())?.let { "${it.groupValues[1]}.${it.groupValues[2]}".toDoubleOrNull() } }
            .filter { it > 0.0 }
        if (dates.isEmpty() || dates.size != values.size) return emptyList()
        // A lista da 99 vem da mais recente para a mais antiga: fora dessa ordem a leitura está embaralhada
        if (dates.zipWithNext().any { (a, b) -> b >= a }) return emptyList()
        return dates.zip(values)
    }

    /** Valor da taxa de deslocamento: o OCR não segue a ordem da tela, é o 1º R$ até 140 caracteres depois do rótulo. */
    private fun cancelFeeValue(joined: String): Double? {
        val label = cancelFeeLabelRe.find(joined) ?: return null
        val m = cancelFeeMoneyRe.find(joined.substring(label.range.last + 1).take(140)) ?: return null
        return "${m.groupValues[1]}.${m.groupValues[2]}".toDoubleOrNull()?.takeIf { it > 0.0 }
    }

    /**
     * 99: resumo do cancelamento da corrida aceita — "Passageiro cancelou a corrida.", "Passageiro cancelou. TF não
     * afetada … até o local de embarque", "Política de cancelamento" (14/12 10:05). Não é tela de corrida em andamento.
     * O "OK, corrida cancelada" sem autor não entra: é de oferta e fica minutos na tela com a corrida andando (09/12).
     */
    fun isCancelSummary(texts: List<String>): Boolean = texts.any { cancelSummaryRe.containsMatchIn(it) }

    private val cancelSummaryRe = Regex("""\bcancelou\b|pol[ií]tica de cancelamento""", RegexOption.IGNORE_CASE)

    /** O aviso diz que o PASSAGEIRO cancelou, na própria frase ("Passageiro cancelou a corrida.", "cancelada pelo passageiro"). */
    fun passengerCanceled(lowerText: String): Boolean = passengerCancelRe.containsMatchIn(lowerText)

    private val passengerCancelRe = Regex(
        """(?:passageir[oa]|usuári[oa]|usuari[oa]|cliente)\s+cancelou|cancelad[oa]\s+pel[oa]\s+(?:passageir|usuári|usuari|cliente)""",
        RegexOption.IGNORE_CASE)

    /**
     * 99, logo após o cancelamento com taxa: "Você cancelou a corrida | Taxa de Deslocamento | + Corrida na Boa |
     * Política de cancelamento | Ajuda | Confirm | +R$5,00" (26/11 09:18) ou, quando o passageiro cancela,
     * "Passageiro cancelou. TF não afetada | Taxa de Deslocamento | … | +R$5,00" (11/12 12:24, a taxa se perdia).
     * Retorna (valor, quem cancelou).
     */
    fun cancelScreenFee99(joined: String): Pair<Double, String>? {
        val by = when {
            passengerCanceledRe.containsMatchIn(joined) -> "passageiro"
            joined.contains("cancelou a corrida", ignoreCase = true) -> "motorista"
            else -> return null
        }
        return cancelFeeValue(joined)?.let { it to by }
    }

    private val passengerCanceledRe = Regex("""passageir[oa]\s+cancelou""", RegexOption.IGNORE_CASE)

    private val adjustedLabelRe = Regex("""ganhos\s+(?:aument|ajust|reduz|diminu|atualiz)""", RegexOption.IGNORE_CASE)
    private val estimateRe = Regex("""\besti[mn]\w*\s*:?\s*(?:\|\s*)?r[s$]\s?(\d{1,3}(?:\.\d{3})*|\d+),(\d{2})""", RegexOption.IGNORE_CASE)
    private val moneyAnyRe = Regex("""r[s$]\s?(\d{1,3}(?:\.\d{3})*|\d+),(\d{2})""", RegexOption.IGNORE_CASE)

    private val lastRideValueRe = Regex("""R[${'$'}S]\s*(\d{1,3}(?:\.\d{3})*),(\d{2})\s*\|\s*valor\s+da\s+[uú]ltima""", RegexOption.IGNORE_CASE)

    /**
     * Painel da tela inicial da 99: "R$11,62 | Valor da última | corrida >" (15/12 11:38, a corrida interrompida de
     * R$ 29,20 que a 99 ajustou para R$ 11,62). Retorna o valor, ou null se a tela não o mostra.
     */
    fun lastRideValue99(texts: List<String>): Double? {
        val m = lastRideValueRe.find(texts.joinToString(" | ")) ?: return null
        val v = "${m.groupValues[1].replace(".", "")}.${m.groupValues[2]}".toDoubleOrNull() ?: return null
        return v.takeIf { it in 1.0..1000.0 }
    }

    /**
     * 99 logo após o fim de corrida mais demorada que o previsto: "Ganhos aumentados | +R$23,80 | Estimado: R$19,80"
     * (11/12 13:01; o OCR leu "Estinade" e "Estimade"). Retorna (estimado, final): o final é o 1º valor depois do
     * rótulo que não é o estimado.
     */
    fun adjustedEarnings99(joined: String): Pair<Double, Double>? {
        val label = adjustedLabelRe.find(joined) ?: return null
        val est = estimateRe.find(joined) ?: return null
        fun value(m: MatchResult) = "${m.groupValues[1].replace(".", "")}.${m.groupValues[2]}".toDoubleOrNull()
        val estimate = value(est) ?: return null
        val final = moneyAnyRe.findAll(joined, label.range.last + 1)
            .firstOrNull { it.range.first !in est.range && it.range.first - label.range.last <= 80 }
            ?.let { value(it) } ?: return null
        if (estimate <= 0.0 || final <= 0.0 || kotlin.math.abs(final - estimate) < 0.01) return null
        return estimate to final
    }

    /**
     * 99 "Detalhes" da corrida cancelada: "Taxa de Desloc. R$ 5,00" + "26/11/2026 09:37" (26/11 17:06 o OCR trouxe
     * "Taxa de | Desloc. | GPS/ | 26/11/2026 09:37 | RS5,00"). Retorna (instante da tela, valor). Sem data, null.
     */
    fun cancelFee99(joined: String): Pair<Long, Double>? {
        val v = cancelFeeValue(joined) ?: return null
        val d = detailDateRe.find(joined) ?: return null
        val (dd, mm, yyyy, hh, mi) = d.destructured
        val cal = java.util.Calendar.getInstance().apply {
            clear(); set(yyyy.toInt(), mm.toInt() - 1, dd.toInt(), hh.toInt(), mi.toInt(), 0)
        }
        return cal.timeInMillis to v
    }

    /** Nome do passageiro no pedido de PIN ("Digite o PIN de Kel" → "Kel"); null se não houver. */
    fun pinPassengerName(text: String?): String? {
        val t = text?.trim() ?: return null
        return Regex("""\bpin\s+d[eoa]\s+([A-Za-zÀ-ÿ][A-Za-zÀ-ÿ'\-]{1,30})""", RegexOption.IGNORE_CASE).find(t)
            ?.groupValues?.get(1)?.takeIf { it.lowercase() !in setOf("passageiro", "passageira", "usuario", "usuário", "cliente", "seguranca", "segurança", "verificacao", "verificação") }
    }

    /**
     * inDrive, tela da corrida ("Cancelar viagem"): o nome vem logo antes da nota e do nº de avaliações —
     * [..., "Safety Icon", "Karen", "4.96", "(112)", endereço...] → "Karen". null se o padrão não aparecer.
     */
    fun inDriveRidePassenger(texts: List<String>): String? {
        val t = texts.map { it.trim() }
        for (i in 1 until t.size - 1) {
            if (!Regex("""^[1-5][.,]\d{1,2}$""").matches(t[i]) || !Regex("""^\(\d+\)$""").matches(t[i + 1])) continue
            val name = t[i - 1]
            if (name.length !in 2..40 || !Regex("""^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ'.\- ]*$""").matches(name)) return null
            if (name.lowercase() in setOf("safety icon", "navegar", "cancelar viagem", "mapa do google")) return null
            return name
        }
        return null
    }

    private val ratingRequestRe = Regex(
        """avalia(?:r|e)\s+(?:o\s+|a\s+|seu\s+|sua\s+)?(?:passageir|usu[aá]ri|cliente)|^avalie\b|^avaliar\s+[oa]\b|""" +
            // Uber: "Como foi sua viagem com X?"; 99/inDrive: "Como foi a corrida/viagem"
            """como\s+foi\s+(?:a\s+|sua\s+)?(?:viagem|corrida)|como\s+foi\s+(?:o|a)\s+(?:passageir|usu[aá]ri)|\bd[eê]\s+uma\s+nota\b|""" +
            """qual\s+(?:a\s+)?(?:sua\s+)?nota\s+para""",
        RegexOption.IGNORE_CASE,
    )
    private val ratingNotRequestRe = Regex("""voc[eê]\s+avaliou|avalie\s+(?:o\s+)?(?:app|aplicativo|o\s+inDrive|a\s+99|a\s+uber)""", RegexOption.IGNORE_CASE)

    /**
     * A plataforma pede a AVALIAÇÃO DO PASSAGEIRO — o único sinal definitivo de corrida concluída.
     * "Você avaliou" (detalhes de corrida antiga) e "Avalie o app" não contam.
     */
    fun isPassengerRatingRequest(text: String): Boolean {
        val s = text.trim()
        if (ratingNotRequestRe.containsMatchIn(s)) return false
        return ratingRequestRe.containsMatchIn(s)
    }

    private val stopCountRe = Regex("""\b(\d)\s*paradas?\b|\+\s*(\d)\s*paradas?""", RegexOption.IGNORE_CASE)
    private val oneStopRe = Regex("""\b(?:inclui|com)\s+(?:uma\s+|1\s+)?parada\b|\buma\s+parada\b""", RegexOption.IGNORE_CASE)

    /** Paradas anunciadas no card ("1 parada", "+2 paradas", "Inclui parada"). */
    fun countStops(text: String): Int {
        stopCountRe.find(text)?.let { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()?.let { return it.coerceIn(0, 5) } }
        return if (oneStopRe.containsMatchIn(text)) 1 else 0
    }

    // Instrução de rota no topo da tela de navegação: "70 m", "46 m", "1,2 km", "70 m Avenida Antônio Carlos"
    private val navInstructionRe = Regex("""^\s*\d{1,3}(?:[.,]\d)?\s*(?:m|km)\b""", RegexOption.IGNORE_CASE)
    private val cityCepRe = Regex("""^[\p{L}\s.]+-\s*[A-Z]{2}(?:,\s*\d{5}-?\d{3})?$""")
    private val navNoiseRe = Regex(
        """^(?:ir|navegar|chegue antes de.*|\d+\s*min.*|encontro com.*|cheguei|iniciar.*|finalizar.*|.*km/h.*)$""", RegexOption.IGNORE_CASE)

    /**
     * Endereço da ETAPA ATUAL no topo da tela de navegação (Uber e 99). Uber: 1ª linha é a instrução
     * ("70 m Avenida Antônio Carlos") e a 2ª o endereço ("Rua Manoel Herculino Cunha, 210" + "Guarulhos - SP,
     * 07131-270"). 99: a linha com o ponto ("• Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim
     * Adriana"), sozinha no início e depois abaixo da instrução. Olha só o começo da tela ([maxLines] textos).
     */
    fun extractNavHeaderAddress(texts: List<String>, maxLines: Int = 10): String? {
        val head = texts.take(maxLines).map { it.trim() }.filter { it.isNotEmpty() }
        // Regra do Send_Adress (Uber): o quadradinho ▪ marca a linha do DESTINO FIXO, que sempre tem número do
        // logradouro (a linha de manobra nunca tem). Se aparecer, ela vale; senão, segue a busca abaixo.
        for ((i, raw) in head.withIndex()) {
            val idx = when {
                navSquareOnlyRe.matches(raw) -> i + 1
                navSquareStartRe.containsMatchIn(raw) -> i
                else -> continue
            }
            val line = head.getOrNull(idx)?.replace(navSquareStartRe, "")?.trim() ?: continue
            if (!buildingNumberRe.containsMatchIn(line) || !isLikelyAddress(line)) continue
            var t = line
            val next = head.getOrNull(idx + 1)?.trim()
            if (next != null && cityCepRe.matches(next)) t = "$t, $next"
            return cleanAddress(t).trim(' ', ',')
        }
        for ((i, raw) in head.withIndex()) {
            var t = raw.replace(Regex("""^[•●·◦○o\-–*]\s+"""), "").replace(navSquareStartRe, "").trim()
            if (navInstructionRe.containsMatchIn(t) || navNoiseRe.matches(t)) continue
            if (systemLabelRe.containsMatchIn(t.lowercase())) continue
            if (!isLikelyAddress(t)) continue
            // Rua/avenida com número, ou local comercial seguido do logradouro
            if (!Regex("""\d""").containsMatchIn(t) && !t.contains(",")) continue
            // Linha seguinte "Cidade - UF, CEP" completa o endereço (Uber)
            val next = head.getOrNull(i + 1)?.trim()
            if (next != null && cityCepRe.matches(next)) t = "$t, $next"
            return cleanAddress(t).trim(' ', ',')
        }
        return null
    }

    /**
     * Todas as linhas do começo da tela que podem ser o endereço da etapa atual, na ordem de [extractNavHeaderAddress] — a
     * primeira às vezes é o nome de uma rua do mapa, e o endereço vem logo depois.
     */
    fun navHeaderCandidates(texts: List<String>, maxLines: Int = 10): List<String> {
        val head = texts.take(maxLines).map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        fun line(i: Int, text: String) {
            val next = head.getOrNull(i + 1)?.trim()
            val t = if (next != null && cityCepRe.matches(next)) "$text, $next" else text
            out += cleanAddress(t).trim(' ', ',')
        }
        for ((i, raw) in head.withIndex()) {
            val idx = when {
                navSquareOnlyRe.matches(raw) -> i + 1
                navSquareStartRe.containsMatchIn(raw) -> i
                else -> continue
            }
            val text = head.getOrNull(idx)?.replace(navSquareStartRe, "")?.trim() ?: continue
            if (isLikelyAddress(text)) line(idx, text)
        }
        for ((i, raw) in head.withIndex()) {
            val t = raw.replace(Regex("""^[•●·◦○o\-–*]\s+"""), "").replace(navSquareStartRe, "").trim()
            if (navInstructionRe.containsMatchIn(t) || navNoiseRe.matches(t) || systemLabelRe.containsMatchIn(t.lowercase())) continue
            if (isLikelyAddress(t)) line(i, t)
        }
        return out.distinct()
    }

    private const val NAV_SQUARES = "▪■◼◾▫□◻◽▮⬛⬜"
    private val navSquareStartRe = Regex("""^\s*[$NAV_SQUARES]\s*""")
    private val navSquareOnlyRe = Regex("""^[\s$NAV_SQUARES]+$""")
    /** Número do logradouro: ", 210" / " - 210" / " nº 210" / "… 210" no fim / ", s/n" (do Send_Adress). */
    private val buildingNumberRe = Regex(
        """,\s*\d{1,5}[A-Za-z]?\b|\s+(?:nº|n°|no|num\.?)\s*\d{1,5}[A-Za-z]?\b|\s*-\s*\d{1,5}[A-Za-z]?\b|\s+\d{1,5}[A-Za-z]?\s*$|,\s*s/n\b""",
        RegexOption.IGNORE_CASE,
    )

    private val logradouroRe = Regex(
        """(?:^|[\s,(•-])(?:rua|r\.|av\.|av\s|avenida|estrada|estr\.|rodovia|rod\.|travessa|tv\.|trav\.|alameda|al\.|""" +
            """praça|praca|pç\.|largo|lg\.|viela|via|marginal|viaduto|ladeira|beco|passagem)(?=$|[\s,.)/-])""",
        RegexOption.IGNORE_CASE,
    )
    private val cepRe = Regex("""\b\d{5}-?\d{3}\b""")
    private val dateLikeRe = Regex(
        """\b(seg|ter|qua|qui|sex|s[aá]b|dom)\.?,|\b\d{1,2}\s+de\s+(jan|fev|mar|abr|mai|jun|jul|ago|set|out|nov|dez)|\b\d{1,2}:\d{2}\b""",
        RegexOption.IGNORE_CASE,
    )
    private val notPlaceRe = Regex("""rede ocupada|carregando|buscando|conectar|sem conex|tente novamente|gps""", RegexOption.IGNORE_CASE)

    /**
     * Endereço de verdade para CORRIGIR um card (topo da navegação): tem tipo de logradouro (Rua, Av., Alameda…)
     * ou CEP, e não é data/hora nem mensagem do app. 18/11: "qua., 18 de nov. 06:22" e "Rede ocupada, 1" viraram
     * embarque e foram ao popup do GPS.
     */
    /**
     * Regra de ouro (Send_Adress): a linha do DESTINO tem número do logradouro; a linha de MANOBRA (próxima rua da
     * rota) nunca tem. 22/11: "R. Rio do Camp0", "AV. Sta, Bácbaria", "Praça Mauricio" (manobras) viraram destino.
     */
    fun hasBuildingNumber(text: String?): Boolean {
        val t = text?.let { cepRe.replace(it, " ") } ?: return false
        return buildingNumberRe.containsMatchIn(t)
    }

    /**
     * Botão flutuante do tablet (método do Send_Adress): DESTINO na janela tocada, linhas de cima para baixo.
     * Uber/99: a linha abaixo da rota (manobra) — a primeira com cara de endereço E número do logradouro (o
     * marcador ▪ da Uber tem prioridade); a linha "Cidade - UF, CEP" seguinte completa. inDrive: o último endereço
     * do card (ponto B), que pode não ter número (estação, shopping).
     */
    fun destinationLine(source: String, lines: List<String>): String? {
        // Marcador antes do destino (bolinha da 99, quadrado da Uber) que o OCR lê como "•", ".", "e", "o", "O", "-"
        val clean = lines.map { it.trim().replace(Regex("""^(?:[•●·◦○▪■◼◾.\-–*]|[eoO](?=\s+[A-ZÀ-Ú]))\s*"""), "").trim() }.filter { it.isNotEmpty() }
        if (source.equals("inDrive", ignoreCase = true)) {
            return clean.filter { !it.startsWith("sinet.") && it.length >= 8 && it.contains("(") && isLikelyAddress(it) }
                .lastOrNull()?.let { cleanAddress(it) }
        }
        extractNavHeaderAddress(clean, maxLines = 16)?.takeIf { hasBuildingNumber(it) }?.let { return it }
        for ((i, t) in clean.take(24).withIndex()) {
            if (navInstructionRe.containsMatchIn(t) || dateLikeRe.containsMatchIn(t) || notPlaceRe.containsMatchIn(t)) continue
            if (!isLikelyAddress(t) || !hasBuildingNumber(t)) continue
            var out = t
            val next = clean.getOrNull(i + 1)
            if (next != null && cityCepRe.matches(next)) out = "$out, $next"
            return cleanAddress(out).trim(' ', ',')
        }
        return null
    }

    fun isStrongAddress(text: String?): Boolean {
        val t = text?.trim() ?: return false
        if (t.length < 8 || dateLikeRe.containsMatchIn(t) || notPlaceRe.containsMatchIn(t)) return false
        return logradouroRe.containsMatchIn(t) || cepRe.containsMatchIn(t)
    }

    /** Mesmo lugar? Compara o logradouro (antes da 1ª vírgula/traço) sem acentos nem pontuação. */
    fun sameAddress(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        // Confusões do OCR viram a mesma letra dos dois lados: "lbirapuera" = "Ibirapuera" (22/11, inDrive R$ 53 sem
        // casar com a oferta lida → card sem km), "Barb0sa" = "Barbosa"
        fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""[^a-z0-9]"""), "").replace('l', 'i').replace('0', 'o')
        val na = norm(a); val nb = norm(b)
        if (na == nb) return true
        // Logradouro pode vir no 1º trecho ou depois do nome do local ("Comercial Esperança, Avenida …"); o card
        // da Uber abrevia ("v. Brigadeiro Faria Lima"). Compara os 2 primeiros trechos de cada um, sem o tipo.
        val prefix = Regex("""^(?:rua|r\.|avenida|av\.?|v\.|alameda|al\.|travessa|tv\.|estrada|estr\.|praça|praca|pç\.|rodovia|rod\.)\s+""", RegexOption.IGNORE_CASE)
        fun streets(s: String) = s.split(',', '-', '–').map { it.trim() }.filter { it.isNotEmpty() }.take(2)
            .map { norm(it.replace(prefix, "")) }.filter { it.length >= 10 }
        val sa = streets(a); val sb = streets(b)
        if (sa.any { x -> sb.any { y -> x == y || (x.length >= 12 && y.contains(x)) || (y.length >= 12 && x.contains(y)) } }) return true
        return na.length >= 12 && nb.length >= 12 && (na.contains(nb) || nb.contains(na))
    }

    private val stopAddressRe = Regex(
        """(?:(\d)\s*[ªº°]?\s*)?(?:pr[oó]xima\s+)?parada(?:\s*(\d))?\s*[:·•\-–,]?\s*(.+)""", RegexOption.IGNORE_CASE)

    /**
     * Durante a corrida, a Uber/99 mostram o endereço da parada abaixo das instruções de navegação
     * ("Parada 1 · Rua X, 123", "Próxima parada: Rua X"). Retorna (nº da parada ou null, endereço) ou null.
     */
    fun extractStopAddress(text: String): Pair<Int?, String>? {
        val m = stopAddressRe.find(text.trim()) ?: return null
        val addr = m.groupValues[3].replace(Regex("""\s{2,}"""), " ").trim(' ', ',', '·', '•', '-')
        if (!isLikelyAddress(addr)) return null
        val n = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
        return n to addr
    }

    private val systemLabelRe = Regex(
        """barra de legendas|legendas do app|mapa do google|navegar para cima|botão|notificação|""" +
            """resolva esses problemas|melhores solicitações"""
    )
    private val streetTermRe = Regex(
        """(?:^|[\s,(/-])(?:rua|r\.|av\.|av\s|avenida|estrada|estr\.|rodovia|rod\.|travessa|tv\.|alameda|al\.|""" +
            """praça|praca|pç\.|viela|jardim|jd\.|vila|vl\.|parque|pq\.|bairro|centro|condomínio|condominio|""" +
            """shopping|aeroporto|estação|estacao|terminal|hospital|morros|guarulhos|são paulo|sao paulo|sp)(?=$|[\s,.)/-])"""
    )

    fun isLikelyAddress(text: String): Boolean {
        val t = text.trim()
        if (t.length < 5) return false
        val lower = t.lowercase()
        val badWords = listOf(
            "aceitar", "recusar", "pular", "rejeitar", "navegar", "iniciar",
            "uberx", "comfort", "black", "flash", "radar", "exclusivo", "99pop",
            "99moto", "99comfort", "preço justo", "preco justo", "oferta", "pedido de viagem",
            "online", "offline", "demanda", "desempenho", "ganhos", "saldo", "hoje",
            "est. de", "carteira", "pix", "dinheiro", "ofereça sua tarifa", "ofereca sua tarifa"
        )
        if (badWords.any { lower == it || lower.startsWith("$it ") || lower.startsWith("$it:") }) return false
        if (lower.startsWith("r$") || lower.startsWith("$")) return false
        // Valores e promoções no card ("+R$ 10,50 incluído", "Recompensa combinada: R$3,18…", "Tarifa base…")
        if (Regex("""r\$\s*\d""").containsMatchIn(lower) ||
            Regex("""inclu[ií]do|recompensa|tarifa|promo[cç]""").containsMatchIn(lower)) return false
        // Nota/contagem do passageiro ("* 4,91 539 corridas", "★ 4.95 (182)")
        if (lower.contains("corridas") || lower.startsWith("*") || lower.startsWith("★") ||
            Regex("""^[*★⭐]?\s*[345][.,]\d{1,2}\b""").containsMatchIn(lower)) return false
        if (lower.endsWith("min") || lower.endsWith("min.") || lower.endsWith("km") || lower.endsWith("km/h")) return false

        // Rótulos de acessibilidade do sistema/app (ex: "Barra de legendas do app Uber Driver.", "Mapa do Google")
        if (systemLabelRe.containsMatchIn(lower)) return false

        // Termos de logradouro só contam no INÍCIO de uma palavra: antes, "Driver." casava com "r." e
        // "Barra de legendas do app Uber Driver." virava endereço de embarque.
        if (streetTermRe.containsMatchIn(lower)) return true
        if (Regex("""\b\d{1,5}\b""").containsMatchIn(t) && (t.contains(",") || t.contains("-"))) return true

        return false
    }

    fun cleanAddress(text: String): String {
        var s = text.trim()
        // Marcador do pino do inDrive ("A Rua…", "B Shopping…", "A·Rua"): só com espaço/separador depois da letra —
        // antes "Avenida" virava "venida"
        s = s.replace(Regex("""^[AaBb](?:\s*[-–•·:]\s*|\s+)(?=\S)"""), "")
        s = s.replace(Regex("""^[•●·◦]\s*"""), "")
        // Uber: "…, Guarulhos, 15 minutos do destino" — é o tempo da viagem, não parte do endereço
        s = s.replace(Regex(""",?\s*\d+\s*minutos?\s+do\s+destino.*$""", RegexOption.IGNORE_CASE), "")
        // Uber: avisos do card logo abaixo do destino ("Ganhe acesso prioritário à fila", "Viagem longa (mais de 45 min)")
        s = s.replace(uberCardNoticeTailRe, "")
        s = s.replace(Regex("""\s*(?:Tenho\s*interesse|parada\s+.*|Aceitar\s*por.*|Pular|PIX|Dinheiro|Agora\s*mesmo|\d+\s*seg\.?).*$""", RegexOption.IGNORE_CASE), "")
        return s.trim()
    }

    private val legLineRe = Regex(
        """^\s*\d{1,3}\s*(?:min|minutos?)\.?\s*[-–(]?\s*\(?\s*\d+(?:[.,]\d+)?\s*(?:km|m)\s*\)?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val addressStopRe = Regex(
        """^(aceitar|recusar|pular|tenho interesse|iniciar navega[cç][aã]o|ganhe\s.*|viagem longa.*|x|\d{1,2}|[a-z]|pgto\.?.*|r\$.*|.*corridas.*|perfil.*|verificad[oa].*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val uberCardNoticeTailRe = Regex(
        """,?\s*(?:Ganhe\s+acesso\s+priorit[aá]rio.*|Viagem\s+longa\s*\(.*)$""",
        RegexOption.IGNORE_CASE,
    )

    private fun extractAddressesByLegs(texts: List<String>): Pair<String?, String?>? {
        val legIdx = texts.indices.filter { legLineRe.matches(texts[it].trim()) }
        if (legIdx.size < 2) return null
        fun collectAfter(start: Int, end: Int): String? {
            val parts = (start + 1 until end).map { texts[it].trim() }
                .filter { it.length >= 2 && !addressStopRe.matches(it) }
            if (parts.isEmpty()) return null
            return cleanAddress(parts.joinToString(", ").replace(Regex(""",\s*,"""), ",").replace(Regex("""\s{2,}"""), " "))
                .trimEnd(',', ' ')
                .takeIf { it.length >= 5 }
        }
        val pickup = collectAfter(legIdx[0], legIdx[1])
        val dropoff = collectAfter(legIdx[1], minOf(texts.size, legIdx[1] + 4))
        if (pickup == null && dropoff == null) return null
        return Pair(pickup, dropoff)
    }

    fun extractAddresses(texts: List<String>, source: String): Pair<String?, String?> {
        val src = source.lowercase().trim()
        if (src == "indrive") {
            var pickup: String? = null
            var dropoff: String? = null
            for (i in texts.indices) {
                val t = texts[i].trim()
                val aMatch = Regex("""^[Aa]\s+[-–•·]?\s*(.+)""").find(t)
                val bMatch = Regex("""^[Bb]\s+[-–•·]?\s*(.+)""").find(t)
                if (aMatch != null && pickup == null && isLikelyAddress(aMatch.groupValues[1])) {
                    pickup = cleanAddress(aMatch.groupValues[1])
                } else if (bMatch != null && dropoff == null && isLikelyAddress(bMatch.groupValues[1])) {
                    dropoff = cleanAddress(bMatch.groupValues[1])
                } else if ((t.equals("A", ignoreCase = true) || t.contains("PointA", ignoreCase = true)) && i + 1 < texts.size) {
                    val next = texts[i + 1].trim()
                    if (pickup == null && isLikelyAddress(next)) {
                        pickup = cleanAddress(next)
                    }
                } else if ((t.equals("B", ignoreCase = true) || t.contains("PointB", ignoreCase = true)) && i + 1 < texts.size) {
                    val next = texts[i + 1].trim()
                    if (dropoff == null && isLikelyAddress(next)) {
                        dropoff = cleanAddress(next)
                    }
                }
            }
            return Pair(pickup, dropoff)
        }

        // Para Uber e 99: pela ESTRUTURA do card — linhas após o trecho de embarque ("5 min (948 m)") formam o
        // endereço de embarque; após o trecho de viagem ("11 min (3,9 km)"), o destino. O OCR da 99 quebra cada
        // endereço em várias linhas, e linhas soltas como "* 4,91 539 corridas" eram tomadas como endereço.
        extractAddressesByLegs(texts)?.let { return it }

        val candidates = mutableListOf<String>()
        for (t in texts) {
            val c = cleanAddress(t)
            if (isLikelyAddress(c) && !candidates.contains(c)) {
                candidates.add(c)
            }
        }
        val pickup = candidates.getOrNull(0)
        val dropoff = candidates.getOrNull(1)
        return Pair(pickup, dropoff)
    }

    // Expressão para identificar saldo, carteira e ganhos diários do motorista ("Hoje R$ 7,00", "Saldo", "Ganhos")
    // que NÃO devem ser confundidos com o preço da corrida ofertada.
    private val earningsKeywordsRe = Regex(
        """\b(hoje|saldo|ganhos?|meta|carteira|semana|rendimento|total)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun parsePrice(texts: List<String>, joined: String, source: String): Double? {
        // 0. Prioridade Absoluta na Uber: Preço acompanhado de "Est. de R$X,XX/km" (ex: "R$ 17,42 | Est. de R$2,23/km")
        // Garante 100% de precisão mesmo se o saldo diário do motorista estiver visível no topo da tela!
        if (source.equals("Uber", ignoreCase = true)) {
            uberPriceWithEstKmRe.find(joined)?.let { m ->
                val intPart = m.groupValues[1].replace(".", "")
                val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                val p = "$intPart.$cents".toDoubleOrNull()
                if (p != null && p >= 4.0) return p
            }
        }

        // Se for inDrive, prioriza o preço do botão de aceitação ("Aceitar por R$ 28") ou "R$ 60 Preço justo"
        if (source.equals("inDrive", ignoreCase = true)) {
            inDriveSelectedPriceRe.find(joined)?.let { m ->
                val intPart = m.groupValues[1].replace(".", "")
                val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                val p = "$intPart.$cents".toDoubleOrNull()
                if (p != null && p >= 4.0) return p
            }
            inDrivePrecoJustoRe.find(joined)?.let { m ->
                val intPart = m.groupValues[1].replace(".", "")
                val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                val p = "$intPart.$cents".toDoubleOrNull()
                if (p != null && p >= 4.0) return p
            }
            inDrivePrecoJustoInvertidoRe.find(joined)?.let { m ->
                val intPart = m.groupValues[1].replace(".", "")
                val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                val p = "$intPart.$cents".toDoubleOrNull()
                if (p != null && p >= 4.0) return p
            }
            return null
        }

        // 99 "Negocia": o card lista o valor e as contrapropostas (+5/10/15%: "R$14,92 R$15,63 R$16,34") — o último
        // preço da tela era a contraproposta mais alta (04/12 no A11). Vale o "Aceitar por R$ X" ou o valor com o
        // multiplicador ao lado ("R$14,21 1,9x").
        if (source.equals("99", ignoreCase = true)) {
            for (re in listOf(inDriveSelectedPriceRe, price99WithMultiplierRe)) {
                re.find(joined)?.let { m ->
                    val intPart = m.groupValues[1].replace(".", "")
                    val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                    val p = "$intPart.$cents".toDoubleOrNull()
                    if (p != null && p >= 4.0) return p
                }
            }
        }

        val candidatePrices = ArrayList<Double>()

        // 1. Prioridade: busca nos elementos de texto individuais (isolamento total contra contaminação entre views)
        for ((idx, item) in texts.withIndex()) {
            val itemTrimmed = item.trim()
            if (itemTrimmed.isEmpty()) continue
            val itemLower = itemTrimmed.lowercase()

            // Ignora se for taxa por km (ex: "R$ 1,3/km" ou "Est. de R$1,43/km")
            if (itemLower.contains("/km") || itemLower.contains("por km")) {
                continue
            }

            // Ignora ganhos/saldo diários do motorista ("Hoje R$ 7,00", "Saldo", "Ganhos")
            if (earningsKeywordsRe.containsMatchIn(itemLower)) {
                continue
            }

            // Se for Uber, verifica se o texto está localizado na área de cabeçalho (próximo a "Página inicial", "Pesquisar locais", etc):
            if (source.equals("Uber", ignoreCase = true)) {
                val start = maxOf(0, idx - 2)
                val end = minOf(texts.size, idx + 3)
                val neighbors = (start until end).filter { it != idx }.map { texts[it].lowercase() }
                val isNearHeader = neighbors.any { n -> headerBalanceContextRe.containsMatchIn(n) }
                val isNearCardAction = neighbors.any { n -> n.contains("uberx") || n.contains("comfort") || n.contains("black") || n.contains("aceitar") || n.contains("parada") || n.contains("minuto") }
                if (isNearHeader && !isNearCardAction) {
                    continue // Ignora o saldo no cabeçalho
                }
            }

            // Ignora bônus, adicional ou pedágio incluído (ex: "+R$ 1,75 incluído", "pedágio", "bônus", "dinâmica incl.", "recompensa", "taxa de parada")
            if (itemLower.startsWith("+") ||
                itemLower.contains("+r$") ||
                itemLower.contains("+ r$") ||
                itemLower.contains("incluído") ||
                itemLower.contains("incluido") ||
                itemLower.contains("incl.") ||
                itemLower.contains("incluso") ||
                itemLower.contains("inclusa") ||
                itemLower.contains("recompensa") ||
                itemLower.contains("taxa de parada") ||
                itemLower.contains("dinâmica incl") ||
                itemLower.contains("dinamica incl") ||
                itemLower.contains("tarifa base") ||
                itemLower.contains("adicional") ||
                itemLower.contains("pedágio") ||
                itemLower.contains("pedagio") ||
                itemLower.contains("bônus") ||
                itemLower.contains("bonus")
            ) {
                continue
            }

            for (m in rawPricePattern.findAll(itemTrimmed)) {
                val fullMatch = m.value.lowercase()
                if (fullMatch.contains("/km") || fullMatch.contains("por km")) continue

                val intPart = m.groupValues[1].replace(".", "")
                val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
                val price = "$intPart.$cents".toDoubleOrNull()
                if (price != null && price >= 4.0) {
                    candidatePrices.add(price)
                }
            }
        }

        // Em cartões de corrida, o valor da oferta fica posicionado no card (últimos elementos da hierarquia).
        // NUNCA usamos maxOrNull() pois o saldo diário acumulado do motorista (ex: R$ 80, R$ 150) é maior que a corrida!
        if (candidatePrices.isNotEmpty()) {
            return candidatePrices.lastOrNull()
        }

        // 2. Fallback: avalia segmentos do texto concatenado delimitados por '|'
        for (m in rawPricePattern.findAll(joined)) {
            val fullMatch = m.value.lowercase()
            if (fullMatch.contains("/km") || fullMatch.contains("por km")) continue

            val pipeBefore = joined.lastIndexOf('|', m.range.first)
            val pipeAfter = joined.indexOf('|', m.range.last)
            val segStart = if (pipeBefore == -1) 0 else pipeBefore + 1
            val segEnd = if (pipeAfter == -1) joined.length else pipeAfter
            val segment = joined.substring(segStart, segEnd).trim().lowercase()

            if (segment.startsWith("+") ||
                segment.contains("+r$") ||
                segment.contains("+ r$") ||
                segment.contains("incluído") ||
                segment.contains("incluido") ||
                segment.contains("incl.") ||
                segment.contains("incluso") ||
                segment.contains("inclusa") ||
                segment.contains("recompensa") ||
                segment.contains("taxa de parada") ||
                segment.contains("dinâmica incl") ||
                segment.contains("dinamica incl") ||
                segment.contains("tarifa base") ||
                segment.contains("adicional") ||
                segment.contains("pedágio") ||
                segment.contains("pedagio") ||
                segment.contains("bônus") ||
                segment.contains("bonus") ||
                earningsKeywordsRe.containsMatchIn(segment) ||
                headerBalanceContextRe.containsMatchIn(segment)
            ) {
                continue
            }

            val intPart = m.groupValues[1].replace(".", "")
            val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }
            val price = "$intPart.$cents".toDoubleOrNull()
            if (price != null && price >= 4.0) {
                candidatePrices.add(price)
            }
        }

        return candidatePrices.lastOrNull()
    }

    /**
     * Corrige distorções e erros comuns gerados pelo OCR (Google ML Kit):
     * 1. Confusão de '1' com 'l', 'I', '|', '!' antes de ponto/vírgula e km (ex: 'l.9 km', 'I.9 km')
     * 2. Espaços inseridos ao redor de ponto ou vírgula decimal (ex: '1 . 9 km', '1. 9 km', '1 , 9 km')
     * 3. Ponto decimal lido como hífen, traço, apóstrofo ou ponto mediano (ex: '1-9 km', '1·9 km', '1'9 km')
     * 4. Dígitos isolados separados por espaço antes de km (ex: '(1 9 km)' -> '1.9 km')
     * 5. Ponto decimal isolado sem zero à esquerda (ex: '.9 km' -> '0.9 km')
     */
    private fun sanitizeOcrText(text: String): String {
        var s = text
        // 1. Corrige 'l', 'I', '|', '!' lidos no lugar do número '1' imediatamente antes de decimais e km
        s = s.replace(Regex("""([(\[\s]|^)[lI|!](?=[.,\s]\s*\d+\s*km)""", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}1"
        }
        // 2. Remove espaços ao redor de separadores decimais antes de km: "1 . 9 km", "1. 9 km" -> "1.9 km"
        s = s.replace(Regex("""(\d+)\s*([.,])\s*(\d+)\s*km""", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}.${m.groupValues[3]} km"
        }
        // 3. Corrige caracteres comuns confundidos com separador decimal (hífen, traço, apóstrofo, ponto mediano)
        s = s.replace(Regex("""(\d+)\s*[-–·•'`~]\s*(\d+)\s*km""", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}.${m.groupValues[2]} km"
        }
        // 4. Corrige dígitos isolados separados por espaço simples antes de km: "(1 9 km)" -> "1.9 km"
        s = s.replace(Regex("""([(\[\s]|^)(\d)\s+(\d)\s*km""", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}.${m.groupValues[3]} km"
        }
        // 5. Normaliza decimais com ponto/vírgula inicial sem zero: ".9 km" -> "0.9 km"
        s = s.replace(Regex("""([(\[\s]|^)[.,](\d+)\s*km""", RegexOption.IGNORE_CASE)) { m ->
            "${m.groupValues[1]}0.${m.groupValues[2]} km"
        }
        return s
    }

    fun extractMinutes(
        hAndM_H: String?, hAndM_M: String?,
        onlyH: String?,
        onlyM: String?
    ): Int? {
        if (!hAndM_H.isNullOrEmpty() && !hAndM_M.isNullOrEmpty()) {
            val h = hAndM_H.toIntOrNull() ?: 0
            val m = hAndM_M.toIntOrNull() ?: 0
            return h * 60 + m
        }
        if (!onlyH.isNullOrEmpty()) {
            val h = onlyH.toIntOrNull() ?: return null
            return h * 60
        }
        if (!onlyM.isNullOrEmpty()) {
            return onlyM.toIntOrNull()
        }
        return null
    }

    fun toDouble(s: String): Double? = s.replace(" ", "").replace(',', '.').toDoubleOrNull()

    fun extractLeg(text: String): Pair<Double, Int>? {
        val ocrFixed = sanitizeOcrText(text)
        for (m in durationThenKmRe.findAll(ocrFixed)) {
            val minVal = extractMinutes(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) ?: continue
            val numVal = toDouble(m.groupValues[5]) ?: continue
            val unit = m.groupValues[6].lowercase()
            var kmVal = if (unit == "m") numVal / 1000.0 else numVal
            // Correção para quando o ponto decimal é omitido pelo OCR por corte de borda (ex: "225 km" -> 22.5 km)
            if (kmVal in 60.0..999.0 && !m.groupValues[5].contains('.') && !m.groupValues[5].contains(',')) {
                kmVal /= 10.0
            }
            return Pair(kmVal, minVal)
        }
        for (m in kmThenDurationRe.findAll(ocrFixed)) {
            val numVal = toDouble(m.groupValues[1]) ?: continue
            val unit = m.groupValues[2].lowercase()
            var kmVal = if (unit == "m") numVal / 1000.0 else numVal
            if (kmVal in 60.0..999.0 && !m.groupValues[1].contains('.') && !m.groupValues[1].contains(',')) {
                kmVal /= 10.0
            }
            val minVal = extractMinutes(m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: continue
            return Pair(kmVal, minVal)
        }
        val kmMatch = kmRe.find(ocrFixed)
        val minMatch = standaloneDurationRe.find(ocrFixed)
        if (kmMatch != null && minMatch != null) {
            var kmVal = toDouble(kmMatch.groupValues[1]) ?: return null
            if (kmVal in 60.0..999.0 && !kmMatch.groupValues[1].contains('.') && !kmMatch.groupValues[1].contains(',')) {
                kmVal /= 10.0
            }
            val minVal = extractMinutes(minMatch.groupValues[1], minMatch.groupValues[2], minMatch.groupValues[3], minMatch.groupValues[4]) ?: return null
            return Pair(kmVal, minVal)
        }
        return null
    }

    /** Teto de R$/hora plausível: acima disso é leitura parcial (minutos faltando). */
    const val MAX_PLAUSIBLE_PER_HOUR = 150.0

    private val nav99Markers = listOf(
        "chegue antes de", "corrida aceita", "tempo semelhante", "distância semelhante", "distancia semelhante",
        "siga em frente", "km/h",
    )
    private val offer99Markers = Regex("""pgto|pagto|dinheiro|corridas|negocia|solicitaç|solicitac|aceitar|perfil""", RegexOption.IGNORE_CASE)

    private fun is99NavigationScreen(joined: String): Boolean {
        val l = joined.lowercase()
        return nav99Markers.any { l.contains(it) } && !offer99Markers.containsMatchIn(l)
    }

    /** Trecho fisicamente impossível: > 100 km/h, ou ≥ 15 min andando < 2 km/h. Null = plausível. */
    private fun implausibleLeg(km: Double, min: Int): String? {
        if (min <= 0 || km <= 0.0) return null
        val speed = km / (min / 60.0)
        if (km >= 1.0 && speed > 100.0) return "%.1f km em %d min (%.0f km/h)".format(km, min, speed)
        if (min >= 15 && speed < 2.0) return "%.2f km em %d min (%.1f km/h)".format(km, min, speed)
        return null
    }

    private val perKmCardRe = Regex("""R\$\s*(\d+[.,]\d+)\s*/\s*km""", RegexOption.IGNORE_CASE)
    private val singleLegRe = Regex(
        """\(\s*(\d{1,3})\s*min[\s,.]*(\d+(?:[.,]\d+)?)\s*(km|m)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Card compacto da 99: "R$24,80 x1,3 R$1,98/km | (8 min, 1,4 km) Rua ...". Exatamente UM trecho (o embarque)
     * e o R$/km da corrida inteira → total de km = valor ÷ R$/km; viagem = total − embarque. Minutos da viagem
     * não aparecem (tripMin = 0, R$/hora desconhecido).
     */
    private fun parse99Compact(joined: String, price: Double): DistanceTimeResult? {
        val text = sanitizeOcrText(joined)
        val legs = singleLegRe.findAll(text).toList()
        if (legs.size != 1) return null
        val perKm = perKmCardRe.findAll(text).mapNotNull { toDouble(it.groupValues[1]) }
            .firstOrNull { it > 0.3 && it < 15.0 } ?: return null
        val leg = legs[0]
        val pickupMin = leg.groupValues[1].toIntOrNull() ?: return null
        val raw = toDouble(leg.groupValues[2]) ?: return null
        val pickupKm = if (leg.groupValues[3].equals("m", ignoreCase = true)) raw / 1000.0 else raw
        val totalKm = price / perKm
        // OCR perdeu a vírgula ("9 min 23 km" em vez de "2,3 km"): distância maior que o total do card
        var pkm = pickupKm
        if (pkm >= totalKm && !leg.groupValues[2].contains(',') && !leg.groupValues[2].contains('.') && pkm / 10.0 < totalKm) {
            pkm /= 10.0
        }
        if (totalKm <= pkm + 0.2) return null // card normal com só 1 trecho legível: não é compacto
        return DistanceTimeResult(pkm, pickupMin, totalKm - pkm, 0)
    }

    /** Mesmo trecho repetido logo em seguida (texto + contentDesc do mesmo nó). */
    private fun isDuplicateLeg(legs: List<Pair<Double, Int>>, km: Double, min: Int, gap: Int): Boolean {
        val last = legs.lastOrNull() ?: return false
        return gap < 15 && abs(last.first - km) < 0.01 && last.second == min
    }

    private fun parseDistanceAndTime(
        text: String,
        source: String,
        price: Double,
        explicitPickupKm: Double? = null,
        explicitTripKm: Double? = null
    ): DistanceTimeResult? {
        val ocrFixed = sanitizeOcrText(text)
        val normalizedNewlines = ocrFixed.replace(Regex("""\r?\n"""), " | ")
        // Mascara o timer de espera do passageiro EXCLUSIVAMENTE no inDrive (ex: "★ 4.76 (42) | 2 min.")
        // para não poluir o tempo de viagem, preservando tempos legítimos de embarque da Uber e 99
        val sanitizedText = if (source.equals("inDrive", ignoreCase = true)) {
            passengerWaitTimerRe.replace(normalizedNewlines) { m ->
                val full = m.value
                val timerPart = m.groupValues[1]
                full.replace("$timerPart min", "passenger_wait")
            }.replace(passengerWaitTimerDegradedRe) { "passenger_wait" }
        } else {
            normalizedNewlines
        }

        val legs = ArrayList<Pair<Double, Int>>()

        // Passo 0 (Fast Path Uber e 99): Formato padrão nativo com suporte completo a Horas e Minutos
        // ex: "1h e 44 min (85 km)", "1 h 44 min (85 km)", "7 min (2.2 km)", "3 min (353 m)", "4 min (1,5 km)"
        val parenthesesLegs = ArrayList<Pair<Double, Int>>()
        var lastParenthesesEnd = -100
        for (m in durationKmOrMetersParenthesesRe.findAll(sanitizedText)) {
            val minVal = extractMinutes(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) ?: continue
            val numVal = toDouble(m.groupValues[5]) ?: continue
            val unit = m.groupValues[6].lowercase()
            val kmVal = if (unit == "m") numVal / 1000.0 else numVal
            // Duplicata do MESMO trecho (contentDesc + texto do nó colados): mesmo valor logo em seguida.
            // Antes bastava estar a < 15 caracteres — e o trecho da viagem da 99 ("3 min (814 m) | 17 min (4 km)")
            // era descartado, virando leitura de 1 trecho com R$/hora irreal.
            if (isDuplicateLeg(parenthesesLegs, kmVal, minVal, m.range.first - lastParenthesesEnd)) continue
            lastParenthesesEnd = m.range.last
            parenthesesLegs.add(Pair(kmVal, minVal))
        }
        for (m in kmOrMetersDurationParenthesesRe.findAll(sanitizedText)) {
            val numVal = toDouble(m.groupValues[1]) ?: continue
            val unit = m.groupValues[2].lowercase()
            val minVal = extractMinutes(m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: continue
            val kmVal = if (unit == "m") numVal / 1000.0 else numVal
            if (isDuplicateLeg(parenthesesLegs, kmVal, minVal, m.range.first - lastParenthesesEnd)) continue
            lastParenthesesEnd = m.range.last
            parenthesesLegs.add(Pair(kmVal, minVal))
        }

        if (parenthesesLegs.size >= 2) {
            val pKm = parenthesesLegs[0].first
            val pMin = parenthesesLegs[0].second
            val tKm = parenthesesLegs[1].first
            val tMin = parenthesesLegs[1].second
            return DistanceTimeResult(pKm, pMin, tKm, tMin)
        }
        // 1 trecho só NÃO é a corrida inteira (Uber/99/inDrive mostram embarque + viagem): é leitura parcial.
        // O card compacto da 99 (só embarque + R$/km) é tratado antes, em parse99Compact.

        // Passo 1: Busca trechos combinados com tempo seguido de "km" ou "m" (inDrive pins, Uber, 99)
        // ex: "1h e 44 min | 85 km", "17 min | 4,9 km", "19 min | B | 17,4 km", "31 min | 17,4 km", "3 min | 650 m"
        var lastLegEnd = -100
        for (m in durationThenKmRe.findAll(sanitizedText)) {
            val minVal = extractMinutes(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) ?: continue
            val numVal = toDouble(m.groupValues[5]) ?: continue
            val unit = m.groupValues[6].lowercase()
            val kmVal = if (unit == "m") numVal / 1000.0 else numVal
            if (isDuplicateLeg(legs, kmVal, minVal, m.range.first - lastLegEnd)) continue
            lastLegEnd = m.range.last
            legs.add(Pair(kmVal, minVal))
        }

        // Passo 2: Se não encontrou formato tempo-km suficiente, busca formato km-tempo
        // ex: "85 km • 1h 44 min", "2,1 km • 5 min", "17,4 km | B | 19 min", "650 m | 3 min"
        if (legs.size < 2) {
            val kmFirstLegs = ArrayList<Pair<Double, Int>>()
            var lastKmFirstEnd = -100
            for (m in kmThenDurationRe.findAll(sanitizedText)) {
                val numVal = toDouble(m.groupValues[1]) ?: continue
                val unit = m.groupValues[2].lowercase()
                val kmVal = if (unit == "m") numVal / 1000.0 else numVal
                val minVal = extractMinutes(m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: continue
                if (isDuplicateLeg(kmFirstLegs, kmVal, minVal, m.range.first - lastKmFirstEnd)) continue
                lastKmFirstEnd = m.range.last
                kmFirstLegs.add(Pair(kmVal, minVal))
            }
            if (kmFirstLegs.size > legs.size) {
                legs.clear()
                legs.addAll(kmFirstLegs)
            }
        }

        // Caso de 2 ou mais trechos combinados encontrados diretamente (Embarque + Viagem):
        if (legs.size >= 2) {
            if (source.equals("inDrive", ignoreCase = true)) {
                if (explicitPickupKm != null) {
                    val targetKm: Double = explicitPickupKm
                    val pIdx = legs.indices.minByOrNull { i: Int -> abs(legs[i].first - targetKm) } ?: 0
                    val tIdx = if (pIdx == 0) 1 else 0
                    return DistanceTimeResult(legs[pIdx].first, legs[pIdx].second, legs[tIdx].first, legs[tIdx].second)
                }
                if (explicitTripKm != null) {
                    val targetKm: Double = explicitTripKm
                    val tIdx = legs.indices.minByOrNull { i: Int -> abs(legs[i].first - targetKm) } ?: 1
                    val pIdx = if (tIdx == 0) 1 else 0
                    return DistanceTimeResult(legs[pIdx].first, legs[pIdx].second, legs[tIdx].first, legs[tIdx].second)
                }
                val cardKm: Double? = inDriveCardPickupKm(sanitizedText)
                if (cardKm != null) {
                    val targetKm: Double = cardKm
                    val pIdx = legs.indices.minByOrNull { i: Int -> abs(legs[i].first - targetKm) } ?: 0
                    val tIdx = if (pIdx == 0) 1 else 0
                    return DistanceTimeResult(legs[pIdx].first, legs[pIdx].second, legs[tIdx].first, legs[tIdx].second)
                }
            }
            val pKm = legs[0].first
            val pMin = legs[0].second
            val tKm = legs[1].first
            val tMin = legs[1].second
            return DistanceTimeResult(pKm, pMin, tKm, tMin)
        }

        // Passo 3: Extrai todas as distâncias e tempos reais da tela (evitando que pinos com textos intermediários se percam)
        val validKms = ArrayList<Double>()
        for (m in kmRe.findAll(sanitizedText)) {
            val start = m.range.first
            val prefix = sanitizedText.substring(maxOf(0, start - 6), start).lowercase()
            if (prefix.contains("/") || prefix.contains("por")) {
                continue
            }
            val rawKmStr = m.groupValues[1]
            var km = toDouble(rawKmStr) ?: continue
            if (source.equals("inDrive", ignoreCase = true) && km in 60.0..999.0 && !rawKmStr.contains('.') && !rawKmStr.contains(',')) {
                if (price > 0 && price / km < 0.40) {
                    km /= 10.0
                }
            }
            validKms.add(km)
        }
        for (m in metersRe.findAll(sanitizedText)) {
            val meters = m.groupValues[1].toDoubleOrNull() ?: continue
            val km = meters / 1000.0
            if (km in 0.05..1.5) {
                validKms.add(km)
            }
        }

        val validMins = ArrayList<Int>()
        for (m in standaloneDurationRe.findAll(sanitizedText)) {
            val mins = extractMinutes(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) ?: continue
            validMins.add(mins)
        }

        // Deduplica distâncias e minutos redundantes da árvore de acessibilidade
        val distinctKms = ArrayList<Double>()
        for (k in validKms) {
            if (distinctKms.none { abs(it - k) < 0.05 }) {
                distinctKms.add(k)
            }
        }
        val distinctMins = ArrayList<Int>()
        for (m in validMins) {
            if (!distinctMins.contains(m)) {
                distinctMins.add(m)
            }
        }

        // Quando há pelo menos 2 distâncias e 2 minutagens na tela:
        if (distinctKms.size >= 2 && distinctMins.size >= 2) {
            if (source.equals("inDrive", ignoreCase = true)) {
                val cardKm: Double? = inDriveCardPickupKm(sanitizedText)
                if (cardKm != null) {
                    val targetKm: Double = cardKm
                    val pKmIdx = distinctKms.indices.minByOrNull { i: Int -> abs(distinctKms[i] - targetKm) } ?: 0
                    val tKmIdx = if (pKmIdx == 0) 1 else 0
                    val pMin = distinctMins[pKmIdx.coerceAtMost(distinctMins.size - 1)]
                    val tMin = distinctMins[tKmIdx.coerceAtMost(distinctMins.size - 1)]
                    return DistanceTimeResult(distinctKms[pKmIdx], pMin, distinctKms[tKmIdx], tMin)
                }
            }
            val pKm = distinctKms[0]
            val tKm = distinctKms[1]
            val pMin = distinctMins[0]
            val tMin = distinctMins[1]
            return DistanceTimeResult(pKm, pMin, tKm, tMin)
        }

        // Regra Estrita para inDrive e Uber:
        // Exigem OBRIGATORIAMENTE 2 leituras de tempo e 2 de deslocamento (Embarque e Viagem).
        // Se não obteve 2 trechos válidos até aqui, a leitura é parcial e NUNCA deve ser estimada nem aceita com 1 trecho só.
        if (source.equals("inDrive", ignoreCase = true) || source.equals("Uber", ignoreCase = true) ||
            source.equals("99", ignoreCase = true)) {
            return null
        }

        // Apenas para 99 (ou outras fontes onde a plataforma só exibe o trecho total na lista de ofertas):
        if (legs.size == 1) {
            return DistanceTimeResult(0.0, 0, legs[0].first, legs[0].second)
        }

        if (validKms.size == 1 && validMins.size == 1) {
            return DistanceTimeResult(0.0, 0, validKms[0], validMins[0])
        }

        if (validKms.isNotEmpty() && validMins.isNotEmpty()) {
            val pKm = if (validKms.size >= 2) validKms[0] else 0.0
            val tKm = if (validKms.size >= 2) validKms[1] else validKms[0]
            val pMin = if (validMins.size >= 2) validMins[0] else 0
            val tMin = if (validMins.size >= 2) validMins[1] else validMins[0]
            return DistanceTimeResult(pKm, pMin, tKm, tMin)
        }

        return null
    }

    private fun parseRating(text: String): Double? {
        // 1. "4.76 (42)" ou "5.0 (36)" comum no inDrive
        ratingWithCountRe.find(text)?.let { m ->
            toDouble(m.groupValues[1])?.takeIf { it in 3.0..5.0 }?.let { return it }
        }

        // 2. "★ 4.95" ou "4.95 ★" comum na Uber e 99
        ratingWithStarRe.find(text)?.let { m ->
            val v1 = m.groupValues[1]
            val v2 = m.groupValues[2]
            val str = if (v1.isNotEmpty()) v1 else v2
            toDouble(str)?.takeIf { it in 3.0..5.0 }?.let { return it }
        }

        return null
    }

    private data class DistanceTimeResult(
        val pickupKm: Double,
        val pickupMin: Int,
        val tripKm: Double,
        val tripMin: Int,
    )
}
