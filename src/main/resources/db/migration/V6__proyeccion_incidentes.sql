-- HU-07: incidentes leves y graves, alimentados por minor_ y severe_incident_reported_event.
-- incident_id es único: un incidente nunca se cuenta dos veces.
CREATE TABLE proyeccion_incidentes (
    incident_id   VARCHAR(100) PRIMARY KEY,
    assignment_id VARCHAR(100),
    vehicle_id    VARCHAR(100) NOT NULL,
    driver_id     VARCHAR(100),
    severity      VARCHAR(20)  NOT NULL,   -- minor o severe
    reported_at   TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_incidentes_reported_at ON proyeccion_incidentes (reported_at);
