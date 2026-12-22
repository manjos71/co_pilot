package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Correção autorizada de 21/12 ("pode corrigir o que for necessário no histórico"): endereços da 99 trocados por nomes de rua
 * que o mapa escreve na tela, a Completa de 20/12 contada também no dia 21, duas distâncias e um valor ajustado. Cada campo só
 * muda se ainda tiver o valor errado: o que o motorista já acertou fica. Pura, para teste ([Store.fixHistory2112] grava).
 */
object HistoryFix2112 {
    /** [to] null: não sobrou prova do endereço certo — o card passa a dizer "Endereço não lido". */
    private class Addr(val time: Long, val leg: String, val from: String, val to: String?)

    private val addresses = listOf(
        // Conferidos com as leituras repetidas do registro, a oferta, a tela de detalhes e a lista da 99
        Addr(1797849328027L, "pickup", "Rua Teresa Caseiro, 126, Jardim, Ema", "Rua Teresa Caseiro, 126, Jardim Ema, Guarulhos - SP"),
        Addr(1797849328027L, "dropoff", "R. Lud9 9", "Avenida Benjamin Harris Hunnicutt, 1111, Vila Rio de Janeiro, Guarulhos - SP"),
        Addr(1797849977973L, "pickup", "Avenida Benjamin Harris, Hunicutt, 1750, Jardim Adriana", "Avenida Benjamin Harris Hunicutt, 1750, Jardim Adriana, Guarulhos - SP"),
        Addr(1797849977973L, "dropoff", "Rua Pais de Linhares, 135, Jardim", "Rua Pais de Linhares, 135, Jardim Maringa, São Paulo - SP"),
        Addr(1797852667174L, "pickup", "Rua Augusto de Mendonça, 242, Vila", "Rua Augusto de Mendonça, 242, Vila Dalila, São Paulo - SP"),
        Addr(1797852667174L, "dropoff", "Rua José Maria Ferreira Santos, 88", "Rua José Maria Ferreira Santos, 88, Jardim Nove de Julho, São Paulo - SP"),
        Addr(1797854655596L, "pickup", "Rua São José do Divino, 69, Jardim Tiete", "Rua São José do Divino, 69, Jardim Tiete, São Paulo - SP"),
        Addr(1797854655596L, "dropoff", "R. São Manoel 3", "Avenida Cláudio Augusto Fernandes, 448, Cidade São Mateus, São Paulo - SP"),
        Addr(1797855331064L, "pickup", "Rua Alto Jardim, 901, Fazenda da Juta", "Rua Alto Jardim, 901, Fazenda da Juta, São Paulo - SP"),
        Addr(1797855331064L, "dropoff", "AV. Aricandtva 9", "Shopping Aricanduva, Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP"),
        Addr(1797857736897L, "pickup", "Rua Júlio Pariaot, 823, Vila Antonieta", "Rua Júlio Parigot, 823, Vila Antonieta, São Paulo - SP"),
        Addr(1797857736897L, "dropoff", "Rua Júlio Parigot, 823, Vila, Antonieta", "Rua Júlio Parigot, 823, Vila Antonieta, São Paulo - SP"),
        Addr(1797859026558L, "pickup", "Rua Rochedo de Minas, 343, Jardim", "Rua Jonas Ranter, 129, Conjunto Hab. Barreira Grande, São Paulo - SP"),
        Addr(1797859026558L, "dropoff", "R. Neomuceno 0", "Rua Rochedo de Minas, 343, Jardim Sao Gabriel, São Paulo - SP"),
        Addr(1797859656538L, "pickup", "Rua Mar de Rosas, 76, Conjuntotrela", "Rua Mar de Rosas, 76, Conjunto Promorar Sapopemba, São Paulo - SP"),
        Addr(1797859656538L, "dropoff", "Estrada das Furnas, 350..", "Estrada das Furnas, 350, Jardim Bananal, Guarulhos - SP"),
        Addr(1797863727344L, "pickup", "Rua Granito, 337., Vila União", "Rua Granito, 337, Vila União, Guarulhos - SP"),
        Addr(1797863727344L, "dropoff", "R. Adolfo Noromai 3 100", "UPA Paraiso Guarulhos, Avenida Silvestre Pires de Freitas, Jardim Paraiso, Guarulhos - SP"),
        Addr(1797873692180L, "dropoff", "R. Bele s.! 67", "EPG Pedrinho e Narizinho, Rua Águas Vermelhas, 03, Jardim Bela Vista, Guarulhos - SP"),
        Addr(1797787083878L, "pickup", "Rua Michele, 13, Vila Bremen", "Rua Dr. José Waldir Carrara, 209, Jardim Palmira, Guarulhos - SP"),
        Addr(1797787083878L, "dropoff", "R. Benedicta de Almeida Fraco 7", "Rua Michele, 13, Vila Bremen, Guarulhos - SP"),
        Addr(1797788048800L, "pickup", "Rua Dourado, 236 Rua Dourado, 236", "Rua Dourado, 236, Vila Operária, Guarulhos - SP"),
        Addr(1797788048800L, "dropoff", "EE Pedro Roberto Vaghi, Rua, Falcão Dourado, 77 - Parque C..", "EE Pedro Roberto Vaghi, Rua Falcão Dourado, 77, Parque Continental IV, Guarulhos - SP"),
        Addr(1797594534369L, "dropoff", "-ir SAN Rua Anton Philips, 375, .", "Rua Anton Philips, 375"),
        // Sem prova do endereço certo
        Addr(1797599074729L, "dropoff", "R. Papiro do -y. 0", null),
        Addr(1797604706287L, "dropoff", "AV. Dr. 4", null),
        Addr(1797610322051L, "dropoff", "Rua Conselheiro Moreir... 9", null),
        Addr(1797692762844L, "dropoff", "R. Porto Amazonas o 50,1! 100", null),
        Addr(1797693517271L, "pickup", "R. Benj min José 1", null),
        Addr(1797727642095L, "pickup", "R. Ibiraúo 59.il 491", null),
        Addr(1797730369038L, "dropoff", "R. Carlởs 9", null),
        Addr(1797732864275L, "dropoff", "R. Cantarricos O 5e.l 92", null),
        Addr(1797782811749L, "dropoff", "Av. Ma 4", null),
        // O destino era o próprio embarque, lido de novo no topo da navegação
        Addr(1797780935319L, "dropoff", "Rua Armazém, 328. Vila Sa hos|", null),
    )

