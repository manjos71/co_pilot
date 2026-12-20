package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Áreas de risco que aprendem. O mapa só dispara pela RUA (as regras), e a IA que alimenta o mapa deixa ruas de fora
 * (15/12: ruas do Parque Casa de Pedra, Vila Nova Galvão, Vila Nilo e Jova Rural não deram tarja roxa, embora esses bairros
 * estejam no mapa Zona Norte). Regra do motorista: se a rua da oferta NÃO consta no mapa, o bairro corrigido pelos Correios
 * é um bairro do mapa e o município confere, a tarja desta oferta já fica roxa e a rua vira PENDENTE de aprovação; só entra
 * no mapa quando o motorista aprova (pendente fora do mapa; recusada não volta a ser sugerida).
 *
 * Tudo aqui é puro (sem Android), para teste.
 */
object RiskLearn {

    /** Rua a incluir: mapa de destino, regra nova e o bairro dos Correios que a justifica. */
    data class Plan(val mapIndex: Int, val mapName: String, val rule: JSONObject, val bairro: String, val mapId: String = "",
                    val example: String = "") {
        /** Como a regra aparece na tarja e no histórico ("Rua Flor de Ouro & São Paulo"). */
        val description: String get() = rule.optString("street") + " & " + rule.optString("city")

        /** Chave da pendência: a mesma rua no mesmo município é uma só. */
        val id: String get() = idOf(rule.optString("street"), rule.optString("city"))
    }

    fun idOf(street: String, city: String) = CepBairro.norm(street) + "|" + CepBairro.norm(city)

    private fun key(s: String) = CepBairro.norm(CepBairro.withoutZone(s))

    /**
     * Cidade do mapa: a das suas regras (a mais frequente). Mapa sem regras não tem cidade conhecida: não aprende, para
     * não pôr uma rua de outro município.
     */
    private fun mapCity(rules: JSONArray): String? {
        val count = HashMap<String, Int>()
        for (i in 0 until rules.length()) {
            val c = rules.optJSONObject(i)?.optString("city", "")?.trim().orEmpty()
            if (c.isNotEmpty()) count.merge(CepBairro.norm(c), 1, Int::plus)
        }
        return count.maxByOrNull { it.value }?.key
    }

    private fun hasStreet(rules: JSONArray, street: String): Boolean = (0 until rules.length()).any {
        val s = rules.optJSONObject(it)?.optString("street", "").orEmpty()
        s.isNotBlank() && CepBairro.sameStreet(s, street)
    }

    /**
     * A rua [street] do município [city] já está em ALGUM mapa (aprovada ou ignorada, ligado ou não)? Então não é sugerida
     * de novo para mapa nenhum (17/12: a Rua João Gomes, ignorada no mapa Morros em 16/12, voltou como pendente do mapa
     * Cabuçu, que também tem o Jardim Adriana na lista de bairros). Regra sem município vale para qualquer um.
     */
    fun inAnyMap(maps: JSONArray, street: String, city: String): Boolean {
        val c = CepBairro.norm(city)
        for (i in 0 until maps.length()) {
            val rules = maps.optJSONObject(i)?.optJSONArray("rules") ?: continue
            for (j in 0 until rules.length()) {
                val r = rules.optJSONObject(j) ?: continue
                val s = r.optString("street", "")
                if (s.isBlank() || !CepBairro.sameStreet(s, street)) continue
                val rc = r.optString("city", "").trim()
                if (rc.isEmpty() || rc == "null" || CepBairro.norm(rc) == c) return true
            }
        }
        return false
    }

    fun inAnyMap(mapsJson: String?, street: String, city: String): Boolean {
        val maps = try { JSONArray(mapsJson ?: return false) } catch (_: Exception) { return false }
        return inAnyMap(maps, street, city)
    }

