package ai.gcodeflow

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.Executors

/**
 * Bairro dos Correios (base de CEP, consulta pelo ViaCEP) para o endereço da oferta. As plataformas às vezes mostram
 * outro bairro (Uber "Avenida Silvestre Pires de Freitas, Taboão" → Correios: Jardim Paraíso, CEP 07144-000).
 * Rua + número + cidade → logradouros da base → faixa de numeração ("de 1281 a 2053 - lado ímpar") → bairro.
 * Respostas guardadas no aparelho (rua repetida sai na hora, sem internet).
 */
object CepBairro {

    data class Query(val street: String, val number: Int?, val city: String?, val cep: String? = null)

    private val cepRe = Regex("""\b(\d{5})-?(\d{3})\b""")

    /** Um logradouro da base: CEP, nome, complemento (faixa de numeração) e bairro. */
    data class Entry(val cep: String, val street: String, val complement: String, val bairro: String, val city: String = "")

    private val streetTypes = linkedMapOf(
        "avenida" to "Avenida", "av" to "Avenida", "rua" to "Rua", "r" to "Rua", "alameda" to "Alameda", "al" to "Alameda",
        "travessa" to "Travessa", "tv" to "Travessa", "trav" to "Travessa", "estrada" to "Estrada", "estr" to "Estrada",
        "est" to "Estrada", "praca" to "Praça", "praça" to "Praça", "pc" to "Praça", "pca" to "Praça", "rodovia" to "Rodovia",
        "rod" to "Rodovia", "viela" to "Viela", "largo" to "Largo", "lgo" to "Largo", "viaduto" to "Viaduto",
        "passagem" to "Passagem", "vila" to "", // "Vila" sozinho é bairro, não tipo de rua
    ).filterValues { it.isNotEmpty() }

    private val wordAbbrev = mapOf(
        "pres" to "Presidente", "dr" to "Doutor", "dra" to "Doutora", "prof" to "Professor", "profa" to "Professora",
        "eng" to "Engenheiro", "gen" to "General", "cel" to "Coronel", "cap" to "Capitão", "ten" to "Tenente",
        "brig" to "Brigadeiro", "sto" to "Santo", "sta" to "Santa", "pe" to "Padre", "dep" to "Deputado",
        "ver" to "Vereador", "gov" to "Governador", "mal" to "Marechal", "sen" to "Senador", "min" to "Ministro",
        "maj" to "Major", "com" to "Comendador", "nsa" to "Nossa", "sra" to "Senhora",
    )

    private val cities = listOf("Guarulhos", "São Paulo", "Arujá", "Itaquaquecetuba", "Mairiporã", "Santa Isabel")

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /**
     * "Av. Emilio Ribas, 2.051, Jd Tranquilidade, Guarulhos" → (Avenida Emilio Ribas, 2051, Guarulhos);
     * "Rua Jaboticabeira, 168 (Vila Sirena, Guarulhos- SP)"; "Avenida Brigadeiro, Faria Lima, 1361 - Jardim Cocaia"
     * (OCR da 99 quebra o nome). Sem tipo de rua (nome de loja, "O (3 min 434 m)") → null.
     */
    fun parse(address: String?): Query? {
        val raw = address?.replace('\n', ' ')?.trim() ?: return null
        if (raw.length < 6) return null
        // CEP no endereço ("Guarulhos - SP, 07191-110"): o mais exato — sai direto da base
        val cep = cepRe.find(raw)?.let { it.groupValues[1] + it.groupValues[2] }
        val q = parseStreet(raw)
        return when {
            q != null -> q.copy(cep = cep)
            cep != null -> Query("", null, null, cep)
            else -> null
        }
    }

