-- Importaciones: historial traído de una vez desde un Excel, un CSV o LubeLogger (`servidor/src/importar.rs`).
-- Cada registro importado recuerda de cuál vino, y borrar la importación borra sus registros: así se deshace entera.
-- El archivo no se guarda, solo su nombre, para reconocerla en la lista.

CREATE TABLE importaciones (
    id          uuid        PRIMARY KEY,
    vehiculo_id uuid        NOT NULL REFERENCES vehiculos (id) ON DELETE CASCADE,
    archivo     text        CHECK (length(archivo) BETWEEN 1 AND 200),
    creada_en   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX importaciones_vehiculo ON importaciones (vehiculo_id);

ALTER TABLE registros ADD COLUMN importacion_id uuid REFERENCES importaciones (id) ON DELETE CASCADE;
CREATE INDEX registros_importacion ON registros (importacion_id) WHERE importacion_id IS NOT NULL;

-- También deja lápida (migración 0005): el reintento de una importación ya deshecha no la vuelve a crear.
ALTER TABLE borrados DROP CONSTRAINT borrados_tabla_check;
ALTER TABLE borrados ADD CONSTRAINT borrados_tabla_check
    CHECK (tabla IN ('vehiculos', 'registros', 'avisos', 'importaciones'));
CREATE TRIGGER importaciones_borrado AFTER DELETE ON importaciones FOR EACH ROW EXECUTE FUNCTION apuntar_borrado();
