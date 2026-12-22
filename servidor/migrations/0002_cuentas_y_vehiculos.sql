-- Cuentas, sesiones, vehículos y quién más puede verlos.
-- Regla: una migración publicada no se edita nunca; se corrige con otra nueva.
-- Identificadores UUID (los puede generar el móvil); marcas de tiempo en UTC (timestamptz).

CREATE TABLE usuarios (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Siempre en minúsculas y sin espacios alrededor (lo normaliza el servidor; aquí se comprueba).
    email            text        NOT NULL CHECK (email = lower(btrim(email)) AND length(email) BETWEEN 3 AND 254),
    -- Hash Argon2id en formato PHC. La contraseña nunca se guarda.
    hash_contrasena  text        NOT NULL,
    es_admin         boolean     NOT NULL DEFAULT false,
    idioma           text        NOT NULL DEFAULT 'es' CHECK (idioma ~ '^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$'),
    moneda           text        NOT NULL DEFAULT 'EUR' CHECK (moneda ~ '^[A-Z]{3}$'),
    unidad_distancia text        NOT NULL DEFAULT 'km' CHECK (unidad_distancia IN ('km', 'mi')),
    creado_en        timestamptz NOT NULL DEFAULT now(),
    actualizado_en   timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX usuarios_email ON usuarios (email);

-- Sesiones con token opaco. Solo se guarda el SHA-256 del token: quien lea la base no puede usarlo.
CREATE TABLE sesiones (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    usuario_id  uuid        NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    hash_token  bytea       NOT NULL UNIQUE CHECK (length(hash_token) = 32),
    creada_en   timestamptz NOT NULL DEFAULT now(),
    caduca_en   timestamptz NOT NULL
);
CREATE INDEX sesiones_usuario ON sesiones (usuario_id);

CREATE TABLE vehiculos (
    id               uuid        PRIMARY KEY,
    propietario_id   uuid        NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    nombre           text        NOT NULL CHECK (length(nombre) BETWEEN 1 AND 100),
    marca            text        CHECK (length(marca) BETWEEN 1 AND 100),
    modelo           text        CHECK (length(modelo) BETWEEN 1 AND 100),
    anio             smallint    CHECK (anio BETWEEN 1886 AND 2100),
    combustible      text        CHECK (combustible IN ('gasolina', 'diesel', 'electrico', 'hibrido',
                                                        'hibrido_enchufable', 'glp', 'gnc', 'otro')),
    unidad_distancia text        NOT NULL DEFAULT 'km' CHECK (unidad_distancia IN ('km', 'mi')),
    -- Datos personales: nunca en logs.
    matricula        text        CHECK (length(matricula) BETWEEN 1 AND 20),
    bastidor         text        CHECK (length(bastidor) BETWEEN 1 AND 32),
    creado_en        timestamptz NOT NULL DEFAULT now(),
    actualizado_en   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX vehiculos_propietario ON vehiculos (propietario_id);

-- Quién más, aparte del propietario, puede ver (lectura) o cambiar (edicion) un vehículo.
-- Borrar el vehículo o compartirlo es solo del propietario.
CREATE TABLE vehiculo_accesos (
    vehiculo_id uuid        NOT NULL REFERENCES vehiculos (id) ON DELETE CASCADE,
    usuario_id  uuid        NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    permiso     text        NOT NULL CHECK (permiso IN ('lectura', 'edicion')),
    creado_en   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (vehiculo_id, usuario_id)
);
CREATE INDEX vehiculo_accesos_usuario ON vehiculo_accesos (usuario_id);

-- Invitaciones para compartir un vehículo: el propietario crea un enlace de un solo uso y quien lo abre con su
-- sesión recibe el acceso. Así nadie busca cuentas por correo (no se puede averiguar quién tiene cuenta).
-- Como con las sesiones, solo se guarda el SHA-256 del token.
CREATE TABLE invitaciones (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    vehiculo_id uuid        NOT NULL REFERENCES vehiculos (id) ON DELETE CASCADE,
    hash_token  bytea       NOT NULL UNIQUE CHECK (length(hash_token) = 32),
    permiso     text        NOT NULL CHECK (permiso IN ('lectura', 'edicion')),
    creada_en   timestamptz NOT NULL DEFAULT now(),
    caduca_en   timestamptz NOT NULL
);
CREATE INDEX invitaciones_vehiculo ON invitaciones (vehiculo_id);
