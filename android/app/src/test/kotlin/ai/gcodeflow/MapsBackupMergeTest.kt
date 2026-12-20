package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 20/12: o arquivo de mapas ("Compartilhar mapas" → "Restaurar mapas") chegava sem o contorno da origem a quem já tinha
 * recebido o mapa antes: aprovar ou ignorar uma rua sugerida deixava o mapa dele "mais novo" e o arquivo era descartado.
 */
class MapsBackupMergeTest {
    private fun pts(vararg p: Pair<Double, Double>) =
        JSONArray().apply { p.forEach { (lat, lng) -> put(JSONObject().put("lat", lat).put("lng", lng)) } }

    private val velho = pts(-23.41 to -46.50, -23.42 to -46.49, -23.43 to -46.51)
    private val novo = pts(-23.40 to -46.52, -23.44 to -46.48, -23.45 to -46.53, -23.39 to -46.50)

    private fun rua(street: String) = JSONObject().put("street", street).put("city", "Guarulhos")
        .put("operator", JSONObject.NULL).put("number", JSONObject.NULL).put("matchType", "contains")

    private fun mapa(contorno: JSONArray, vararg ruas: String, updatedAt: Long = 0L, contourAt: Long = 0L,
                     id: String = "map_1793909325911", name: String = "Cabuçu") =
        JSONObject().put("id", id).put("name", name).put("enabled", true)
            .put("polygonPoints", JSONArray(contorno.toString()))
            .put("rules", JSONArray().apply { ruas.forEach { put(rua(it)) } })
            .put("addresses", JSONArray().apply { ruas.forEach { put("$it & Guarulhos") } })
            .apply { if (updatedAt > 0L) put("updatedAt", updatedAt); if (contourAt > 0L) put("contourAt", contourAt) }

    private fun arr(vararg m: JSONObject) = JSONArray().apply { m.forEach { put(it) } }
    private fun primeiro(json: String) = JSONArray(json).getJSONObject(0)
    private fun ruas(m: JSONObject) = m.getJSONArray("rules").let { r -> (0 until r.length()).map { r.getJSONObject(it).getString("street") } }
    private fun contorno(m: JSONObject) = m.getJSONArray("polygonPoints").toString()

    @Test fun contornoDaOrigemChegaMesmoComRuaAprovadaDepois() {
        // Arquivo de versão antiga (sem data do contorno) e da nova: nos dois o contorno da origem vale
        for (fileContourAt in listOf(0L, 2_000L)) {
            val aqui = mapa(velho, "Rua Quarenta e Três", "Rua das Oliveiras", "Rua João Gomes", updatedAt = 3_000L)
            val arquivo = mapa(novo, "Rua Quarenta e Três", "Rua das Oliveiras", "Rua Sete",
                updatedAt = 2_000L, contourAt = fileContourAt)
            val (json, added, updated) = Store.mergeMapsBackup(arr(aqui).toString(), arr(arquivo), now = 9_000L)
            val m = primeiro(json)
            assertEquals(novo.toString(), contorno(m))
            // A rua aprovada aqui fica; a rua nova da origem entra
            assertEquals(listOf("Rua Quarenta e Três", "Rua das Oliveiras", "Rua João Gomes", "Rua Sete"), ruas(m))
            assertEquals(4, m.getJSONArray("addresses").length())
            assertEquals(9_000L, m.getLong("updatedAt")) // vai assim ao outro aparelho de quem recebeu
            assertEquals(0, added)
            assertEquals(1, updated)
        }
    }

    @Test fun contornoRedesenhadoAquiDepoisDoArquivoFica() {
        val aqui = mapa(velho, "Rua Quarenta e Três", updatedAt = 5_000L, contourAt = 5_000L)
        val arquivo = mapa(novo, "Rua Quarenta e Três", updatedAt = 4_000L, contourAt = 4_000L)
        val (json, _, updated) = Store.mergeMapsBackup(arr(aqui).toString(), arr(arquivo), now = 9_000L)
        assertEquals(velho.toString(), contorno(primeiro(json)))
        assertEquals(0, updated)
    }