    private fun parseStreet(raw: String): Query? {
        // Início do logradouro: primeira palavra que é tipo de rua ("Av.", "R.", "Rua", "Avenida"...) seguida de nome
        val tokens = Regex("""[^\s,()\-]+\.?|[,()\-]""").findAll(raw).map { it.value }.toList()
        var start = -1
        for ((i, t) in tokens.withIndex()) {
            val key = norm(t.trimEnd('.'))
            if (key !in streetTypes) continue
            if (key.length <= 2 && !t.endsWith(".") && t.first().isLowerCase()) continue
            if (tokens.drop(i + 1).any { it.firstOrNull()?.isLetter() == true }) { start = i; break }
        }
        if (start < 0) return null
        val rest = tokens.drop(start + 1)
        // Número: primeiro token numérico ("2.051", "693", "77"); nome = palavras até ele (vírgulas do OCR ignoradas)
        val numIdx = rest.indexOfFirst { Regex("""^\d{1,2}\.\d{3}$|^\d{1,5}[A-Za-z]?$""").matches(it) }
        val nameTokens = (if (numIdx >= 0) rest.take(numIdx) else rest.takeWhile { it !in setOf(",", "(", "-") })
            .let { t -> if (numIdx >= 0) t.dropLastWhile { norm(it) in setOf("n", "no", "n o", "") || it == "," } else t }
        val name = nameTokens.filter { it !in setOf(",", "(", ")", "-") }.joinToString(" ") { t ->
            val k = norm(t.trimEnd('.'))
            wordAbbrev[k] ?: t.trimEnd('.')
        }.trim()
        if (norm(name).replace(" ", "").length < 3) return null
        val number = if (numIdx >= 0) rest[numIdx].replace(".", "").takeWhile { it.isDigit() }.toIntOrNull() else null
        val type = streetTypes.getValue(norm(tokens[start].trimEnd('.')))
        // Cidade: só depois do nome da rua ("Avenida São Paulo 379 (Vila Itapegica)" não é a cidade de São Paulo)
        val after = norm(rest.drop(if (numIdx >= 0) numIdx + 1 else nameTokens.size).joinToString(" "))
        val city = cities.firstOrNull { c -> Regex("\\b${Regex.escape(norm(c))}\\b").containsMatchIn(after) }
        return Query("$type $name", number, city)
    }

    /** "até 1085/1086", "de 1087/1088 a 2410/2411", "de 2412 a 3296 - lado par", "de 3298 ao fim - lado par", "3272". */
    fun complementMatches(complement: String, n: Int): Boolean? {
        val c = norm(complement)
        if (c.isBlank()) return null // sem faixa: vale a rua toda
        val par = when {
            "lado par" in c -> true
            "lado impar" in c -> false
            else -> null
        }
        if (par != null && (n % 2 == 0) != par) return false
        Regex("""^ate (\d+)(?: (\d+))?""").find(c)?.let { m ->
            val lim = maxOf(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0)
            return n <= lim
        }
        Regex("""^de (\d+)(?: (\d+))? a (\d+)(?: (\d+))?""").find(c)?.let { m ->
            val lo = m.groupValues[1].toInt()
            val hi = maxOf(m.groupValues[3].toInt(), m.groupValues[4].toIntOrNull() ?: 0)
            return n in lo..hi
        }
        Regex("""^de (\d+)(?: (\d+))? ao fim""").find(c)?.let { m -> return n >= m.groupValues[1].toInt() }
        Regex("""^(\d+)$""").find(c)?.let { m -> return n == m.groupValues[1].toInt() } // grande usuário (um número só)
        if (par != null) return true // "lado par" sem números
        return null
    }

    private val typeWords = setOf("rua", "avenida", "alameda", "travessa", "estrada", "praca", "rodovia", "viela", "largo",
        "viaduto", "passagem")

    /** Mesmo logradouro: mesmo tipo (Rua ≠ Avenida: "Rua Guarulhos" não é a "Avenida Guarulhos") e mesmo nome. */
    fun sameStreet(a: String, b: String): Boolean {
        val x = norm(a).split(" "); val y = norm(b).split(" ")
        val tx = x.firstOrNull()?.takeIf { it in typeWords }; val ty = y.firstOrNull()?.takeIf { it in typeWords }
        if (tx != null && ty != null && tx != ty) return false
        return (if (tx != null) x.drop(1) else x) == (if (ty != null) y.drop(1) else y)
    }

    /**
     * Bairros possíveis para [q] entre [entries] da cidade: os do mesmo logradouro cuja faixa contém o número; sem número
     * (ou sem faixa que o contenha), todos os bairros do logradouro, exceto CEPs de um número só (grandes usuários).
     */
    fun bairros(q: Query, entries: List<Entry>): List<String> = matches(q, entries).map { it.bairro }.distinct()

