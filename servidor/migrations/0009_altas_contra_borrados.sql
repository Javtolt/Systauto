-- Un alta que coincide con el borrado de ese mismo id (migración 0005) no lo vuelve a crear.
--
-- La API ya mira `borrados` antes de insertar, pero el INSERT ve la base como estaba al empezar: si otro dispositivo
-- está borrando la fila en ese momento, espera a que termine en el índice único y después entra, porque la lápida que
-- acaba de aparecer no estaba en lo que miró. Este disparador lo comprueba otra vez con la fila ya puesta: en READ
-- COMMITTED cada consulta de una función VOLATILE ve lo confirmado hasta ese momento, lápida incluida.
--
-- El servidor traduce el código SY001 a un 409, igual que si la lápida ya hubiera estado (`servidor/src/error.rs`).

CREATE FUNCTION no_revivir_borrado() RETURNS trigger LANGUAGE plpgsql VOLATILE AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM borrados WHERE id = NEW.id) THEN
        RAISE EXCEPTION 'ese id ya se borró' USING ERRCODE = 'SY001';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER vehiculos_no_revivir AFTER INSERT ON vehiculos FOR EACH ROW EXECUTE FUNCTION no_revivir_borrado();
CREATE TRIGGER registros_no_revivir AFTER INSERT ON registros FOR EACH ROW EXECUTE FUNCTION no_revivir_borrado();
CREATE TRIGGER avisos_no_revivir AFTER INSERT ON avisos FOR EACH ROW EXECUTE FUNCTION no_revivir_borrado();