    @Test fun arquivoSemContornoNaoApagaOContornoDaquiEMapaNovoChegaInteiro() {
        val aqui = mapa(velho, "Rua Quarenta e Três", updatedAt = 1_000L)
        val semContorno = mapa(JSONArray(), "Rua Quarenta e Três", updatedAt = 2_000L, contourAt = 2_000L)
        val taboao = mapa(novo, "Rua Sete", updatedAt = 1_500L, contourAt = 1_500L, id = "map_2", name = "Taboão")
        val (json, added, updated) = Store.mergeMapsBackup(arr(aqui).toString(), arr(semContorno, taboao), now = 9_000L)
        val out = JSONArray(json)
        assertEquals(velho.toString(), contorno(out.getJSONObject(0)))
        assertEquals(0, updated)
        assertEquals(1, added)
        val chegou = out.getJSONObject(1)
        assertEquals("Taboão", chegou.getString("name"))
        assertEquals(novo.toString(), contorno(chegou))
        assertEquals(listOf("Rua Sete"), ruas(chegou))
        assertEquals(1_500L, chegou.getLong("contourAt"))
    }

    @Test fun aMesmaRuaDosDoisLadosNaoDuplica() {
        val aqui = mapa(velho, "Rua Quarenta e Três", updatedAt = 3_000L)
        val arquivo = mapa(novo, "rua quarenta e tres", "Avenida Quarenta e Três", updatedAt = 2_000L)
        val m = primeiro(Store.mergeMapsBackup(arr(aqui).toString(), arr(arquivo), now = 9_000L).first)
        // Sem acento e em minúsculas é a mesma rua; "Avenida" é outro logradouro
        assertEquals(listOf("Rua Quarenta e Três", "Avenida Quarenta e Três"), ruas(m))
    }

    @Test fun restaurarODuasVezesNaoMudaNadaNaSegunda() {
        val aqui = mapa(velho, "Rua Quarenta e Três", updatedAt = 3_000L)
        val arquivo = arr(mapa(novo, "Rua Quarenta e Três", "Rua Sete", updatedAt = 2_000L))
        val (uma, _, u1) = Store.mergeMapsBackup(arr(aqui).toString(), arquivo, now = 9_000L)
        val (duas, a2, u2) = Store.mergeMapsBackup(uma, arquivo, now = 10_000L)
        assertEquals(1, u1)
        assertEquals(0, a2)
        assertEquals(0, u2)
        assertEquals(9_000L, primeiro(duas).getLong("updatedAt"))
        assertEquals(contorno(primeiro(uma)), contorno(primeiro(duas)))
        assertEquals(ruas(primeiro(uma)), ruas(primeiro(duas)))
    }

    /** Entre o celular e o tablet: contorno redesenhado num e rua aprovada no outro logo depois — as duas mudanças ficam. */
    @Test fun sincronizacaoGuardaOContornoNovoEARuaAprovada() {
        val celular = mapa(novo, "Rua Quarenta e Três", updatedAt = 2_000L, contourAt = 2_000L)
        val tablet = mapa(velho, "Rua Quarenta e Três", "Rua João Gomes", updatedAt = 3_000L)
        val noCelular = JSONObject().put("zoneMapsJson", arr(celular).toString())
        val noTablet = JSONObject().put("zoneMapsJson", arr(tablet).toString())
        Store.mergeSharedSettings(noCelular, JSONObject().put("zoneMapsJson", arr(tablet).toString()), incomingNewer = true)
        Store.mergeSharedSettings(noTablet, JSONObject().put("zoneMapsJson", arr(celular).toString()), incomingNewer = false)
        for (s in listOf(noCelular, noTablet)) { // os dois chegam ao mesmo mapa
            val m = primeiro(s.getString("zoneMapsJson"))
            assertEquals(novo.toString(), contorno(m))
            assertEquals(listOf("Rua Quarenta e Três", "Rua João Gomes"), ruas(m))
            assertEquals(3_000L, m.getLong("updatedAt"))
            assertEquals(2_000L, m.getLong("contourAt"))
        }
    }

    @Test fun sincronizacaoSemDataDeContornoContinuaComoAntes() {
        val celular = JSONObject().put("zoneMapsJson", arr(mapa(novo, "Rua Quarenta e Três", updatedAt = 2_000L)).toString())
        Store.mergeSharedSettings(celular,
            JSONObject().put("zoneMapsJson", arr(mapa(velho, "Rua Quarenta e Três", updatedAt = 3_000L)).toString()),
            incomingNewer = true)
        val m = primeiro(celular.getString("zoneMapsJson"))
        assertEquals(velho.toString(), contorno(m)) // o mapa editado por último vence inteiro
        assertFalse(m.has("contourAt"))
    }
}
