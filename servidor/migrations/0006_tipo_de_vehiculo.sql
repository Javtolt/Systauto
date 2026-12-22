-- Qué es cada vehículo, para su icono y para no enseñar lo que no le toca (una bici no reposta).
-- NULL = sin indicar: los que ya existían no se adivinan.

ALTER TABLE vehiculos
    ADD COLUMN tipo text CHECK (tipo IN ('coche', 'moto', 'furgoneta', 'camion', 'bicicleta', 'patinete'));
