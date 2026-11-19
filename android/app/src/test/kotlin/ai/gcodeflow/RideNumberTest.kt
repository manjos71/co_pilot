package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Popup do GPS: campo Nº / complemento só para endereço sem número; o número entra depois da rua. */
class RideNumberTest {
    @Test
    fun detectaNumero() {
        assertFalse(RideRelay.hasNumber("Rua Laranjal, Bela Vista, Guarulhos"))
        assertFalse(RideRelay.hasNumber("Avenida Salgado Filho, Centro, Guarulhos - SP, 07115-000"))
        assertTrue(RideRelay.hasNumber("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270"))
        assertTrue(RideRelay.hasNumber("Rua Aurora, 756 (Santa Ifigênia, São Paulo - SP)"))
        assertTrue(RideRelay.hasNumber("Rua Sete 83 (Jardim dos Olivas)"))
    }

    @Test
    fun numeroEntraDepoisDaRua() {
        assertEquals("Rua Laranjal, 45, Bela Vista, Guarulhos", RideRelay.withNumber("Rua Laranjal, Bela Vista, Guarulhos", "45"))
        assertEquals("Rua Dom Bernardo Nogueira, 479 apto 12", RideRelay.withNumber("Rua Dom Bernardo Nogueira", "479 apto 12"))
        assertEquals("Rua Aurora, 30 (Santa Ifigênia)", RideRelay.withNumber("Rua Aurora (Santa Ifigênia)", "30"))
        assertEquals("Rua X, Centro", RideRelay.withNumber("Rua X, Centro", " "))
    }
}