    /**
     * A rua de [address], com o bairro dos Correios em [found], entra em algum mapa? Retorna o plano ou null. Condições
     * (todas): a rua é um logradouro de verdade (os Correios a acharam); está ausente do mapa; TODOS os bairros que os
     * Correios dão a ela são bairros reais do mapa (nome de cidade e bairro sem nome não valem); o município dos Correios é
     * o das regras do mapa; o mapa está ligado. Rua com número delimitado no mapa ("nº > 500") é rua que consta: não entra
     * de novo.
     */
    fun plan(mapsJson: String?, address: String?, found: CepBairro.Found?): Plan? {
        if (found == null || found.bairros.isEmpty() || found.city.isBlank()) return null
        val q = CepBairro.parse(address) ?: return null
        if (q.street.isBlank()) return null
        val maps = try { JSONArray(mapsJson ?: return null) } catch (_: Exception) { return null }
        val city = CepBairro.norm(found.city)
        // Já está num mapa (mesmo outro, mesmo ignorada): o motorista já decidiu essa rua
        if (inAnyMap(maps, q.street, found.city)) return null
        val bairros = found.bairros.map { key(it) }.filter { it.length >= 3 }.distinct()
        if (bairros.isEmpty() || bairros.size != found.bairros.map { key(it) }.distinct().size) return null
        for (i in 0 until maps.length()) {
            val m = maps.optJSONObject(i) ?: continue
            if (!m.optBoolean("enabled", true)) continue
            val rules = m.optJSONArray("rules") ?: continue
            if (mapCity(rules) != city) continue
            val hoods = m.optJSONArray("neighborhoods")?.let { a -> (0 until a.length()).map { key(a.optString(it)) } }
                ?.filter { it.length >= 3 && it != city }?.toSet().orEmpty()
            if (hoods.isEmpty() || !hoods.containsAll(bairros)) continue
            if (hasStreet(rules, q.street)) return null // consta no mapa (mesmo com número delimitado): não é caso de aprender
            val rule = JSONObject().put("street", q.street).put("city", found.city).put("operator", JSONObject.NULL)
                .put("number", JSONObject.NULL).put("matchType", "contains")
                .put("neighborhood", CepBairro.withoutZone(found.bairros.first())).put("auto", true)
            return Plan(i, m.optString("name", "Mapa"), rule, CepBairro.withoutZone(found.bairros.first()),
                m.optString("id", ""), address?.trim().orEmpty())
        }
        return null
    }

    /**
     * Soma a regra do [plan] ao mapa (também em "addresses", como o editor grava) e marca a edição ([now]) para a
     * sincronização levar ao outro aparelho. Retorna o novo JSON dos mapas.
     */
    fun apply(mapsJson: String, plan: Plan, now: Long): String {
        val maps = JSONArray(mapsJson)
        val m = maps.getJSONObject(plan.mapIndex)
        val rules = m.optJSONArray("rules") ?: JSONArray().also { m.put("rules", it) }
        rules.put(JSONObject(plan.rule.toString()).put("autoAt", now))
        val storage = m.optJSONArray("addresses") ?: JSONArray().also { m.put("addresses", it) }
        storage.put(plan.description)
        m.put("updatedAt", now)
        return maps.toString()
    }

    /** O mapa [mapId] (ou, sem id, o de nome [mapName]) já tem a rua [street]? */
    fun inMap(mapsJson: String?, mapId: String, mapName: String, street: String): Boolean {
        val maps = try { JSONArray(mapsJson ?: return false) } catch (_: Exception) { return false }
        for (i in 0 until maps.length()) {
            val m = maps.optJSONObject(i) ?: continue
            if (if (mapId.isNotEmpty()) m.optString("id") != mapId else m.optString("name") != mapName) continue
            return hasStreet(m.optJSONArray("rules") ?: return false, street)
        }
        return false
    }

    /** Posição do mapa pelo id (ou nome); -1 se não existe mais. */
    fun indexOf(mapsJson: String?, mapId: String, mapName: String): Int {
        val maps = try { JSONArray(mapsJson ?: return -1) } catch (_: Exception) { return -1 }
        return (0 until maps.length()).firstOrNull { i ->
            val m = maps.optJSONObject(i)
            m != null && (if (mapId.isNotEmpty()) m.optString("id") == mapId else m.optString("name") == mapName)
        } ?: -1
    }

    /**
     * Ruas que o embarque e o destino sugerem (cada uma com o seu [Found]), sem repetir a mesma rua. Não mexe no mapa: o
     * que vale ou não é decidido pelo motorista (pendências).
     */
    fun learn(mapsJson: String?, pickupAddr: String?, pickup: CepBairro.Found?, dropAddr: String?, drop: CepBairro.Found?): List<Plan> =
        listOf(pickupAddr to pickup, dropAddr to drop).mapNotNull { (addr, f) -> plan(mapsJson, addr, f) }.distinctBy { it.id }

    /**
     * Bairros e município a partir do texto que o app guarda no card ("Vila Nova Galvão – Zona Norte, SP", "Jardim Paraíso
     * ou Bananal", "Centro (Arujá)"). Sem resposta útil → null.
     */
    fun foundFromText(text: String?): CepBairro.Found? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        var city = "Guarulhos"
        var body = t
        Regex("""\s*[–-]\s*Zona\s+\w+,\s*SP$""", RegexOption.IGNORE_CASE).find(body)?.let { city = "São Paulo"; body = body.removeRange(it.range) }
        Regex("""\s*\(SP\)$""").find(body)?.let { city = "São Paulo"; body = body.removeRange(it.range) }
        Regex("""\s*\(([^)]+)\)$""").find(body)?.let { city = it.groupValues[1].trim(); body = body.removeRange(it.range) }
        val bairros = body.split(" ou ").map { it.trim() }.filter { it.isNotEmpty() }
        return if (bairros.isEmpty()) null else CepBairro.Found(bairros, city)
    }
}
