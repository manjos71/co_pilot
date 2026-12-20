package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.abs

/**
 * Marcadores de corrida (Configurações → Semáforo): para cada plataforma, ACEITE, INÍCIO e FIM têm um 1º e um 2º teste.
 * Qualquer teste marca a etapa — o 1º é o principal; o 2º cobre a leitura que perdeu o 1º — e a etapa já marcada não é
 * marcada de novo. Teste = expressão + local da tela + tipo. Puro, para teste.
 *
 * Expressão: alternativas separadas por " ou "; cada alternativa exige TODAS as partes separadas por "+".
 *   "Tenho interesse ou Aceitar"                 → um OU outro
 *   "Aguardando passageiro + Nota do passageiro"  → os dois na tela
 * Comparação por palavras inteiras, sem diferença de maiúsculas e acentos ("Destino de" não casa "Destino definido").
 * Na leitura por imagem (99) tolera 1 letra trocada em palavras de 5+ letras ("Cheque antes de" = "Chegue antes de").
 * Atalhos: "Nota do passageiro" (nota com estrela ou nº de corridas), "Avaliação do passageiro" (pedido de avaliação) e
 * "PIN do passageiro" (pedido do PIN).
 */
object RideMarkers {
    // Declaradas antes dos padrões: os testes padrão leem as expressões ao serem criados
    private val orRe = Regex("""\s+ou\s+""", RegexOption.IGNORE_CASE)
    private val marksRe = Regex("""\p{Mn}+""")
    private val nonWordRe = Regex("""[^a-z0-9]+""")

    enum class Stage(val key: String, val label: String) {
        ACEITE("aceite", "Aceite"), INICIO("inicio", "Embarque"), FIM("fim", "Fim");
        companion object { fun of(k: String?) = values().firstOrNull { it.key == k } }
    }

    /** Terço da área do app em que o texto aparece (QUALQUER = em qualquer lugar). */
    enum class Zone(val key: String, val label: String) {
        QUALQUER("qualquer", "qualquer lugar"), SUPERIOR("superior", "parte superior"),
        CENTRO("centro", "centro"), INFERIOR("inferior", "parte inferior");
        companion object { fun of(k: String?) = values().firstOrNull { it.key == k } ?: QUALQUER }
    }

    /** TELA: aparece na tela. TOQUE: o motorista toca no botão com o texto. SOME: estava na tela e sumiu (marca o último instante visto). */
    enum class Kind(val key: String, val label: String) {
        TELA("tela", "aparece na tela"), TOQUE("toque", "toque"), SOME("some", "some da tela");
        companion object { fun of(k: String?) = values().firstOrNull { it.key == k } ?: TELA }
    }

    enum class Special { NOTA, AVALIACAO, PIN }

    /** Parte de uma alternativa: sequência de palavras ou atalho. */
    data class Part(val words: List<String>, val special: Special?)

    data class Test(val expr: String, val zone: Zone = Zone.QUALQUER, val kind: Kind = Kind.TELA) {
        val alternatives: List<List<Part>> = parseExpr(expr)
        val isEmpty: Boolean get() = alternatives.isEmpty()
        fun toJson(): JSONObject = JSONObject().put("expr", expr).put("zone", zone.key).put("kind", kind.key)
    }

    /** Texto lido e posição vertical do centro dele na área do app (0 = topo, 1 = base; NaN = sem posição). */
    data class Line(val text: String, val y: Float = Float.NaN)

    val PLATFORMS = listOf("99", "Uber", "inDrive")

    private fun platformKey(p: String): String? = PLATFORMS.firstOrNull { it.equals(p.trim(), ignoreCase = true) }

    class Config(private val map: Map<String, Map<Stage, List<Test>>>) {
        /** Testes da etapa (sempre 2; expressão vazia = teste desligado). */
        fun tests(platform: String, stage: Stage): List<Test> =
            platformKey(platform)?.let { map[it]?.get(stage) }.orEmpty()

        fun toJson(): String {
            val o = JSONObject()
            for (p in PLATFORMS) {
                val po = JSONObject()
                for (s in Stage.values()) po.put(s.key, JSONArray().apply { tests(p, s).forEach { put(it.toJson()) } })
                o.put(p, po)
            }
            return o.toString()
        }
    }

