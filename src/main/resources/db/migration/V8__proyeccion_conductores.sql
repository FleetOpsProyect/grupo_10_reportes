-- HU-03 criterio 6: estado actual de cada conductor, alimentado por driver_activated_event y
-- driver_blocked_event (Conductores, G9). Una fila por conductor: el estado vigente es el del evento
-- más reciente; un evento con occurred_at anterior al guardado se ignora (HU-05, criterio 8).
CREATE TABLE proyeccion_conductores (
    driver_id    VARCHAR(100) PRIMARY KEY,
    full_name    VARCHAR(200),
    status       VARCHAR(20)   NOT NULL,   -- ACTIVE o BLOCKED
    occurred_at  TIMESTAMPTZ   NOT NULL
);
