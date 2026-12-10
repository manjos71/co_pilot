package ai.gcodeflow

/**
 * Campos da tarja personalizada. A ordem escolhida pelo usuário é a ordem na tarja: o 1º campo de valor é o destaque
 * (caixa grande), o 2º fica ao lado dele e os demais vão em linhas de 3. "nota" não é caixa: vai no cabeçalho
 * (★ 4,91 • 250 viagens).
 */
object OverlayFields {
    /** Tarja personalizada pronta, mas DESLIGADA por ora (decisão do motorista, 08/12): só a clássica aparece. */
    const val CUSTOM_ENABLED = false

    const val CLASSIC = "classica"
    const val CUSTOM = "personalizada"

    /** Chave → título da caixa (o mesmo do Flutter). */
    val ALL = linkedMapOf(
        "nota" to "NOTA DO PASSAGEIRO",
        "hora" to "GANHO POR HORA",
        "km" to "GANHO POR KM",
        "distancia" to "DISTÂNCIA TOTAL",
        "tempo" to "TEMPO DA VIAGEM",
        "valor" to "VALOR DA CORRIDA",
        "embarque" to "EMBARQUE",
        "custo" to "CUSTO DA CORRIDA",
        "lucro" to "LUCRO DA CORRIDA",
    )

    const val DEFAULT = "nota,hora,km,distancia,tempo,valor"

    fun style(v: String?): String = if (v == CUSTOM) CUSTOM else CLASSIC

    /** Campos válidos, sem repetição, na ordem dada; vazio/inválido → padrão. */
    fun parse(csv: String?): List<String> {
        val list = (csv ?: "").split(',').map { it.trim().lowercase() }.filter { it in ALL }.distinct()
        return list.ifEmpty { DEFAULT.split(',') }
    }

    fun normalize(csv: String?): String = parse(csv).joinToString(",")

    /** Nº de corridas do passageiro para a tarja: "438 corridas", "+999 corridas", "1 corrida", "passageiro novo". */
    fun tripsLabel(trips: Int?, plus: Boolean): String? = when {
        trips == null -> null
        trips == 0 && !plus -> "passageiro novo"
        else -> "${if (plus) "+" else ""}$trips ${if (trips == 1 && !plus) "corrida" else "corridas"}"
    }

    /** Nº de corridas curto, para a caixa da nota da notificação: "438", "+999", "novo". */
    fun tripsShort(trips: Int?, plus: Boolean): String? = when {
        trips == null -> null
        trips == 0 && !plus -> "novo"
        else -> "${if (plus) "+" else ""}$trips"
    }

    /** Linhas de caixas: [destaque, 2º] e depois de 3 em 3 (sem a nota, que vai no cabeçalho). */
    fun rows(fields: List<String>): List<List<String>> {
        val boxes = fields.filter { it != "nota" }
        if (boxes.isEmpty()) return emptyList()
        val out = mutableListOf(boxes.take(2))
        out += boxes.drop(2).chunked(3)
        return out
    }
}
