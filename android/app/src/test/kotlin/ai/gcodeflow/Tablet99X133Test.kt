package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Test

/** Leituras OCR reais da 99 no tablet SM-X133 (Galaxy Tab A11, tela dividida em 3), 04/12 12:58–12:59. */
class Tablet99X133Test {
    private val got = HashMap<String, String>()
    private fun show(name: String, t: List<String>) {
        val o = OfferParser.parse(t, "99")
        got[name] = o?.let { "R$ ${it.price} ${it.pickupKm}/${it.pickupMin} + ${it.tripKm}/${it.tripMin}" } ?: "NULL ${OfferParser.lastRejectReason}"
    }
    @Test fun leiturasDoA11() {
        show("14,21", listOf("Negocia Pgto. no app", "R$14,21 1,9x", "R$4,36/km", "t 4,94 137 corridas", "O Cartão verif.", "3 min (388 m)", "Rua Nelsom Fuchs, 176, Jardim", "Adriana", "99 min (2,9 km)", "Bloco B", "Reserva Mayor Bosque", "Res. - R. Trajano de Faria, 216", "Aceitar por R$14,21", "R$14,92 R$15,63 R$16,34"))
        show("15,38a", listOf("Cajamar", "12:59 sex.", "4 de dez.", "Negocia Pgto. no app", "R$15,38 17x", "R$2,76/km", "* 4,80 531 corridasPerfil Premium", "3 min (276 m)", "Rua Caturra Montagnani, 66, Morros", "18 min (5,3 km)", "Itapecerica da Serra", "R$16,15", "LA SITIO", "Uber 1)", "MORROs", ")S", "Pergunte", "Pesquise aqui", "SALAO DE FESTAS", "Rua Dona Tecla, 669, Jardim Flor da Md. Google Maps", "PQ FLAMENGO.", "sperança", "Brasil", "Casa· 12min", "Explorar", "PARQUE", "FLAMENGO", "Inundações no leste do Estad.", "Salvos", "W Restaura", "Cemitérrim", "SIerci", "Bueno Restaurante u", "| Gua", "J", "Contribuir", "Mercadolrmãos", "UberX", "R$ 51,42", "50 min•26.6 km •Est. de R\$l,93/", "km"))
        show("15,38b", listOf("PI", "12:59 sex., 4 de dez.", "er", "Negocia Pgto. no app", "R$15,38 17x", "R$2,74/km", "t 4,80 531 corridasPerfil Premium", "O3 min (319 m)", "Rodoanel Mário Covas", "Rua Caturra Montagnani, 66, Morros", "9 18 min (5,3 km)", "Rua Dona Tecla, 669, Jardim Flor da Montanha", "Macnaaos", "R$16,15", "Ube", "1)", "Aceitar por R$15,38", "R$16,92", "R$17,69", "X Não afeta a TA", "999)", "Uber"))
        show("uber16", listOf("12:59 sex., 4 de dez. 99→", "Uber", "1)", "t Pergunte", "LA SITIO", "5 MORROS", "Pesquise aqui", "sperança", "SALAO DE FESTASA", "PQ FLAMENGO...", "ld. Google Maps", "A Casa 12min", "Brasil", "Explorar", "PARQUE", "FLAMENGO", "Inundações no leste do Estad..", "Salvos", "Cemiterru Prir u", "W Restaura", "Bueno Restaurante", "| Gu", "Contribuir", "5", "mero", "JARDIM", "CORISCO", "2 UberX", "Exclusivo", "R$ 16,07", "12 min 3.9 km ·Est. de R$4,12/km", "4,74 (46) 9 +R$ 6,75 incluído", "5 min (1.5 km)", "Av.Brigadeiro Faria Lima, Jardim", "Adriana, Guarulhos", "7 minutos (2.4 km)", "R. dos Guedes, 53, Vila Florida,", "Guarulhos", "X", "Aceitar"))
        show("uber25", listOf("12:59 sex., 4 de dez. 99 •", "er", "2 UberX", "R$ 25.0l", "36 min •9", "* 4,92 (2", "6 min (l.5 Km)", "Avenida Paulistana, Taboão, Guarulhos", "t 30 minutos (7.8 km)", "Pesquise aqui", "Uber 1)", "Pergun", "Rua Presidente Prudente, 191, Centro, Guarulhos", "Radar de Viagens", "Tenho interesse", "VI Restaura", "999)", "X", "X", "Uber"))
        show("19,20ok", listOf("Dinheiro", "R$19,20 12x", "R$2,35/km", "O Recompensa combinada: R$1,10...", "9 R$1,10 Tarifa base dinâmica incl.", "4,94- 970 corridas", "Perfil Premium", "2", "5 min (1,2 km)", "Rua Anhumas, 668, Vila Sao Joao", "Batista", "25 min (7 km)", "Caixa Econômica Federal", "Rua Sete", "de Setembro, 134 - Centro"))
        show("hist", listOf("HISTÓRIco", "v1.5.46 (172)", "i Todas 74", "O Boas 28", "R$ 23,00 (Uber) 12:58", "S Toque longo no card: editar, enviar endereço ao GPS do ce", "$/Km: R$ 2.47 $/Hora: R$ 38/h Nota: 4.8", "9.3 km 36 min (Busca: 2.7km, Viagem: 6.6km)", "o Rua Pedro Alexandre, Cocaia, Guarulhos", "A Atenção 17", "A Motivo: R$/Hora", "R$ 14,06 (Uber) o 12:58", "Histórico"))
        // Negocia: vale o "Aceitar por", não a contraproposta mais alta; "99 min" = ícone + 9 min
        assertEquals("R$ 14.21 0.388/3 + 2.9/9", got["14,21"])
        // Card da Uber por cima da 99: o R$ 51,42 dela não entra na leitura
        assertEquals("R$ 15.38 0.276/3 + 5.3/18", got["15,38a"])
        // "O3 min (319 m)" e "9 18 min (5,3 km)": ícones lidos como letra/dígito
        assertEquals("R$ 15.38 0.319/3 + 5.3/18", got["15,38b"])
        assertEquals("R$ 19.2 1.2/5 + 7.0/25", got["19,20ok"])
        assertEquals("NULL 99: só o card da Uber na área da 99", got["uber16"])
        assertEquals("NULL 99: só o card da Uber na área da 99", got["uber25"])
        assertEquals("NULL 99: tela do Amigão na área da 99", got["hist"])
    }
}
