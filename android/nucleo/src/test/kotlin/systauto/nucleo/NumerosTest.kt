package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class NumerosTest {
    @Test
    fun importesEnCentimosSinComaFlotante() {
        assertEquals(1234L, Numeros.centimos("12,34"))
        assertEquals(1234L, Numeros.centimos("12.34"))
        assertEquals(123456L, Numeros.centimos("1.234,56"))
        assertEquals(123456L, Numeros.centimos("1,234.56"))
        assertEquals(4500L, Numeros.centimos("45"))
        assertEquals(1L, Numeros.centimos("0,005"))
        // 0,1 + 0,2 en coma flotante no da 0,3; aquí no hay coma flotante.
        assertEquals(30L, Numeros.centimos("0,30"))
    }

    @Test
    fun unSeparadorSolo_esElDecimal() {
        assertEquals(BigDecimal("45.670"), Numeros.decimal("45.670"))
        assertEquals(45670L, Numeros.milesimas("45.670"))
        assertEquals(45670L, Numeros.milesimas("45,67"))
        assertEquals(BigDecimal("1234567"), Numeros.decimal("1.234.567"))
    }

    @Test
    fun loQueNoEsNumero_esNull() {
        assertNull(Numeros.centimos(""))
        assertNull(Numeros.centimos("abc"))
        assertNull(Numeros.centimos("-5"))
        assertNull(Numeros.centimos("1,2,3.4.5"))
        assertNull(Numeros.centimos("99999999999999999999999"))
        assertNull(Numeros.entero("12a"))
    }

    @Test
    fun kilometrosEnteros() {
        assertEquals(123456L, Numeros.entero("123.456"))
        assertEquals(123456L, Numeros.entero("123 456"))
        assertEquals(98L, Numeros.entero("98"))
    }

    @Test
    fun textoParaLosCampos() {
        assertEquals("12,34", Numeros.textoCentimos(1234))
        assertEquals("0,05", Numeros.textoCentimos(5))
        assertEquals("45,67", Numeros.textoMilesimas(45670))
        assertEquals("45", Numeros.textoMilesimas(45000))
        assertEquals("0,005", Numeros.textoMilesimas(5))
    }
}
