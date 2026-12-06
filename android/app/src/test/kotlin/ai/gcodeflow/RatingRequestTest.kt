package ai.gcodeflow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Corrida CONCLUÍDA = a plataforma pede a avaliação do passageiro. Nada além disso. */
class RatingRequestTest {
    @Test
    fun pedidosDeAvaliacao() {
        for (t in listOf("Avalie o passageiro", "Avaliar passageiro", "Avalie Carlos", "Como foi a viagem com Rafaella?",
                "Como foi a corrida?", "Como foi o passageiro?", "Dê uma nota para Yasmin", "Qual a sua nota para Joana?",
                "Como foi sua viagem com Thiago?", "Avalie o usuário", "Avaliar usuário")) {
            assertTrue(t, OfferParser.isPassengerRatingRequest(t))
        }
    }

    @Test
    fun naoSaoFim() {
        for (t in listOf("Viagem concluída", "Finalizar viagem", "Encerrar UberX", "Corrida finalizada", "Recibo da viagem",
                "Ganhos da viagem", "Receber pagamento", "Você avaliou:", "Avalie o app", "Avaliação 4,95", "Cancelar viagem")) {
            assertFalse(t, OfferParser.isPassengerRatingRequest(t))
        }
    }

    @Test
    fun pedidoDePinEhInicioDaViagem() {
        for (t in listOf("Insira o PIN do usuário", "Digite o PIN", "Peça o PIN ao passageiro", "PIN do passageiro",
                "Código do usuário", "Solicite o código", "Confirmar PIN")) {
            assertTrue(t, OfferParser.isPinRequest(t))
        }
        for (t in listOf("Iniciar viagem", "Pinheiros", "Rua dos Pinheiros, 200", "Chegue antes de 19:26")) {
            assertFalse(t, OfferParser.isPinRequest(t))
        }
    }
}
