-- HU-06: rutas de Telemetría (G6), alimentadas por RutaIniciadaEvent y RutaFinalizadaEvent.
-- Reemplaza al evento de odómetro de Vehículos como fuente de los km del período.
-- ruta_id es único: una ruta nunca se suma dos veces, y su fin se registra una sola vez.
CREATE TABLE proyeccion_rutas (
    ruta_id       VARCHAR(100)  PRIMARY KEY,
    asignacion_id VARCHAR(100),
    vehiculo_id   VARCHAR(100)  NOT NULL,
    hora_inicio   TIMESTAMPTZ,
    hora_fin      TIMESTAMPTZ,
    distancia_km  NUMERIC(12, 2),
    estado_ruta   VARCHAR(20)   NOT NULL   -- EN_CURSO, FINALIZADA o INTERRUMPIDA
);

CREATE INDEX ix_rutas_hora_inicio ON proyeccion_rutas (hora_inicio);
CREATE INDEX ix_rutas_hora_fin ON proyeccion_rutas (hora_fin);
