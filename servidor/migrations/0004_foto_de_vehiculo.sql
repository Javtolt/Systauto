-- Foto opcional de cada vehículo (la de su tarjeta en la lista).
-- El archivo está en el almacén (SYSTAUTO_ALMACEN); aquí solo su clave: `<id del propietario>/<32 hex>.jpg`.
-- `foto_cambiada_en` dice cuándo se puso o se quitó la foto por última vez, para que las apps sepan si tienen que
-- descargarla otra vez sin mirar la imagen.

ALTER TABLE vehiculos
    ADD COLUMN foto             text        CHECK (foto ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{32}\.jpg$'),
    ADD COLUMN foto_cambiada_en timestamptz;
