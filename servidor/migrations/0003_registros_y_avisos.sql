-- Registros (lo que se ha hecho o gastado) y avisos (lo que toca) de cada vehículo.
-- Regla: una migración publicada no se edita nunca; se corrige con otra nueva.
-- Permisos: los de su vehículo (ver `sql_permiso!` en src/vehiculos.rs). Borrar el vehículo borra los dos.
-- Dinero en céntimos enteros con su moneda; distancias y cantidades con su unidad al lado; fechas de calendario
-- sin hora.

CREATE TABLE registros (
    id                 uuid        PRIMARY KEY,
    vehiculo_id        uuid        NOT NULL REFERENCES vehiculos (id) ON DELETE CASCADE,
    tipo               text        NOT NULL CHECK (tipo IN ('mantenimiento', 'reparacion', 'repostaje', 'gasto',
                                                            'lectura')),
    fecha              date        NOT NULL,
    titulo             text        CHECK (length(titulo) BETWEEN 1 AND 200),
    proveedor          text        CHECK (length(proveedor) BETWEEN 1 AND 200),
    notas              text        CHECK (length(notas) BETWEEN 1 AND 5000),
    -- Lectura del cuentakilómetros, en la unidad de al lado.
    odometro           bigint      CHECK (odometro BETWEEN 0 AND 10000000),
    unidad_distancia   text        NOT NULL CHECK (unidad_distancia IN ('km', 'mi')),
    importe_centimos   bigint      CHECK (importe_centimos BETWEEN 0 AND 10000000000),
    moneda             text        CHECK (moneda ~ '^[A-Z]{3}$'),
    -- Litros, galones o kWh repostados, en milésimas (12,345 l = 12345).
    cantidad_milesimas bigint      CHECK (cantidad_milesimas BETWEEN 1 AND 10000000),
    unidad_cantidad    text        CHECK (unidad_cantidad IN ('l', 'gal_us', 'gal_uk', 'kwh')),
    deposito_lleno     boolean,
    creado_en          timestamptz NOT NULL DEFAULT now(),
    actualizado_en     timestamptz NOT NULL DEFAULT now(),
    CHECK ((importe_centimos IS NULL) = (moneda IS NULL)),
    CHECK ((cantidad_milesimas IS NULL) = (unidad_cantidad IS NULL)),
    -- Una lectura de km sin km no dice nada.
    CHECK (tipo <> 'lectura' OR odometro IS NOT NULL)
);
CREATE INDEX registros_vehiculo_fecha ON registros (vehiculo_id, fecha DESC);

-- Avisos por fecha, por distancia o lo que llegue antes (aceite cada 15.000 km o un año; ITV; seguro; impuesto).
-- `proxima_*` es cuándo toca; `cada_*`, cada cuánto se repite al marcarlo como hecho (sin ellos, no se repite).
CREATE TABLE avisos (
    id                    uuid        PRIMARY KEY,
    vehiculo_id           uuid        NOT NULL REFERENCES vehiculos (id) ON DELETE CASCADE,
    tipo                  text        NOT NULL CHECK (tipo IN ('mantenimiento', 'itv', 'seguro', 'impuesto', 'otro')),
    titulo                text        NOT NULL CHECK (length(titulo) BETWEEN 1 AND 200),
    notas                 text        CHECK (length(notas) BETWEEN 1 AND 5000),
    proxima_fecha         date,
    proximo_odometro      bigint      CHECK (proximo_odometro BETWEEN 0 AND 10000000),
    cada_meses            smallint    CHECK (cada_meses BETWEEN 1 AND 240),
    cada_distancia        bigint      CHECK (cada_distancia BETWEEN 1 AND 1000000),
    unidad_distancia      text        NOT NULL CHECK (unidad_distancia IN ('km', 'mi')),
    -- Con cuánta antelación pasa a «pronto».
    antelacion_dias       smallint    NOT NULL DEFAULT 30 CHECK (antelacion_dias BETWEEN 0 AND 365),
    antelacion_distancia  bigint      NOT NULL DEFAULT 1000 CHECK (antelacion_distancia BETWEEN 0 AND 100000),
    ultima_fecha          date,
    ultimo_odometro       bigint      CHECK (ultimo_odometro BETWEEN 0 AND 10000000),
    creado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_en        timestamptz NOT NULL DEFAULT now(),
    CHECK (proxima_fecha IS NOT NULL OR proximo_odometro IS NOT NULL),
    CHECK (cada_meses IS NULL OR proxima_fecha IS NOT NULL),
    CHECK (cada_distancia IS NULL OR proximo_odometro IS NOT NULL)
);
CREATE INDEX avisos_vehiculo ON avisos (vehiculo_id);