    /** Distâncias que a navegação da 99 mostrou no começo de cada trecho ("7 min 2,3 km", "11 min 4,1 km"): (de, para). */
    private class Km(val time: Long, val key: String, val from: Double, val to: Double)

    private val distances = listOf(
        Km(1797859026558L, "pickupKm", 0.0, 2.3), Km(1797859026558L, "tripKm", 0.0, 1.6),
        Km(1797863727344L, "pickupKm", 0.0, 0.87), Km(1797863727344L, "tripKm", 31.0, 4.1),
    )

    private const val COMPLETA = 1797788858872L
    /** Card de recompensas do dia 21 criado às 09:15 com a hora 12:00 (o motorista o excluiu às 13:39). */
    private const val REWARDS = 1797865200000L
    private const val PAID = 51.42
    private const val FAKE_STOP = "T0:04 Never Gonr AV."

    /** [recalc]: cards em que valor ou distância mudaram (R$/km, R$/h e cor são refeitos por quem chama). */
    class Result(val changed: Set<Long>, val recalc: List<JSONObject>, val deleted: List<Long>, val log: List<String>, val before: JSONArray) {
        val isEmpty get() = changed.isEmpty() && deleted.isEmpty()
    }

    /** [gone]: horas dos cards que o motorista excluiu. */
    fun apply(arr: JSONArray, gone: Set<Long> = emptySet(), newBonus: (Long, Double, String) -> JSONObject): Result {
        val byTime = HashMap<Long, JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { byTime[it.optLong("time")] = it }
        val before = LinkedHashMap<Long, String>()
        val changed = LinkedHashSet<Long>()
        val recalc = LinkedHashSet<JSONObject>()
        val deleted = ArrayList<Long>()
        val log = ArrayList<String>()
        fun touch(o: JSONObject) { val t = o.optLong("time"); if (t !in before) before[t] = o.toString(); changed += t }
        fun name(o: JSONObject) = "${Store.formatDateTime(o.optLong("time")).substringBeforeLast(':')} R$ ${"%.2f".format(o.optDouble("price", 0.0))}"

        for (a in addresses) {
            val o = byTime[a.time] ?: continue
            val key = a.leg + "Address"
            if (CardAddress.str(o, key) != a.from) continue
            touch(o)
            o.remove(key + "Confirmed"); o.remove(key + "Via"); o.remove(key + "Raw")
            if (a.to != null) o.put(key, a.to) else o.put(key, JSONObject.NULL).put(key + "Raw", a.from)
            log += "${name(o)} ${if (a.leg == "pickup") "embarque" else "destino"}: \"${a.from}\" → ${a.to ?: "endereço não lido"}"
        }
        for (k in distances) {
            val o = byTime[k.time] ?: continue
            if (abs(o.optDouble(k.key, 0.0) - k.from) > 0.005) continue
            touch(o)
            o.put(k.key, k.to)
            recalc += o
            log += "${name(o)} ${if (k.key == "pickupKm") "ida" else "viagem"}: ${k.from} → ${k.to} km (navegação da 99)"
        }
        // Rótulo do mapa que virou a parada das 09:59: a vaga da parada fica, sem endereço
        byTime[1797857736897L]?.let { o ->
            if (o.optJSONArray("stopAddresses")?.optString(0) == FAKE_STOP) {
                touch(o)
                o.put("stopAddresses", JSONObject.NULL)
                log += "${name(o)} parada: \"$FAKE_STOP\" → sem endereço"
            }
            // Oferta de R$ 9,60; a 99 pagou R$ 12,00 (compensação da espera): o valor inicial fica riscado
            if (abs(o.optDouble("price", 0.0) - 12.0) < 0.005 && o.optDouble("listedPrice", 0.0) <= 0.0) {
                touch(o)
                Store.setAdjustedPrice(o, 9.6, 12.0)
                recalc += o
                log += "${name(o)}: valor inicial de R$ 9,60 riscado"
            }
        }
        bonus(arr, byTime, gone, newBonus, ::touch, deleted, before, log)
        // Os outros cards que o app leu: vírgulas da quebra de linha e pedaços de tela no lugar do endereço
        var tidied = 0
        var refused = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("manual", false) || o.optBoolean("edited", false) || o.optString("entryType", "offer") != "offer") continue
            for (key in listOf("pickupAddress", "dropoffAddress")) {
                val cur = CardAddress.str(o, key) ?: continue
                if (o.has(key + "Via")) continue
                val source = o.optString("source")
                val r = CardAddress.forCard(source, cur)
                if (CardAddress.isMapLabel(o, key) || r.text == null) {
                    touch(o)
                    o.put(key, JSONObject.NULL).put(key + "Raw", r.rejected ?: cur)
                    o.remove(key + "Confirmed")
                    refused++
                    if (o.optBoolean("accepted", false)) log += "${name(o)} ${if (key == "pickupAddress") "embarque" else "destino"}: \"$cur\" → endereço não lido"
                } else if (r.text != cur) {
                    touch(o)
                    o.put(key, r.text)
                    tidied++
                }
            }
        }
        if (tidied + refused > 0) log += "outros cards: $tidied endereço(s) sem as vírgulas da quebra de linha, $refused que não era(m) endereço"
        return Result(changed, recalc.toList(), deleted, log, JSONArray().apply { before.values.forEach { put(JSONObject(it)) } })
    }

    /** Completa de 20/12: conta só no dia em que foi conquistada, com o valor que a 99 pagou no dia seguinte. */
    private fun bonus(arr: JSONArray, byTime: Map<Long, JSONObject>, gone: Set<Long>, newBonus: (Long, Double, String) -> JSONObject,
                      touch: (JSONObject) -> Unit, deleted: MutableList<Long>, before: MutableMap<Long, String>, log: MutableList<String>) {
        val paidDay = Campaign99.startOfDay(REWARDS)
        val rewards = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull {
            it.optBoolean("autoRewards", false) && it.optString("source") == "99" && Campaign99.startOfDay(it.optLong("time")) == paidDay
        }
        // Editada pelo motorista: fica como ele deixou. Já excluída por ele: falta só o valor pago no card de 20/12
        if (rewards?.optBoolean("edited", false) == true || (rewards == null && REWARDS !in gone)) return
        val value = rewards?.optDouble("price", 0.0) ?: PAID
        if (value < PAID - 0.005) return
        val card = byTime[COMPLETA] ?: (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull {
            it.optString("entryType") == "bonus" && it.has("campaign99Completa") && Campaign99.dayOf(it.optLong("time")) == Campaign99.dayOf(COMPLETA)
        }
        if (card != null) {
            touch(card)
            val was = card.optDouble("price", 0.0)
            Campaign99.markPaid(card, PAID, paidDay)
            log += "bônus da Completa de 20/12: R$ ${"%.2f".format(was)} → R$ ${"%.2f".format(card.optDouble("price"))} (o que a 99 pagou)"
        } else if (rewards != null) {
            val c = newBonus(COMPLETA + 1, PAID, "Campanha 99 · Completa de 20/12 (paga pela 99 em 21/12)")
            Campaign99.markPaid(c, PAID, paidDay)
            var at = arr.length()
            for (i in 0 until arr.length()) if ((arr.optJSONObject(i)?.optLong("time") ?: 0L) < COMPLETA + 1) { at = i; break }
            for (i in arr.length() downTo at + 1) arr.put(i, arr.get(i - 1))
            arr.put(at, c)
            touch(c)
            log += "bônus da Completa de 20/12 recriado: R$ ${"%.2f".format(PAID)}"
        }
        if (rewards == null) return
        if (value <= PAID + 0.005) {
            before.getOrPut(rewards.optLong("time")) { rewards.toString() }
            deleted += rewards.optLong("time")
            log += "recompensa de 21/12 (R$ ${"%.2f".format(value)}) excluída: era a Completa de 20/12"
        } else {
            touch(rewards)
            rewards.put("price", Math.round((value - PAID) * 100) / 100.0)
            log += "recompensa de 21/12: R$ ${"%.2f".format(value)} → R$ ${"%.2f".format(rewards.optDouble("price"))} (sem a Completa de 20/12)"
        }
    }
}
