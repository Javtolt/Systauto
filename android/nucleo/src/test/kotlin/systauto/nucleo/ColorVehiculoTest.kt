package systauto.nucleo

import org.junit.Test
import org.junit.Assert.assertEquals

class ColorVehiculoTest {
    @Test
    fun saleDeLosOchoPrimerosHexadecimales() {
        // 0x0000000a = 10 → 10 % 6 = 4; mayúsculas y guiones no cambian nada.
        assertEquals(4, ColorVehiculo.indice("0000000a-0000-4000-8000-000000000000"))
        assertEquals(4, ColorVehiculo.indice("0000000A-FFFF-4000-8000-000000000000"))
        // 0xffffffff = 4294967295 → % 6 = 3 (sin signo, no negativo).
        assertEquals(3, ColorVehiculo.indice("ffffffff-0000-4000-8000-000000000000"))
    }

    @Test
    fun siNoEsHexadecimalElPrimero() {
        assertEquals(0, ColorVehiculo.indice(""))
        assertEquals(0, ColorVehiculo.indice("coche-de-prueba"))
        assertEquals(0, ColorVehiculo.indice("+1234567"))
    }
}
