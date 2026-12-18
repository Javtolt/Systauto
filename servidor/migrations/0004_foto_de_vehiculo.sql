-- Foto opcional de cada vehículo (la de su tarjeta en la lista).
-- El archivo está en el almacén (SYSTAUTO_ALMACEN); aquí solo su clave: `<id del propietario>/<32 hex>.jpg`.
-- `foto_cambiada_en` dice cuándo se puso o se quitó la foto por última vez, para que las apps sepan si tienen que
-- descargarla otra vez sin mirar la imagen.

ALTER TABLE vehiculos
    ADD COLUMN foto             text        CHECK (foto ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{32}\.jpg$'),
    ADD COLUMN foto_cambiada_en timestamptz;

-- Una clave solo puede estar en un vehículo; además, la descarga busca por ella.
CREATE UNIQUE INDEX vehiculos_foto ON vehiculos (foto) WHERE foto IS NOT NULL;

-- Archivos que han dejado de usarse y hay que borrar del almacén. Los apunta un disparador en la misma transacción
-- que los deja de usar (cambiar o quitar la foto, borrar el vehículo o borrar la cuenta, por la cascada); el servidor
-- los borra del disco después y, si falla, lo reintenta (al arrancar y en cada cambio de foto).
CREATE TABLE archivos_por_borrar (
    clave text        PRIMARY KEY,
    desde timestamptz NOT NULL DEFAULT now()
);

CREATE FUNCTION apuntar_foto_por_borrar() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.foto IS NOT NULL AND (TG_OP = 'DELETE' OR NEW.foto IS DISTINCT FROM OLD.foto) THEN
        INSERT INTO archivos_por_borrar (clave) VALUES (OLD.foto) ON CONFLICT DO NOTHING;
    END IF;
    RETURN NULL;
END
$$;

-- También salta con los borrados en cascada (al borrar una cuenta se borran sus vehículos).
CREATE TRIGGER vehiculos_foto_por_borrar
    AFTER UPDATE OF foto OR DELETE ON vehiculos
    FOR EACH ROW EXECUTE FUNCTION apuntar_foto_por_borrar();