    private fun t(expr: String, zone: Zone = Zone.QUALQUER, kind: Kind = Kind.TELA) = Test(expr, zone, kind)

    /**
     * Categorias conhecidas de cada plataforma (09/12: "um tiro no escuro é melhor do que nada") — botões "Iniciar
     * <categoria>" / "Finalizar <categoria>". Texto que nunca aparece não marca nada; o que aparecer, marca.
     */
    val UBER_CATEGORIES = listOf("UberX", "priority", "Comfort", "Black", "Flash", "Moto", "Bag", "Juntos", "XL", "Green",
        "Electric", "Elétrico", "Uber")
    val CATEGORIES_99 = listOf("Pop", "Plus", "Comfort", "Black", "Top", "Electric", "Elétrico", "Moto", "Entrega")

    /** Uber: início pelo toque no botão de cada categoria ("Iniciar Uber" cobre "Iniciar Uber Black" etc.). */
    private val UBER_START_ALTS = listOf("Iniciar UberX", "Iniciar viagem") + UBER_CATEGORIES.drop(1).map { "Iniciar $it" }
    /** Uber: "Encerrar" já cobre "Encerrar <categoria>"; o resto deixa explícito. */
    private val UBER_END_ALTS = listOf("Encerrar", "Finalizar viagem", "Encerrar priority", "Coletar pagamento", "Encerrar Comfort")
    private val START_99_ALTS = listOf("Iniciar com PIN", "Digite o PIN") + CATEGORIES_99.map { "Iniciar $it" }
    /**
     * 99 (11/12): na espera do embarque o botão "Iniciar corrida" (ou "Iniciar com PIN", e depois a tela "Digite o PIN")
     * fica na tela e some quando a viagem começa — 1 a 2 s antes do "Carregando…" da navegação. Aparecer na tela marcava
     * o início na CHEGADA (09/12: 20 s a 1 min antes; 11/12 12:18: 6 min antes de a passageira cancelar).
     */
    private val START_99_BUTTONS = listOf("Iniciar corrida", "Iniciar com PIN", "Digite o PIN") + CATEGORIES_99.map { "Iniciar $it" }
    /** 99: tela do PIN — o motorista já tocou em "Iniciar com PIN" (segundos antes do início). */
    private const val PIN_99 = "Digite o PIN"
    /** 99: tela de avaliação logo depois do fim ("Como foi sua corrida com Isac?", "Avaliar como anônimo"). */
    private const val RATE_99 = "Avaliar como anônimo ou Como foi sua corrida"
    /**
     * 99: telas que só existem depois do fim — pedido de avaliação e, nas corridas em dinheiro, a cobrança ("Cobrar do
     * passageiro", "O passageiro pagou"; 14/12 09:52, a avaliação não veio porque a corrida seguinte já estava aceita).
     */
    private const val END_SCREEN_99 = "$RATE_99 ou Cobrar do passageiro ou O passageiro pagou ou Ótima corrida ou Deixe um elogio"

    /** 99 (17/12): telas de avaliação que também só vêm depois do fim ("Ótima corrida!", "Deixe um elogio"). */
    private val RATE_MORE_99 = listOf("Ótima corrida", "Deixe um elogio")
    private val END_99_ALTS = listOf("Finalizar corrida", "Cobrar pagamento") + CATEGORIES_99.map { "Finalizar $it" }

