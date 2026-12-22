package ai.gcodeflow

import org.json.JSONObject
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Regra do endereço que entra no card (pedido de 21/12): tipo de logradouro + nome + número — com bairro e cidade quando
 * houver — ou o nome de um lugar (escola, academia, shopping…). O que não passa não vira endereço: o campo mostra
 * "Endereço não lido" e a leitura recusada fica guardada à parte, só para ajudar a preencher.
 *
 * Rua sem número continua no card quando é a própria plataforma que mostra assim (a Uber esconde o número em metade das
 * ofertas), marcada como "sem número". Tudo puro, para teste.
 */
object CardAddress {
    enum class Kind {
        /** Logradouro com número (com ou sem o nome de um lugar antes). */
        NUMBERED,
        /** Lugar com nome próprio (escola, shopping, estação, praça), mesmo sem número. */
        PLACE,
        /** Logradouro sem número: só vale quando veio da oferta da própria plataforma. */
        STREET_ONLY,
        /** Não é endereço (pedaço de tela, só bairro, texto ilegível). */
        INVALID,
    }

    /** Partes de um endereço: [place] nome do lugar antes da rua, [type] "Rua", [name], [number] e [rest] (bairro, cidade). */
    data class Street(val place: String?, val type: String, val name: String, val number: String?, val rest: String)

    private const val TYPE = """rua|avenida|alameda|travessa|estrada|rodovia|viela|marginal|viaduto|ladeira|beco|passagem|acesso|""" +
        """servid[aã]o|caminho|pra[cç]a|largo|ponte|via|r\.|av\.?|al\.|trav\.|tv\.|estr\.|est\.|rod\.|p[cç]a?\.|lgo\.|lg\."""

    /** Tipos que já são um lugar: a praça e o largo quase nunca têm número. */
    private val placeTypeRe = Regex("""^(?:pra[cç]a|largo|ponte|viaduto|p[cç]a?\.|lgo\.|lg\.)$""", RegexOption.IGNORE_CASE)

    /** Logradouro no início do texto ou de um trecho dele: "Rua X", "Shopping Y, Av. X", "Lugar (Avenida X". */
    private val streetRe = Regex("""(?:^|[,(|–]\s*|\s-\s*)($TYPE)\s+(?=[\p{L}\d])""", RegexOption.IGNORE_CASE)

