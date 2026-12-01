-- HU-04: órdenes de mantenimiento completadas, alimentadas por maintenance_completed_event.
-- maintenance_order_id es único: una orden completada nunca se cuenta dos veces.
CREATE TABLE proyeccion_mantenimiento (
    maintenance_order_id VARCHAR(100) PRIMARY KEY,
    vehicle_id           VARCHAR(100) NOT NULL,
    maintenance_type     VARCHAR(40)  NOT NULL,
    incident_id          VARCHAR(100),
    completed_at         TIMESTAMPTZ  NOT NULL
);

CREATE INDEX ix_mantenimiento_completed_at ON proyeccion_mantenimiento (completed_at);