    /**
     * REGRA DO PADRÃO (14/12, definida pelo motorista): o padrão é o que ele usa e funciona, com tudo o que está a mais e
     * ainda não foi lido (não atrapalha); nunca se tira do padrão algo que funciona. Só ficaram de fora do inDrive os
     * três testes que ele trocou por marcarem errado: "Estou aqui" (chegada, não início), "Viagem concluída" por toque
     * (chegava como o botão seguinte e encerrava no embarque, 10/12 13:21) e "Comentários + Enviar" (já coberto pelo
     * "Comentários").
     *
     * Padrão = marcadores ajustados pelo motorista na prática (09/12), com: 99 início quando o botão da espera SOME
     * (11/12; "Cheguei no embarque" e "Iniciar com PIN" aparecem na chegada e marcavam o início cedo), 99 fim quando o
     * botão SOME (aparece antes do fim real e volta a aparecer — fechava a corrida errada) ou pela tela de avaliação,
     * inDrive fim também pela avaliação sem título ("Comentários" + "Enviar", 12:56), Uber Comfort ("Iniciar Comfort"/
     * "Encerrar Comfort") e dinheiro ("Coletar pagamento"), e os botões das categorias conhecidas da Uber e da 99.
     */
    val DEFAULTS = Config(mapOf(
        "99" to mapOf(
            Stage.ACEITE to listOf(t("Corrida aceita ou Chegue antes de"), t("Escolher", kind = Kind.TOQUE)),
            Stage.INICIO to listOf(
                t(START_99_BUTTONS.joinToString(" ou "), Zone.INFERIOR, Kind.SOME),
                t(PIN_99),
            ),
            Stage.FIM to listOf(
                t(END_99_ALTS.joinToString(" ou "), Zone.INFERIOR, Kind.SOME),
                t(END_SCREEN_99),
            ),
        ),
        "Uber" to mapOf(
            Stage.ACEITE to listOf(t("Tenho interesse ou Aceitar", Zone.INFERIOR, Kind.TOQUE), t("Encontro com ou Viagem encontrada")),
            Stage.INICIO to listOf(
                t(UBER_START_ALTS.joinToString(" ou "), Zone.INFERIOR, Kind.TOQUE),
                t("", Zone.INFERIOR, Kind.TOQUE),
            ),
            Stage.FIM to listOf(
                t(UBER_END_ALTS.joinToString(" ou "), Zone.INFERIOR, Kind.TOQUE),
                t("Avaliação do passageiro ou Avaliar passageiro", Zone.INFERIOR),
            ),
        ),
        "inDrive" to mapOf(
            Stage.ACEITE to listOf(t("Oferecendo sua tarifa", Zone.CENTRO), t("Cancelar viagem", Zone.SUPERIOR)),
            Stage.INICIO to listOf(t("A viagem começou", Zone.INFERIOR, Kind.TOQUE), t("Aperte o cinto")),
            Stage.FIM to listOf(t("Avalie seu passageiro", Zone.INFERIOR), t("Comentários", Zone.INFERIOR)),
        ),
    ))

    /**
     * Ajuste combinado em 09/12 aplicado UMA vez aos marcadores salvos (os mesmos itens do [DEFAULTS]), sem mexer no
     * resto do que o motorista configurou: tira "Cheguei no embarque" do 1º início da 99; 1º fim da 99 ("Finalizar
     * corrida…") passa a "some da tela"; 2º fim da inDrive ganha "Comentários + Enviar"; Uber ganha "Iniciar Comfort",
     * "Encerrar Comfort" e "Coletar pagamento"; 99 e Uber ganham os botões das categorias conhecidas ([UBER_CATEGORIES],
     * [CATEGORIES_99]). Retorna o JSON novo, ou null se nada mudou. Pura, para teste.
     */
    fun migrate1570(json: String?): String? {
        if (json.isNullOrBlank()) return null // sem marcadores salvos: valem os padrões (já atualizados)
        val o = try { JSONObject(json) } catch (_: Exception) { return null }
        var changed = false
        fun test(p: String, s: Stage, i: Int): JSONObject? = o.optJSONObject(p)?.optJSONArray(s.key)?.optJSONObject(i)
        fun alts(e: String) = e.trim().split(orRe).map { it.trim() }.filter { it.isNotEmpty() }
        fun has(e: String, a: String) = alts(e).any { normalize(it) == normalize(a) }
        fun addAlts(t: JSONObject, vararg add: String) {
            val e = t.optString("expr", "")
            val missing = add.filterNot { has(e, it) }
            if (missing.isEmpty()) return
            t.put("expr", (alts(e) + missing).joinToString(" ou "))
            changed = true
        }
        test("99", Stage.INICIO, 0)?.let { t ->
            val all = alts(t.optString("expr", ""))
            val keep = all.filterNot { normalize(it) == normalize("Cheguei no embarque") }
            if (keep.size != all.size && keep.isNotEmpty()) { t.put("expr", keep.joinToString(" ou ")); changed = true }
        }
        test("99", Stage.INICIO, 0)?.let { t ->
            if (has(t.optString("expr", ""), "Iniciar com PIN")) addAlts(t, *START_99_ALTS.toTypedArray())
        }
        test("99", Stage.FIM, 0)?.let { t ->
            if (has(t.optString("expr", ""), "Finalizar corrida")) {
                if (Kind.of(t.optString("kind")) == Kind.TELA) { t.put("kind", Kind.SOME.key); changed = true }
                addAlts(t, *END_99_ALTS.toTypedArray())
            }
        }
        test("inDrive", Stage.FIM, 1)?.let { t ->
            if (has(t.optString("expr", ""), "Avalie seu passageiro")) addAlts(t, "Comentários + Enviar")
        }
        test("Uber", Stage.INICIO, 0)?.let { t ->
            if (has(t.optString("expr", ""), "Iniciar UberX")) addAlts(t, *UBER_START_ALTS.toTypedArray())
        }
        test("Uber", Stage.FIM, 0)?.let { t ->
            if (has(t.optString("expr", ""), "Encerrar")) addAlts(t, *UBER_END_ALTS.toTypedArray())
        }
        return if (changed) o.toString() else null
    }