    /** Os logradouros da base que valem para [q] (ver [bairros]). */
    fun matches(q: Query, entries: List<Entry>): List<Entry> {
        val same = entries.filter { sameStreet(it.street, q.street) && it.bairro.isNotBlank() }
        if (same.isEmpty()) return emptyList()
        val n = q.number
        if (n != null) {
            val hit = same.filter { complementMatches(it.complement, n) == true }
            val ranged = hit.filter { !Regex("""^\d+$""").matches(norm(it.complement)) }
            val pick = ranged.ifEmpty { hit }
            if (pick.isNotEmpty()) return pick
            val open = same.filter { complementMatches(it.complement, n) == null }
            if (open.isNotEmpty()) return open
        }
        return same.filter { !Regex("""^\d+$""").matches(norm(it.complement)) }.ifEmpty { same }
    }

    /**
     * Zona de São Paulo pelo CEP dos Correios: 01 Centro; 02 Norte; 03 e 080–084 Leste; 04 e 057–058 Sul (Vila Andrade,
     * Campo Limpo, Capão Redondo); 050–056 Oeste. Fora disso, null.
     */
    fun spZone(cep: String): String? {
        val p = cep.filter { it.isDigit() }.take(5).toIntOrNull() ?: return null
        return when (p) {
            in 1000..1999 -> "Centro"
            in 2000..2999 -> "Zona Norte"
            in 3000..3999, in 8000..8499 -> "Zona Leste"
            in 4000..4999, in 5700..5899 -> "Zona Sul"
            in 5000..5699 -> "Zona Oeste"
            else -> null
        }
    }

    /** "Jardim São Luís (Zona Norte)" → "Jardim São Luís" (a zona vai depois, pelo CEP). */
    fun withoutZone(b: String) = b.replace(Regex("""\s*\((?:zona\s+\w+|centro)\)\s*$""", RegexOption.IGNORE_CASE), "").trim()

    /** O bairro dos Correios já aparece no endereço da plataforma? ("Jd Tranquilidade" ≈ "Jardim Tranqüilidade"). */
    fun shownByPlatform(address: String, bairro: String): Boolean {
        fun expand(s: String) = norm(s).split(" ").joinToString(" ") { w ->
            when (w) { "jd" -> "jardim"; "vl" -> "vila"; "pq" -> "parque"; "res" -> "residencial"; "cj" -> "conjunto"; else -> w }
        }
        return " ${expand(address)} ".contains(" ${expand(bairro)} ")
    }

    // ------------------------------------------------------------------ consulta (ViaCEP) + cache

    private val executor = Executors.newSingleThreadExecutor()
    private const val PREFS = "cep_cache"
    private const val TTL_MS = 120L * 24 * 3600_000L

    private fun cacheKey(city: String, street: String) = "${norm(city)}|${norm(street)}"

    private fun readCache(ctx: Context, city: String, street: String): List<Entry>? {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(cacheKey(city, street), null) ?: return null
        return try {
            val o = JSONObject(raw)
            if (System.currentTimeMillis() - o.optLong("at") > TTL_MS) null else entriesOf(o.getJSONArray("r"))
        } catch (_: Exception) { null }
    }

