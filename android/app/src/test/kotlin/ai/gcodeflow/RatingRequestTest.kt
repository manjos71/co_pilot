package ai.gcodeflow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Corrida REALIZADA = a plataforma pede a avaliação do passageiro. Nada além disso. */
class RatingRequestTest {
    @Test
    fun pedidosDeAvaliacao() {
        for (t in listOf("Avalie o passageiro", "Avaliar passageiro", "Avalie Carlos", "Como foi a viagem com Rafaella?",
                "Como foi a corrida?", "Como foi o passageiro?", "Dê uma nota para Yasmin", "Qual a sua nota para Joana?")) {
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
}