    /**
     * Ajuste da 99 combinado em 11/12 ("se algum marcador não estiver funcionando, pode alterá-lo"), aplicado UMA vez aos
     * marcadores salvos, só nos testes que estão como o motorista deixou:
     * - início 1º: "Cheguei no embarque" e "Iniciar com PIN" aparecem na CHEGADA (12:18 marcou o início 6 min antes de a
     *   passageira cancelar; 09/12, 20 s a 1 min antes) → o botão da espera que SOME da tela quando a viagem começa;
     * - início 2º: "Se precisar, contate o passageiro" é da espera no embarque e nunca casou (o OCR quebra a frase) →
     *   a tela do PIN;
     * - fim 2º: "Avaliar como anônimo" por toque nunca dispara (a 99 é lida por imagem) → aparece na tela (12:04 de
     *   11/12: o fim que o 1º perdeu).
     * Retorna o JSON novo, ou null se nada mudou. Pura, para teste.
     */
    fun migrate1112(json: String?): String? {
        if (json.isNullOrBlank()) return null // sem marcadores salvos: valem os padrões (já atualizados)
        val o = try { JSONObject(json) } catch (_: Exception) { return null }
        var changed = false
        fun test(p: String, s: Stage, i: Int): JSONObject? = o.optJSONObject(p)?.optJSONArray(s.key)?.optJSONObject(i)
        fun alts(e: String) = e.trim().split(orRe).map { it.trim() }.filter { it.isNotEmpty() }
        fun has(e: String, a: String) = alts(e).any { normalize(it) == normalize(a) }
        fun set(t: JSONObject, expr: String, zone: Zone, kind: Kind) {
            if (t.optString("expr", "") == expr && Zone.of(t.optString("zone")) == zone && Kind.of(t.optString("kind")) == kind) return
            t.put("expr", expr).put("zone", zone.key).put("kind", kind.key)
            changed = true
        }
        test("99", Stage.INICIO, 0)?.let { t ->
            val e = t.optString("expr", "")
            if (has(e, "Cheguei no embarque") || has(e, "Iniciar com PIN") || has(e, "Digite o PIN")) {
                set(t, START_99_BUTTONS.joinToString(" ou "), Zone.INFERIOR, Kind.SOME)
            }
        }
        test("99", Stage.INICIO, 1)?.let { t ->
            val e = t.optString("expr", "")
            if (e.isBlank() || normalize(e).contains("contate o passageiro")) set(t, PIN_99, Zone.QUALQUER, Kind.TELA)
        }
        test("99", Stage.FIM, 1)?.let { t ->
            // Só o "Avaliar como anônimo" antigo; quem já tem "Como foi sua corrida" (e as telas da cobrança, 14/12) fica como está
            val e = t.optString("expr", "")
            if (has(e, "Avaliar como anônimo") && !has(e, "Como foi sua corrida")) set(t, RATE_99, Zone.QUALQUER, Kind.TELA)
        }
        return if (changed) o.toString() else null
    }

