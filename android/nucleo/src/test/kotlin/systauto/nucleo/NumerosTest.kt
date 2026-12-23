package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals(1L, Numeros.centimos("0,01"))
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
    fun milesMalAgrupados_oDecimalesDeMas_noSeAdivinan() {
        assertNull(Numeros.centimos("12,3,4"))
        assertNull(Numeros.centimos("1.23.456"))
        assertNull(Numeros.centimos("12.34,5.6"))
        assertNull(Numeros.centimos("1,23.45"))
        assertNull(Numeros.centimos("12,3456"))
        assertNull(Numeros.centimos("0,005"))
        assertNull(Numeros.milesimas("45,6789"))
        assertNull(Numeros.centimos("12,"))
        assertEquals(123456789L, Numeros.centimos("1.234.567,89"))
        assertEquals(1234567L, Numeros.centimos("12,345.67"))
        assertEquals(1250L, Numeros.centimos("12,500"))
    }

    @Test
    fun kilometrosEnteros() {
        assertEquals(123456L, Numeros.entero("123.456"))
        assertEquals(123456L, Numeros.entero("123 456"))
        assertEquals(98L, Numeros.entero("98"))
        assertEquals(1234567L, Numeros.entero("1.234.567"))
        assertEquals(123456L, Numeros.entero("123,456"))
    }

    @Test
    fun kilometrosConDecimalesNoSeMultiplican() {
        // Antes, «12345,6» daba 123456: diez veces más.
        assertNull(Numeros.entero("12345,6"))
        assertNull(Numeros.entero("12345.6"))
        assertNull(Numeros.entero("12.34"))
        assertNull(Numeros.entero("1.234,567"))
        assertNull(Numeros.entero("1.23.456"))
    }

    @Test
    fun textoParaLosCampos() {
        assertEquals("12,34", Numeros.textoCentimos(1234))
        assertEquals("0,05", Numeros.textoCentimos(5))
        assertEquals("45,67", Numeros.textoMilesimas(45670))
        assertEquals("45", Numeros.textoMilesimas(45000))
        assertEquals("0,005", Numeros.textoMilesimas(5))
    }

    @Test
    fun importe_siempreConDosDecimales() {
        val es = java.util.Locale.forLanguageTag("es-ES")
        assertTrue(Numeros.importe(1234, "JPY", es).startsWith("12,34"))
        assertTrue(Numeros.importe(1234, "EUR", java.util.Locale.JAPAN).contains("12.34"))
        assertTrue(Numeros.importe(1200, "EUR", es).startsWith("12,00"))
    }
}