    /** Número depois da vírgula: ", 210", ", n° 390", ", 12A", ", 03". Nada de ":", "!" ou "%" logo depois (rótulo do mapa). */
    private val commaNumberRe = Regex(
        """^([^,(]*?[\p{L}\d][^,(]*?)\s*,\s*(?:n[ºo°.]{0,2}\s*)?(0{0,3}[1-9]\d{0,4}(?:\s?[A-Za-z](?![\p{L}\d]))?)(?=\s*(?:$|,|-|–|\(|;|/|\.))""",
        RegexOption.IGNORE_CASE)
    private val noDigitsRe = Regex("""^([^,(]*?\p{L}[^,(]*?)\s*,?\s*(s\s?/\s?n[ºo°]?)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val roadKmRe = Regex("""^([^,(]*?\p{L}[^,(]*?)\s*,?\s*(km\s*\d{1,3}(?:[.,]\d)?)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)

    /** Número sem vírgula, como o inDrive escreve: "Rua Açucena 951 (Jardim das Flores)", "Rua Martim Carrasco 29". */
    private val spaceNumberRe = Regex("""^([^,(]*?\p{L}{3,}[^,(\d]*?)\s+(0{0,3}[1-9]\d{0,4}[A-Za-z]?)(?=\s*(?:$|\(|,|-))""")

    /** Nomes de lugar: valem sozinhos, sem rua nem número. */
    private val placeWordRe = Regex(
        """(?<![\p{L}\d])(?:escola|col[eé]gio|creche|e\.?e\.?|emef|emei|emeb|epg|cei|ceu|etec|fatec|senai|sesi|senac|sesc|faculdade|""" +
            """universidade|uni[a-z]{3,}|academia|gym|fit|shopping|outlet|mercado|supermercados?|hipermercado|atacad[aã]o|atacadista|""" +
            """assa[ií]|carrefour|extra|hospital\p{L}*|maternidade|upa|ubs|ama|pronto[ -]?socorro|cl[ií]nica|laborat[oó]rio|posto|""" +
            """farm[aá]cia|drogaria|drogasil|ultrafarma|igreja|par[oó]quia|capela|templo|santu[aá]rio|assembleia|esta[cç][aã]o|""" +
            """metr[oô]|terminal|aeroporto|aeropuerto|rodovi[aá]ria|hotel|motel|pousada|hostel|condom[ií]nio|residencial|""" +
            """edif[ií]cio|pr[eé]dio|torre|bar|restaurante|lanchonete|pizzaria|padaria|churrascaria|caf[eé]|frutaria|a[cç]ougue|""" +
            """banco|ag[eê]ncia|loja|magazine|centro\s+(?:comercial|m[eé]dico|esportivo|cultural|de)|galp[aã]o|est[aá]dio|arena|""" +
            """gin[aá]sio|clube|teatro|cinema|museu|biblioteca|sambódromo|sambodromo|delegacia|f[oó]rum|cart[oó]rio|prefeitura|""" +
            """poupatempo|detran|batalh[aã]o|quartel|cemit[eé]rio|vel[oó]rio|parque\s+(?:ecol[oó]gico|municipal|estadual|shopping)|""" +
            """oficina|auto\s+(?:mec[aâ]nica|posto|escola|pe[cç]as)|associa[cç][aã]o|instituto|funda[cç][aã]o|sindicato)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE)

    /** Pedaços de tela que nunca são endereço nem nome de lugar. */
    private val junkRe = Regex(
        """r\$|pre[cç]o|servi[cç]o\s*\d|\d\s*%|cart[aã]o|dinheiro|perfil|essencial|corrid[ae]|\bkm/h\b|\d\s*km\b(?!\s*\d)|\d\s*min\b|""" +
            """\b\d{1,2}:\d{2}\b|cancelad|aceitar|recusar|pedido finalizado|endere[cç]o\s+n[aã]o\s+lido""",
        RegexOption.IGNORE_CASE)

    private val leadMarkRe = Regex("""^[\s•●·◦○▪■◼◾▫□©|*\-–.,;:]+""")

    /** Palavras depois das quais a quebra de linha do card virou uma vírgula que não existe no endereço. */
    private const val JOINERS = """jardim|jd\.?|vila|vl\.?|parque|pq\.?|conjunto|cidade|residencial|condom[ií]nio|ch[aá]cara|s[ií]tio|""" +
        """nossa|senhora|santa|santo|s[aã]o|de|da|do|das|dos|e|dr\.?|dra\.?|doutora?|prof\.?|professora?|pres\.?|presidente|cel\.?|""" +
        """coronel|eng\.?|engenheiro|padre|pe\.|dom|dona|maj\.?|major|cap\.?|capit[aã]o|gen\.?|general|brig\.?|brigadeiro|""" +
        """visc\.?|visconde|bar[aã]o|conselheiro|gov\.?|governador|sen\.?|senador|dep\.?|deputado|ver\.?|vereador|mal\.?|marechal"""
    private val typeCommaRe = Regex("""(^|[\s,(])($TYPE)\s*,\s+(?=[\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val joinerCommaRe = Regex("""(?<![\p{L}\d])($JOINERS)\s*,\s+(?=\p{L})""", RegexOption.IGNORE_CASE)
    private val beforeJoinerRe = Regex("""(?<=\p{L})\s*,\s+(?=(?:de|da|do|das|dos|e)\s+\p{L})""")
    private val splitNameRe = Regex(
        """((?:^|[,(]\s*)(?:$TYPE)\s+[^,(\d]*?\p{L})\s*,\s+(\p{Lu}[^,(\d]*?)\s*,\s*(?=0{0,3}[1-9]\d{0,4}(?:\s*(?:$|,|-|\()))""", RegexOption.IGNORE_CASE)

    /** Até 3 pedaços curtos soltos antes do tipo de logradouro ("ZA Rua Dourado", "eaa A Rua X", "ORua Y"): resto do desenho do mapa. */
    private val noiseBeforeTypeRe = Regex("""^((?:\S{1,4}\s+){1,3})(?=(?:rua|avenida|alameda|travessa|estrada|rodovia|r\.|av\.)\s)""", RegexOption.IGNORE_CASE)
    private val gluedBeforeTypeRe = Regex("""^[A-Za-z\d]{1,2}(?=(?:Rua|Avenida|Alameda|Travessa|Estrada|Rodovia)\s)""")

    /** Siglas curtas que são o nome do lugar ("EE Pedro Vaghi, Rua X"), nunca ruído. */
    private val shortPlaceRe = Regex("""^(?:e\.?e\.?|upa|ubs|ama|ceu|cei|epg|emef|emei|emeb|etec|sesc|sesi|bar)$""", RegexOption.IGNORE_CASE)
    private val stopTailRe = Regex("""\s*,?\s*(?:[Oo0•●]\s+)?\d+\s*parada(?:s|\(s\))?\s*$""", RegexOption.IGNORE_CASE)
    private val vLostRe = Regex("""^v\.\s+(?=\p{Lu})""")
    /** "Av.Brigadeiro" → "Av. Brigadeiro". */
    private val gluedTypeRe = Regex("""((?:^|[\s,(])(?:av|r|al|tv|trav|estr|rod)\.)(?=\p{L})""", RegexOption.IGNORE_CASE)
    /** Ponto que o OCR lê no lugar da vírgula depois do número: "337., Vila União", "328. Vila Sabrina". */
    private val numberDotRe = Regex("""(,\s*0{0,3}[1-9]\d{0,4}[A-Za-z]?)\s*\.+\s*,?\s*(?=\p{L}{2,})""")
    /** Sobra no fim: ", ..", ", 5 m" (aviso do card logo abaixo do destino). */
    private val tailRe = Regex("""(?:,\s*\.{1,3}|,\s*\d{1,3}\s*m(?:in(?:utos?)?)?\.?)\s*$""", RegexOption.IGNORE_CASE)

    /**
     * Endereço arrumado, sem mudar o que ele diz: tira o marcador e o ruído de até 4 caracteres antes da rua, as vírgulas
     * que a quebra de linha criou ("Avenida, Brigadeiro Faria Lima, 3250") e a repetição da leitura ("Rua Dourado, 236 Rua
     * Dourado, 236"). null = nada escrito.
     */
    fun tidy(raw: String?): String? {
        var s = raw?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return null
        s = undouble(s).replace(Regex("""\s+"""), " ").replace(leadMarkRe, "").replace(stopTailRe, "")
        s = s.replace(Regex("""\s+,"""), ",").replace(Regex(""",(?=[^\s\d])"""), ", ").replace(Regex(""",\s*(?:,\s*)+"""), ", ")
        s = s.replace(tailRe, "").replace(vLostRe, "Av. ")
        s = s.replace(gluedBeforeTypeRe, "").replace(gluedTypeRe) { "${it.groupValues[1]} " }
        noiseBeforeTypeRe.find(s)?.let { m ->
            // Com vírgula é o nome do lugar ("Mix 82, Rua dos Arcos, 84")
            if (!m.groupValues[1].contains(',') && m.groupValues[1].trim().split(' ').none { shortPlaceRe.matches(it) }) s = s.substring(m.range.last + 1)
        }
        s = s.replace(typeCommaRe) { "${it.groupValues[1]}${it.groupValues[2]} " }
        s = s.replace(joinerCommaRe) { "${it.groupValues[1]} " }.replace(beforeJoinerRe, " ")
        s = joinName(s)
        s = unrepeat(s).replace(numberDotRe) { "${it.groupValues[1]}, " }
        return s.trim(' ', ',', '-', '–', '|', ';').takeIf { it.isNotEmpty() }
    }

    private val doubledAccentRe = Regex("""([ãõáéíóúâêôàçÃÕÁÉÍÓÚÂÊÔÀÇ])\1+""")

    /**
     * Letra acentuada repetida pelo OCR ("Sãão Paulo", lido assim num print real da lista da 99 em 21/12): em português ela
     * nunca se repete. O texto sai composto (NFC), para o "ã" ser uma letra só.
     */
    fun undouble(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC).replace(doubledAccentRe) { it.groupValues[1] }

    /** Nome partido pela quebra de linha: "Avenida Benjamin Harris, Hunicutt, 1750" → "Avenida Benjamin Harris Hunicutt, 1750". */
    private fun joinName(s: String) = s.replace(splitNameRe) { "${it.groupValues[1]} ${it.groupValues[2]}, " }

    /** "Rua Dourado, 236 Rua Dourado, 236" → "Rua Dourado, 236" (a repetição pode vir cortada pela tela). */
    private fun unrepeat(s: String): String {
        val starts = Regex("""(?<=[\d\s,])(?:$TYPE)\s+(?=\p{L})""", RegexOption.IGNORE_CASE).findAll(s).map { it.range.first }.filter { it >= 8 }
        for (i in starts) {
            val a = s.substring(0, i).trim(' ', ',')
            val b = joinName(s.substring(i).trim(' ', ','))
            val x = commaNumberOf(a) ?: continue
            val y = commaNumberOf(b)
            if (y != null) {
                if (x.second == y.second && sameName(x.first, y.first)) return if (b.length > a.length) b else a
            } else if (Regex("""\.{2,}\s*$""").containsMatchIn(b)) {
                val cut = streetRe.find(b)?.let { b.substring(it.range.last + 1) }?.trim(' ', '.', ',')
                if (cut != null && !cut.contains(',') && sameName(x.first, cut)) return a
            }
        }
        return s
    }

    private fun commaNumberOf(s: String): Pair<String, String>? {
        val m = streetRe.find(s) ?: return null
        val n = commaNumberRe.find(s.substring(m.range.last + 1)) ?: return null
        return n.groupValues[1] to n.groupValues[2]
    }

    /** Partes do endereço, já arrumado; null = sem tipo de logradouro. [source] inDrive: o número pode vir sem vírgula. */
    fun street(source: String?, text: String?): Street? {
        val s = tidy(text) ?: return null
        val m = streetRe.find(s) ?: return null
        val type = m.groupValues[1]
        val place = s.substring(0, m.range.first).trim(' ', ',', '(', '-', '–', '|').ifBlank { null }
        val after = s.substring(m.range.last + 1)
        val num = commaNumberRe.find(after) ?: noDigitsRe.find(after) ?: roadKmRe.find(after)
            ?: (if (source.equals("inDrive", ignoreCase = true)) spaceNumberRe.find(after) else null)
        val name: String
        val rest: String
        if (num != null) {
            name = num.groupValues[1].trim()
            rest = after.substring(num.range.last + 1)
        } else {
            val cut = Regex("""\s*(?:,|\(|\s-\s*|\s–\s*)""").find(after)
            name = (if (cut != null) after.substring(0, cut.range.first) else after).trim()
            rest = if (cut != null) after.substring(cut.range.first) else ""
        }
        if (name.none { it.isLetterOrDigit() }) return null
        return Street(place, type, name, num?.groupValues?.get(2)?.trim(), rest.trim(' ', ',', '(', ')', '-', '–', '.'))
    }

    /** O texto antes da rua é o nome de um lugar, e não ruído? */
    private fun isPlaceName(s: String?): Boolean {
        if (s == null || junkRe.containsMatchIn(s)) return false
        return placeWordRe.containsMatchIn(s) || (s.count { it.isLetter() } >= 6 && Regex("""\p{L}{4,}""").containsMatchIn(s))
    }

    fun classify(source: String?, text: String?): Kind {
        val s = tidy(text) ?: return Kind.INVALID
        val st = street(source, s)
        if (st != null) {
            val okName = Regex("""\p{L}{3,}""").containsMatchIn(st.name)
            if (st.number != null && (okName || st.name.any { it.isLetterOrDigit() })) return Kind.NUMBERED
            if (isPlaceName(st.place)) return Kind.PLACE
            if (placeTypeRe.matches(st.type) && okName) return Kind.PLACE
            // Só um rótulo do mapa ("R. Neomuceno 0", "R. 08:32"): o "nome" não pode ter lixo junto
            if (junkRe.containsMatchIn(s)) return Kind.INVALID
            return if (okName || Regex("""^[\p{L}\d]{1,3}$""").matches(st.name)) Kind.STREET_ONLY else Kind.INVALID
        }
        if (junkRe.containsMatchIn(s) || s.count { it.isLetter() } < 5) return Kind.INVALID
        if (placeWordRe.containsMatchIn(s)) return Kind.PLACE
        // inDrive: "Kaya Life (Alphaville)" — o nome do lugar e, entre parênteses, o bairro
        if (source.equals("inDrive", ignoreCase = true) && Regex("""^[^()]*\p{L}{4,}[^()]*\([^()]*\p{L}{4,}""").containsMatchIn(s)) return Kind.PLACE
        return Kind.INVALID
    }

    /** O que entra no card: [text] (arrumado e válido) ou, se não passou na regra, [rejected] (a leitura recusada). */
    data class Reading(val text: String?, val rejected: String?)

    fun forCard(source: String?, raw: String?): Reading {
        val t = tidy(raw) ?: return Reading(null, null)
        return if (classify(source, t) == Kind.INVALID) Reading(null, t) else Reading(t, null)
    }

    /**
     * Endereço da etapa atual no topo da navegação: só o texto completo da plataforma — tipo + nome + vírgula + número.
     * Os nomes que o mapa escreve nas ruas ("R. São Manoel 3", "AV. Aricandtva 9") não têm a vírgula: de 71 trocas lidas
     * em 20 e 21/12, as 17 sem vírgula estavam todas erradas. Uma letra mal lida no tipo ("RUd grano") também não passa.
     */
    fun navHeader(raw: String?): String? {
        val s = tidy(raw) ?: return null
        val m = streetRe.find(s) ?: return null
        val n = commaNumberRe.find(s.substring(m.range.last + 1)) ?: return null
        if (!Regex("""\p{L}{4,}""").containsMatchIn(n.groupValues[1])) return null
        if (n.groupValues[1].any { it in "!?:;*<>|\"" }) return null
        val place = s.substring(0, m.range.first).trim(' ', ',', '(', '-', '–', '|').takeIf { isPlaceName(it) }
        val rest = s.substring(m.range.last + 1 + n.range.last + 1).trim(' ', ',', '(', '-', '–', '.')
        val out = listOf(place.orEmpty(), "${m.groupValues[1]} ${n.groupValues[1].trim()}", n.groupValues[2], if (cutRest(rest)) "" else rest)
            .filter { it.isNotBlank() }.joinToString(", ")
        return out.takeIf { !junkRe.containsMatchIn(it) }
    }

    /** Bairro que a tela cortou ("C..", "Jardim", "Conjunto Hab."): não diz nada, e atrapalha achar o endereço no mapa. */
    private fun cutRest(rest: String): Boolean {
        val words = rest.lowercase().split(Regex("""[^\p{L}\d]+""")).filter { it.isNotEmpty() }
        return words.sumOf { w -> w.count { it.isLetter() } } < 4 || words.all { it in bairroPrefixes }
    }

    private val bairroPrefixes = setOf("jardim", "jd", "vila", "vl", "parque", "pq", "conjunto", "hab", "habitacional", "cidade", "residencial",
        "chácara", "chacara", "sítio", "sitio", "alto", "nova", "novo", "núcleo", "nucleo", "portal", "recanto")

    // ------------------------------------------------------------------ comparação

    private val wordFix = Regex("""\p{Mn}+""")
    private val smallWords = setOf("de", "da", "do", "das", "dos", "e")
    private val titles = mapOf("dr" to "doutor", "dra" to "doutora", "prof" to "professor", "pres" to "presidente", "cel" to "coronel",
        "eng" to "engenheiro", "pe" to "padre", "maj" to "major", "cap" to "capitao", "gen" to "general", "brig" to "brigadeiro",
        "visc" to "visconde", "gov" to "governador", "sen" to "senador", "dep" to "deputado", "ver" to "vereador", "mal" to "marechal",
        "sta" to "santa", "sto" to "santo", "ns" to "nossasenhora", "n" to "nossa", "sra" to "senhora")

    /** Nome da rua para comparar: sem acento, títulos por extenso, "l"/"i" e "0"/"o" iguais (confusões do OCR). */
    fun nameKey(name: String): String = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(wordFix, "")
        .split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() && it !in smallWords }.joinToString("") { titles[it] ?: it }
        .replace('l', 'i').replace('0', 'o')

    fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j - 1] + (if (a[i - 1] == b[j - 1]) 0 else 1), prev[j] + 1, cur[j - 1] + 1)
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * Mesmo nome de rua, com o erro de letra do OCR ("Pariaot" = "Parigot") e o sobrenome que a plataforma abrevia
     * ("Hunnicutt" = "Benjamin Harris Hunnicutt"): 1 letra trocada a cada 6, até 3.
     */
    fun sameName(a: String, b: String): Boolean {
        val x = nameKey(a); val y = nameKey(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val (s, l) = if (x.length <= y.length) x to y else y to x
        if (s.length < 5) return false
        if (distance(s, l) <= minOf(3, l.length / 6)) return true
        // Só o fim ou só o começo do nome (texto cortado pela tela, sobrenome sozinho)
        if (s.length >= 7) {
            val tol = minOf(2, s.length / 6)
            if (distance(s, l.takeLast(s.length)) <= tol || distance(s, l.take(s.length)) <= tol) return true
        }
        return false
    }

    /** Número da casa para comparar: "03" = "3". */
    fun numberKey(n: String?): String = n.orEmpty().trimStart('0').lowercase()

    /** Mesmo logradouro (o número não conta)? */
    fun sameStreet(a: Street?, b: Street?): Boolean = a != null && b != null && sameName(a.name, b.name)

    fun sameStreet(source: String?, a: String?, b: String?): Boolean = sameStreet(street(source, a), street(source, b))

    /**
     * O endereço lido no topo da navegação ([seen]) diz o mesmo que o do card ([card])? Mesma rua e número igual ou
     * cortado pela tela ("Rua Dourado, 23" = "Rua Dourado, 236"). Aí fica o do card, a não ser que o novo seja mais
     * completo ([moreComplete]).
     */
    fun sameAddress(source: String?, card: String?, seen: String?): Boolean {
        val a = street(source, card) ?: return false
        val b = street(source, seen) ?: return false
        if (!sameStreet(a, b)) return false
        val x = numberKey(a.number ?: return true)
        val y = numberKey(b.number ?: return true)
        return x == y || (y.length < x.length && x.startsWith(y)) || (x.length < y.length && y.startsWith(x))
    }

    /**
     * [b] acrescenta ao [a]: o número que faltava ou estava cortado, ou o bairro/cidade. [onScreen]: [b] é o topo da navegação, em
     * que a tela mistura pedaços do mapa ("Rua Teresa Caseiro, 126, Jardim Ema ndré z") — só vale se o bairro do card estava cortado.
     */
    fun moreComplete(source: String?, a: String?, b: String?, onScreen: Boolean = false): Boolean {
        val x = street(source, a) ?: return street(source, b) != null
        val y = street(source, b) ?: return false
        val nx = numberKey(x.number); val ny = numberKey(y.number)
        if (ny.length != nx.length) return ny.length > nx.length && (nx.isEmpty() || ny.startsWith(nx))
        if (x.place != null && y.place == null) return false
        if (onScreen) return cutRest(x.rest) && !cutRest(y.rest)
        return letters(y.rest) >= letters(x.rest) + 4
    }

    /** Rua e número certos, mas sem bairro, ou com ele cortado pela tela ("Rua X, 135, Jardim"). */
    fun isCut(source: String?, text: String?): Boolean = street(source, text)?.let { it.number != null && cutRest(it.rest) } ?: false

    private fun letters(s: String) = s.count { it.isLetter() }

    // ------------------------------------------------------------------ montagem

    private val typeNames = mapOf("r." to "Rua", "av." to "Avenida", "av" to "Avenida", "al." to "Alameda", "trav." to "Travessa", "tv." to "Travessa",
        "estr." to "Estrada", "est." to "Estrada", "rod." to "Rodovia", "pç." to "Praça", "pc." to "Praça", "pça." to "Praça", "pca." to "Praça",
        "lgo." to "Largo", "lg." to "Largo")

    /** "R." → "Rua", "AV." → "Avenida". */
    fun fullType(type: String): String = typeNames[type.lowercase()] ?: type.lowercase().replaceFirstChar { it.uppercase() }

    private val ufNames = mapOf("são paulo" to "SP", "sao paulo" to "SP", "rio de janeiro" to "RJ", "minas gerais" to "MG", "paraná" to "PR",
        "parana" to "PR", "santa catarina" to "SC", "rio grande do sul" to "RS", "espírito santo" to "ES", "bahia" to "BA", "goiás" to "GO")

    /**
     * Endereço que o Google devolve para uma coordenada, no formato do card: "R. X, 123 - Jardim Y, Guarulhos - SP,
     * 07000-000, Brasil" → "Rua X, 123, Jardim Y, Guarulhos - SP". null = não veio rua com número.
     */
    fun fromGeocoder(street: String?, number: String?, bairro: String?, city: String?, state: String?, line: String?): String? {
        val fromLine = line?.replace(Regex(""",\s*(?:Brasil|Brazil)\s*$""", RegexOption.IGNORE_CASE), "")?.replace(Regex(""",?\s*\b\d{5}-?\d{3}\b"""), "")
        val st = street?.trim()?.takeIf { it.isNotEmpty() }
        val nr = number?.trim()?.takeIf { it.any(Char::isDigit) }
        val parsed = street(null, if (st != null) "$st${nr?.let { ", $it" } ?: ""}" else fromLine) ?: return null
        val num = parsed.number ?: nr ?: return null
        val uf = state?.trim()?.let { ufNames[it.lowercase()] ?: it.takeIf { s -> s.length == 2 }?.uppercase() }
        val lineRest = street(null, fromLine)?.rest
        val tail = if (!bairro.isNullOrBlank() || !city.isNullOrBlank()) {
            listOfNotNull(bairro?.trim()?.ifEmpty { null }, city?.trim()?.ifEmpty { null }?.let { if (uf != null) "$it - $uf" else it }).joinToString(", ")
        } else lineRest?.replace(Regex("""^\s*-\s*"""), "").orEmpty()
        return listOf("${fullType(parsed.type)} ${parsed.name}", num, tail).filter { it.isNotBlank() }.joinToString(", ")
    }

    // ------------------------------------------------------------------ no card

    /** Quem escreveu o endereço do card ("…AddressVia"): o motorista, a coordenada do GPS, a tela de detalhes da corrida ou a lista da 99. */
    const val VIA_MANUAL = "manual"
    const val VIA_GPS = "gps"
    const val VIA_DETAILS = "detalhes"
    const val VIA_LIST = "lista"
    /** Lido do print escolhido no pop-up "Preencher card". */
    const val VIA_PRINT = "print"

    fun str(o: JSONObject, k: String): String? = if (!o.has(k) || o.isNull(k)) null else o.optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }

    /**
     * Endereço lido pelo app no campo [key] ("pickupAddress" ou "dropoffAddress") do card: o que passa na regra entra arrumado;
     * o que não passa fica em "…Raw" e o campo, vazio ("Endereço não lido" na tela).
     */
    fun put(o: JSONObject, key: String, source: String?, raw: String?, via: String? = null) {
        val r = forCard(source, raw)
        o.put(key, r.text ?: JSONObject.NULL)
        if (r.rejected != null) o.put(key + "Raw", r.rejected) else o.remove(key + "Raw")
        if (via != null && r.text != null) o.put(key + "Via", via) else o.remove(key + "Via")
    }

    /** Endereço que o motorista escreveu: entra como está, e nenhuma leitura o troca. Apagado = volta a poder ser preenchido. */
    fun putTyped(o: JSONObject, key: String, text: String?) {
        val t = text?.trim()?.takeIf { it.isNotEmpty() }
        o.put(key, t ?: JSONObject.NULL)
        o.remove(key + "Raw"); o.remove(key + "Confirmed")
        if (t != null) o.put(key + "Via", VIA_MANUAL) else o.remove(key + "Via")
    }

    /** O campo [key] do card é este texto [raw] da oferta (igual, arrumado pela regra ou recusado por ela)? */
    fun isReading(o: JSONObject, key: String, raw: String?): Boolean {
        val cur = str(o, key)
        val want = raw?.trim()?.ifBlank { null }
        if (cur == want) return true
        val r = forCard(o.optString("source"), want)
        return if (r.rejected != null) cur == null && str(o, key + "Raw") == r.rejected else cur == r.text
    }

    /**
     * O endereço do card veio do topo da navegação da 99 ("…Confirmed") e é só o nome que o mapa escreve na rua ("R. Carlos 9")?
     * Até a v1.5.144 ele entrava no lugar do endereço da corrida.
     */
    fun isMapLabel(o: JSONObject, key: String): Boolean {
        val text = str(o, key) ?: return false
        return o.optString(key + "Confirmed") == "navegação" && o.optString("source") == "99" && navHeader(text) == null && classify("99", text) != Kind.PLACE
    }

    /** Endereço que nenhuma leitura da tela pode trocar: o do motorista e o da coordenada mandada ao GPS (exato). */
    fun isProtected(o: JSONObject, key: String): Boolean = str(o, key) != null && o.optString(key + "Via") in listOf(VIA_MANUAL, VIA_GPS)

    private val kinds = ConcurrentHashMap<String, Kind>()

    /** [classify] com memória: a tela do histórico pergunta de novo por todos os cards a cada mudança. */
    fun kindOf(source: String?, text: String?): Kind {
        if (text.isNullOrBlank()) return Kind.INVALID
        if (kinds.size > 4_000) kinds.clear()
        return kinds.getOrPut("$source|$text") { classify(source, text) }
    }

    /** Rua + número + bairro/cidade em um texto só, com o nome do lugar na frente quando houver. */
    fun compose(place: String?, type: String, name: String, number: String?, rest: String?): String =
        listOf(place.orEmpty(), "${fullType(type)} $name", number.orEmpty(), rest.orEmpty().trim(' ', ',', '-', '–'))
            .filter { it.isNotBlank() }.joinToString(", ")
}