    /**
     * Ajuste da 99 combinado em 14/12, só ACRESCENTA (nada que funciona sai): o 2º fim ganha as telas da cobrança em
     * dinheiro ("Cobrar do passageiro", "O passageiro pagou"). Só no teste que tem "Avaliar como anônimo". Retorna o
     * JSON novo, ou null se nada mudou. Pura, para teste.
     */
    fun migrate1412(json: String?): String? {
        if (json.isNullOrBlank()) return null // sem marcadores salvos: vale o padrão (já atualizado)
        val o = try { JSONObject(json) } catch (_: Exception) { return null }
        val t = o.optJSONObject("99")?.optJSONArray(Stage.FIM.key)?.optJSONObject(1) ?: return null
        fun alts(e: String) = e.trim().split(orRe).map { it.trim() }.filter { it.isNotEmpty() }
        val cur = alts(t.optString("expr", ""))
        if (cur.none { normalize(it) == normalize("Avaliar como anônimo") }) return null
        val missing = listOf("Cobrar do passageiro", "O passageiro pagou").filterNot { a -> cur.any { normalize(it) == normalize(a) } }
        if (missing.isEmpty()) return null
        t.put("expr", (cur + missing).joinToString(" ou "))
        return o.toString()
    }

    /**
     * Ajuste da 99 autorizado em 17/12 (P5), só ACRESCENTA: o 2º fim ganha "Ótima corrida" e "Deixe um elogio" (08:02 de
     * 17/12: a corrida de R$ 12,53 terminou sem o "Finalizar corrida" lido; essas telas vieram às 08:02:03). Só no teste
     * que já tem a avaliação ("Avaliar como anônimo" ou "Como foi sua corrida"). Retorna o JSON novo, ou null se nada
     * mudou. Pura, para teste.
     */
    fun migrate1712(json: String?): String? {
        if (json.isNullOrBlank()) return null // sem marcadores salvos: vale o padrão (já atualizado)
        val o = try { JSONObject(json) } catch (_: Exception) { return null }
        val t = o.optJSONObject("99")?.optJSONArray(Stage.FIM.key)?.optJSONObject(1) ?: return null
        fun alts(e: String) = e.trim().split(orRe).map { it.trim() }.filter { it.isNotEmpty() }
        val cur = alts(t.optString("expr", ""))
        fun has(a: String) = cur.any { normalize(it) == normalize(a) }
        if (!has("Avaliar como anônimo") && !has("Como foi sua corrida")) return null
        val missing = RATE_MORE_99.filterNot { has(it) }
        if (missing.isEmpty()) return null
        t.put("expr", (cur + missing).joinToString(" ou "))
        return o.toString()
    }

    /**
     * 99 (17/12, P4): telas que só vêm DEPOIS do fim e que encerram a corrida INICIADA que ficou aberta — a pesquisa
     * "Gostou das informações no mapa desta corrida?" (16/12 15:25:00, 8 s depois do fim; 17/12 06:50:43, com o fim
     * perdido) e o valor final "Valor da corrida | +R$ 12,53" (só com o "+", que o marcador não distingue: o histórico de
     * corridas da 99 também mostra o valor). Retorna o que foi reconhecido, ou null. Pura, para teste.
     */
    fun endScreen99(texts: List<String>): String? {
        val lines = texts.map { it.trim() }
        val j = normalize(lines.joinToString(" | "))
        if (j.contains("gostou das informacoes no mapa")) return "pesquisa \"Gostou das informações no mapa\""
        val v = lines.indexOfFirst { normalize(it).contains("valor da corrida") }
        if (v >= 0 && lines.drop(v).take(4).any { plusMoneyRe.containsMatchIn(it) }) return "\"Valor da corrida\" +R$"
        return null
    }

    private val plusMoneyRe = Regex("""^\+\s*R\$\s*\d""")

