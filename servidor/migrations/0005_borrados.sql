-- Lápidas: el id de cada vehículo, registro o aviso borrado. Sirven para que el reintento de un alta que ya se borró
-- (el móvil la mandó, se perdió la respuesta y otro dispositivo la borró antes del reintento) no la vuelva a crear.
-- Solo guardan el id, de qué tabla era y cuándo se borró: nada personal. Más adelante servirán también para que las
-- apps sepan qué se ha borrado sin descargarlo todo (punto 21 de TRASPASO).

CREATE TABLE borrados (
    id         uuid        PRIMARY KEY,
    tabla      text        NOT NULL CHECK (tabla IN ('vehiculos', 'registros', 'avisos')),
    borrado_en timestamptz NOT NULL DEFAULT now()
);

CREATE FUNCTION apuntar_borrado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO borrados (id, tabla) VALUES (OLD.id, TG_TABLE_NAME) ON CONFLICT DO NOTHING;
    RETURN NULL;
END
$$;

-- También saltan con los borrados en cascada (borrar un vehículo o una cuenta).
CREATE TRIGGER vehiculos_borrado AFTER DELETE ON vehiculos FOR EACH ROW EXECUTE FUNCTION apuntar_borrado();
CREATE TRIGGER registros_borrado AFTER DELETE ON registros FOR EACH ROW EXECUTE FUNCTION apuntar_borrado();
CREATE TRIGGER avisos_borrado AFTER DELETE ON avisos FOR EACH ROW EXECUTE FUNCTION apuntar_borrado();