    private fun writeCache(ctx: Context, city: String, street: String, arr: JSONArray) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.all.size > 3000) p.edit().clear().apply()
        p.edit().putString(cacheKey(city, street), JSONObject().put("at", System.currentTimeMillis()).put("r", arr).toString()).apply()
    }

    internal fun entriesOf(arr: JSONArray): List<Entry> = (0 until arr.length()).mapNotNull { i ->
        arr.optJSONObject(i)?.let {
            Entry(it.optString("cep"), it.optString("logradouro"), it.optString("complemento"), it.optString("bairro"),
                it.optString("localidade"))
        }
    }

    internal fun fetch(city: String, street: String): JSONArray? {
        val q = street.split(" ").drop(1).joinToString(" ").ifBlank { street } // ViaCEP busca melhor sem o tipo
        val url = URL("https://viacep.com.br/ws/SP/${enc(city)}/${enc(q)}/json/")
        val c = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500; readTimeout = 2500
            setRequestProperty("User-Agent", "Amigao-Android")
        }
        return try {
            if (c.responseCode != 200) return null
            val body = c.inputStream.bufferedReader().use { it.readText() }.trim()
            if (!body.startsWith("[")) return JSONArray() else JSONArray(body)
        } catch (_: Exception) { null } finally { c.disconnect() }
    }

    /** Consulta pelo CEP: um logradouro (em lista, como na busca por rua); CEP inexistente → lista vazia. */
    internal fun fetchCep(cep: String): JSONArray? {
        val c = (URL("https://viacep.com.br/ws/$cep/json/").openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500; readTimeout = 2500
            setRequestProperty("User-Agent", "Amigao-Android")
        }
        return try {
            if (c.responseCode != 200) return null
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            if (o.optBoolean("erro", false)) JSONArray() else JSONArray().put(o)
        } catch (_: Exception) { null } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Bairros dos Correios achados e a cidade da base onde foram achados. */
    data class Found(val bairros: List<String>, val city: String, val ceps: List<String> = emptyList()) {
        /** Zona de São Paulo, quando todos os CEPs achados caem na mesma. */
        val zone: String? get() = if (city != "São Paulo") null else ceps.mapNotNull { spZone(it) }.distinct().singleOrNull()
    }

    /**
     * Cidades a consultar: a dita no endereço; senão Guarulhos e — só com nome de 2 palavras ou mais — São Paulo
     * ("Rua Benedito", cortado pelo OCR, achava uma rua de mesmo nome em São Paulo).
     */
    fun citiesFor(q: Query): List<String> = q.city?.let { listOf(it) }
        ?: (listOf("Guarulhos") + if (norm(q.street).split(" ").drop(1).size >= 2) listOf("São Paulo") else emptyList())

    /**
     * Resolve [q] com [entriesFor] (cidade → logradouros; null = sem resposta). null = faltou resposta de alguma cidade.
     * Se o bairro achado não é o que a plataforma mostrou ([address]), tenta a outra cidade (Guarulhos ↔ São Paulo): a
     * Uber chegou a pôr "Av. Cabuçu, 232, Vila Galvão, São Paulo" (Vila Galvão é Guarulhos) — lá o bairro dela bate.
     */
    fun resolve(q: Query, address: String? = null, entriesFor: (String) -> List<Entry>?): Found? {
        val tried = citiesFor(q)
        var found: Found? = null
        for (city in tried) {
            val entries = entriesFor(city) ?: return null
            val m = matches(q, entries)
            if (m.isNotEmpty()) { found = Found(m.map { it.bairro }.distinct(), city, m.map { it.cep }); break }
        }
        // (sem exigir nome longo: só vale se o bairro da plataforma existir mesmo nessa rua da outra cidade)
        if (address != null && found != null && found.bairros.none { shownByPlatform(address, it) }) {
            for (city in listOf("Guarulhos", "São Paulo").filter { it !in tried }) {
                val alt = matches(q, entriesFor(city) ?: continue).filter { shownByPlatform(address, it.bairro) }
                if (alt.isNotEmpty()) return Found(alt.map { it.bairro }.distinct(), city, alt.map { it.cep })
            }
        }
        return found ?: Found(emptyList(), "")
    }

    /** Bairros dos Correios para o endereço, consultando a base pela internet quando não está guardado. Bloqueia. */
    fun lookup(ctx: Context, address: String?): Found {
        val q = parse(address) ?: return Found(emptyList(), "")
        q.cep?.let { cep ->
            val e = (readCache(ctx, "cep", cep) ?: fetchCep(cep)?.also { writeCache(ctx, "cep", cep, it) }?.let { entriesOf(it) })
                ?.firstOrNull { it.bairro.isNotBlank() }
            if (e != null) return Found(listOf(e.bairro), e.city, listOf(e.cep))
        }
        if (q.street.isEmpty()) return Found(emptyList(), "")
        return resolve(q, address) { city ->
            readCache(ctx, city, q.street) ?: fetch(city, q.street)?.also { writeCache(ctx, city, q.street, it) }?.let { entriesOf(it) }
        } ?: Found(emptyList(), "")
    }

    /** Só o que já está guardado no aparelho (sem internet); null = precisa consultar. */
    fun cached(ctx: Context, address: String?): Found? {
        val q = parse(address) ?: return Found(emptyList(), "")
        q.cep?.let { cep ->
            val e = readCache(ctx, "cep", cep) ?: return null
            e.firstOrNull { it.bairro.isNotBlank() }?.let { return Found(listOf(it.bairro), it.city, listOf(it.cep)) }
        }
        if (q.street.isEmpty()) return Found(emptyList(), "")
        return resolve(q, address) { city -> readCache(ctx, city, q.street) }
    }

    /**
     * Texto do topo da tarja: "📮 Emb. Jardim Paraíso ⚠  •  Dest. Bananal" (⚠ = a plataforma mostrou outro bairro;
     * São Paulo com a zona: "– Zona Norte, SP"). Mais de 2 bairros possíveis (rua de nome comum sem número) não diz nada.
     */
    fun label(pickupAddr: String?, pickup: Found?, dropAddr: String?, drop: Found?): String? {
        fun part(tag: String, addr: String?, f: Found?): String? {
            val t = text(addr, f) ?: return null
            return "$tag $t${if (differs(addr, f)) " ⚠" else ""}"
        }
        val parts = listOfNotNull(part("Emb.", pickupAddr, pickup), part("Dest.", dropAddr, drop))
        return if (parts.isEmpty()) null else "📮 " + parts.joinToString("  •  ")
    }

    /**
     * "Jardim Paraíso", "A ou B", "Parada Inglesa – Zona Norte, SP" (São Paulo: zona pelo CEP), "Centro (Arujá)";
     * null sem resposta útil (nada ou mais de 2 bairros).
     */
    fun text(addr: String?, f: Found?): String? {
        val b = f?.bairros?.map { withoutZone(it) }?.distinct() ?: return null
        if (b.isEmpty() || b.size > 2 || addr == null) return null
        val suffix = when {
            f.city.isEmpty() || f.city == "Guarulhos" -> ""
            f.city == "São Paulo" -> f.zone?.let { " – $it, SP" } ?: " (SP)"
            else -> " (${f.city})"
        }
        return b.joinToString(" ou ") + suffix
    }

    /** A plataforma mostrou outro bairro (nenhum dos bairros dos Correios aparece no endereço dela). */
    fun differs(addr: String?, f: Found?): Boolean =
        text(addr, f) != null && f!!.bairros.none { shownByPlatform(addr!!, withoutZone(it)) }

    /**
     * Card do histórico: consulta (fila própria, não segura o serviço) e grava no card da oferta o bairro dos Correios do
     * embarque e do destino ([Store.setCorreiosBairros]).
     */
    fun saveToCard(ctx: Context, store: Store, source: String, pickupAddr: String?, dropAddr: String?,
                   onRisk: (List<RiskLearn.Plan>) -> Unit = {}, onSaved: (String) -> Unit = {}) {
        if (pickupAddr.isNullOrBlank() && dropAddr.isNullOrBlank()) return
        executor.execute {
            try {
                val p = lookup(ctx, pickupAddr)
                val d = lookup(ctx, dropAddr)
                // Rua fora do mapa de risco num bairro do mapa: entra no mapa e a tarja já fica roxa ([RiskLearn])
                try {
                    val learned = store.riskFromLookup(pickupAddr, p, dropAddr, d)
                    if (learned.isNotEmpty()) onRisk(learned)
                } catch (_: Exception) {}
                val pt = text(pickupAddr, p)
                val dt = text(dropAddr, d)
                if (pt == null && dt == null) return@execute
                if (store.setCorreiosBairros(source, pickupAddr, dropAddr, pt, differs(pickupAddr, p), dt, differs(dropAddr, d),
                        System.currentTimeMillis())) {
                    onSaved(listOfNotNull(pt?.let { "embarque $it" }, dt?.let { "destino $it" }).joinToString(", "))
                }
            } catch (_: Exception) {}
        }
    }

    /** Consulta em segundo plano e entrega o texto do topo da tarja em [done] (fora da main thread). */
    fun resolveAsync(ctx: Context, pickupAddr: String?, dropAddr: String?, done: (String?) -> Unit) {
        executor.execute {
            val r = try {
                label(pickupAddr, lookup(ctx, pickupAddr), dropAddr, lookup(ctx, dropAddr))
            } catch (_: Exception) { null }
            done(r)
        }
    }
}