    /**
     * 99 (17/12, P6): o quadro com "Buscando" ainda mostra a oferta (valor e R$/km, nº de corridas, tarifa, perfil) ou o
     * "Carregando…" do aceite? Então é a transição do aceite, não a volta à busca (14:05:18: "R$7.50 … Carregando.. …
     * Buscando" fez a oferta de R$ 7,50 parecer dispensada). Pura, para teste.
     */
    fun offerStillOnScreen99(texts: List<String>): Boolean {
        val j = texts.joinToString(" | ").lowercase()
        if (j.contains("carregando")) return true
        if (!offerPriceRe.containsMatchIn(j)) return false
        return j.contains("/km") || offerTripsRe.containsMatchIn(j) || j.contains("tarifa base") || j.contains("perfil ")
    }

    private val offerPriceRe = Regex("""r\$\s*\d{1,3}[.,]\d{2}""")
    private val offerTripsRe = Regex("""\d\s*corridas""")

    val DEFAULT_JSON: String = DEFAULTS.toJson()

    /** Configuração salva; plataforma/etapa ausente (ou JSON inválido) fica com o padrão. */
    fun parse(json: String?): Config {
        if (json.isNullOrBlank()) return DEFAULTS
        val o = try { JSONObject(json) } catch (_: Exception) { return DEFAULTS }
        val out = HashMap<String, Map<Stage, List<Test>>>()
        for (p in PLATFORMS) {
            val po = o.optJSONObject(p)
            val stages = HashMap<Stage, List<Test>>()
            for (s in Stage.values()) {
                val arr = po?.optJSONArray(s.key)
                stages[s] = if (arr == null) DEFAULTS.tests(p, s) else (0 until minOf(arr.length(), 2)).map { i ->
                    val to = arr.optJSONObject(i) ?: JSONObject()
                    Test(to.optString("expr", "").trim(), Zone.of(to.optString("zone")), Kind.of(to.optString("kind")))
                }.let { l -> if (l.size < 2) l + List(2 - l.size) { Test("") } else l }
            }
            out[p] = stages
        }
        return Config(out)
    }

    // ---------- Expressão ----------

    fun parseExpr(expr: String): List<List<Part>> =
        expr.trim().split(orRe).mapNotNull { alt ->
            alt.split('+').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { part ->
                val w = words(part)
                if (w.isEmpty()) null else Part(w, specialOf(w.joinToString(" ")))
            }.takeIf { it.isNotEmpty() }
        }

    private fun specialOf(norm: String): Special? = when (norm) {
        "nota do passageiro" -> Special.NOTA
        "avaliacao do passageiro" -> Special.AVALIACAO
        "pin do passageiro" -> Special.PIN
        else -> null
    }

    /** Minúsculas, sem acentos, só letras e números separados por espaço. */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(marksRe, "").replace(nonWordRe, " ").trim()

    fun words(s: String): List<String> = normalize(s).split(' ').filter { it.isNotEmpty() }

    // ---------- Comparação ----------

    /** Nota do passageiro com estrela ("4,89 * 227 corridas", "4,95★"), com nº de corridas ("4,85 (438)") ou "passageiro novo". */
    private val ratingRe = Regex("""(?<![\d.,])[345][.,]\d{1,2}\s*(?:[*★⭐]|\(\d{1,5}\)|\+?\s*\d{1,5}\s*corridas)""", RegexOption.IGNORE_CASE)

    private fun specialMatches(s: Special, text: String): Boolean = when (s) {
        Special.NOTA -> ratingRe.containsMatchIn(text) || OfferParser.passengerTrips(text) != null
        Special.AVALIACAO -> OfferParser.isPassengerRatingRequest(text)
        Special.PIN -> OfferParser.isPinRequest(text)
    }

    fun inZone(y: Float, zone: Zone, unknownAnywhere: Boolean = false): Boolean {
        if (zone == Zone.QUALQUER) return true
        if (y.isNaN()) return unknownAnywhere
        return when (zone) {
            Zone.SUPERIOR -> y < 1f / 3f
            Zone.CENTRO -> y >= 1f / 3f && y < 2f / 3f
            Zone.INFERIOR -> y >= 2f / 3f
            Zone.QUALQUER -> true
        }
    }

    private fun wordEq(a: String, b: String, fuzzy: Boolean): Boolean {
        if (a == b) return true
        if (!fuzzy || a.length < 5 || b.length < 5 || abs(a.length - b.length) > 1) return false
        return levenshtein(a, b) <= 1
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    private fun containsSeq(hay: List<String>, needle: List<String>, fuzzy: Boolean): Boolean {
        if (needle.isEmpty() || needle.size > hay.size) return false
        for (i in 0..hay.size - needle.size) {
            if (needle.indices.all { j -> wordEq(hay[i + j], needle[j], fuzzy) }) return true
        }
        return false
    }

    private fun partMatch(part: Part, lines: List<Pair<Line, List<String>>>, fuzzy: Boolean): String? =
        lines.firstOrNull { (l, w) -> if (part.special != null) specialMatches(part.special, l.text) else containsSeq(w, part.words, fuzzy) }
            ?.first?.text

    /**
     * O teste casa com a leitura? Retorna os textos que casaram (um por parte da alternativa vencedora) ou null.
     * [fuzzy]: leitura por imagem. [unknownAnywhere]: texto sem posição vale em qualquer local (toque sem limites do botão).
     */
    fun match(test: Test, lines: List<Line>, fuzzy: Boolean = false, unknownAnywhere: Boolean = false): List<String>? {
        if (test.isEmpty || lines.isEmpty()) return null
        val inZone = lines.filter { inZone(it.y, test.zone, unknownAnywhere) }.map { it to words(it.text) }
        if (inZone.isEmpty()) return null
        for (alt in test.alternatives) {
            val hits = ArrayList<String>(alt.size)
            for (part in alt) hits.add(partMatch(part, inZone, fuzzy) ?: break)
            if (hits.size == alt.size) return hits
        }
        return null
    }

    // ---------- Estado ----------

    /**
     * 99, depois do botão "Iniciar corrida" sumir: a viagem começou? Exige a navegação ("km/h", "A Ir"), que também aparece
     * na ida e na espera do embarque — por isso sem nada da espera na tela. "Carregando…" com a navegação vale mesmo com o
     * aviso da espera ainda lá (11/12: 08:37:23, 08:49:09, 11:34:12, 11:57:57 e 12:34:05, sempre 1 a 2 s depois do último
     * quadro com o botão). Chat, ligação, aviso do passageiro e o "Carregando…" do chat (12:22, sem navegação; a
     * passageira cancelou às 12:24) só cobrem o botão. Pura, para teste.
     */
    fun after99Start(texts: List<String>): Boolean {
        val j = texts.joinToString(" | ").lowercase()
        val navigating = j.contains("km/h") || texts.any { it.trim().lowercase().let { t -> t == "a ir" || t.startsWith("a ir ") } }
        if (!navigating) return false
        if (j.contains("carregando")) return true
        return WAITING_99.none { j.contains(it) }
    }

    /** Textos da espera no embarque da 99 (e do que cobre o botão nela: chat, ligação, cancelamento, busca). */
    private val WAITING_99 = listOf(
        "aguarde", "contate o", "passaremos a cobrar", "taxa de espera", "sua mensagem", "frase r", "desligar",
        "aguardando passageiro", "cheguei no", "chegue antes", "cancel", "buscando", "conectar", "solicita",
    )

    /**
     * 99: a tela é com certeza de ANTES do início — a ida ("Chegue antes de", com o "Cheque" do OCR; "Cheguei no
     * embarque") ou a espera no embarque ("Iniciar corrida", PIN, contagem da espera). Só nela o topo da navegação é o
     * embarque: a navegação sem nada disso pode ser a viagem já começada, com o DESTINO no topo (14/12 07:48:33, o
     * destino virou o embarque 30 ms antes do início ser registrado). Pura, para teste.
     */
    fun before99Start(texts: List<String>): Boolean {
        val j = texts.joinToString(" | ").lowercase()
        return BEFORE_START_99.any { j.contains(it) }
    }

    private val BEFORE_START_99 = listOf(
        "chegue antes", "cheque antes", "cheguei no embarque", "iniciar corrida", "iniciar com pin", "digite o pin",
        "aguarde", "passaremos a cobrar", "taxa de espera", "aguardando passageiro",
    )

    /**
     * 99: telas que só existem DEPOIS do fim — a cobrança em dinheiro ("Cobrar do passageiro", "O passageiro pagou",
     * "Receba em dinheiro ou Pix") e o pedido de avaliação ("Como foi sua corrida com…", "Avaliar como anônimo",
     * "Ótima corrida!"). Com uma delas, o botão de fim visto num quadro só já vale ([GoneTracker.observe] strong; 14/12
     * 09:52). "Seus ganhos" sozinho não serve (está nos detalhes de corridas antigas e nas regras de campanha), nem
     * "Agradecemos" (resposta a qualquer pesquisa). Pura, para teste.
     */
    /**
     * Como a etapa foi vista, gravado no card: o marcador e o texto que ele reconheceu ('marcador 1º: "Cobrar
     * pagamento"'). Sem texto, só o marcador. Pura, para teste.
     */
    fun via(idx: Int, text: String?): String {
        val t = text?.replace(Regex("\\s+"), " ")?.trim()?.take(40)
        return if (t.isNullOrEmpty()) "marcador ${idx + 1}º" else "marcador ${idx + 1}º: \"$t\""
    }

    fun after99End(texts: List<String>): Boolean {
        val j = texts.joinToString(" | ").lowercase()
        return AFTER_END_99.any { j.contains(it) } || texts.any { OfferParser.isPassengerRatingRequest(it) }
    }

    private val AFTER_END_99 = listOf(
        "cobrar do passageiro", "o passageiro pagou", "receba em dinheiro", "ótima corrida", "otima corrida",
        "avaliar como anônimo", "avaliar como anonimo", "deixe um elogio",
    )

    /** "Aparece na tela": marca só quando o texto surge (não visto nos últimos [holdMs]); a mesma tela parada não repete. */
    class Edge(private val holdMs: Long = 30_000L) {
        private val last = HashMap<String, Long>()
        @Synchronized
        fun rise(key: String, now: Long): Boolean {
            val p = last[key]
            last[key] = now
            return p == null || now - p > holdMs
        }
    }

    /**
     * "Some da tela": o texto estava na tela e sumiu. Retorna o último instante em que foi visto, quando o sumiço se
     * confirma: [known] = a tela atual é um estado conhecido (true confirma, false espera); null = sem regra de estado,
     * confirma com 2 leituras seguidas sem o texto, a 1 s ou mais uma da outra. Visto há mais de [maxAgeMs]: esquece.
     * [minSeen]: leituras mínimas com o texto — um quadro solto não é o botão (11/12 08:44: o aviso "Corrida em
     * dinheiro · Cobrar pagamento" piscou no aceite e encerrou a corrida que mal tinha começado). [strong]: a tela
     * conhecida só existe depois do que sumiu (99: cobrança em dinheiro, avaliação) — aí um quadro basta (14/12 09:52:
     * "Cobrar pagamento" lido uma vez, 3 s antes de "Cobrar do passageiro"; o fim só veio 7 min depois, no início da
     * corrida seguinte).
     */
    class GoneTracker(private val maxAgeMs: Long = 3 * 60_000L, private val minSeen: Int = 2) {
        private var seenAt = -1L
        private var firstAbsentAt = -1L
        private var seenCount = 0

        @Synchronized
        fun observe(present: Boolean, now: Long, known: Boolean? = null, strong: Boolean = false): Long? {
            if (present) { seenAt = now; seenCount++; firstAbsentAt = -1L; return null }
            val s = seenAt
            if (s < 0L) return null
            if (now - s > maxAgeMs) { reset(); return null }
            if (firstAbsentAt < 0L) firstAbsentAt = now
            val confirmed = when (known) {
                true -> true
                false -> false
                null -> now - firstAbsentAt >= 1_000L
            }
            if (!confirmed) return null
            val enough = seenCount >= minSeen || (strong && known == true)
            reset()
            return if (enough) s else null
        }

        @Synchronized
        fun reset() {
            seenAt = -1L
            firstAbsentAt = -1L
            seenCount = 0
        }
    }
}
