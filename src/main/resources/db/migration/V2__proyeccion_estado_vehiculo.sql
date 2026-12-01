-- HU-03: tramos de estado de cada vehículo, alimentados por vehicle_status_changed_event.
-- Cada evento cierra el tramo vigente del vehículo (hasta = occurred_at) y abre uno nuevo (hasta = NULL).
CREATE TABLE proyeccion_estado_vehiculo (
    id             BIGSERIAL    PRIMARY KEY,
    vehicle_id     VARCHAR(100) NOT NULL,
    status         VARCHAR(60)  NOT NULL,
    is_assignable  BOOLEAN      NOT NULL,
    desde          TIMESTAMPTZ  NOT NULL,
    hasta          TIMESTAMPTZ,
    version_number BIGINT       NOT NULL
);

CREATE INDEX ix_estado_vehiculo_vigente ON proyeccion_estado_vehiculo (vehicle_id) WHERE hasta IS NULL;
CREATE INDEX ix_estado_vehiculo_periodo ON proyeccion_estado_vehiculo (desde, hasta);

-- Último version_number aplicado por vehículo: un evento con versión menor o igual llegó fuera de orden y se ignora.
CREATE TABLE version_vehiculo (
    vehicle_id     VARCHAR(100) PRIMARY KEY,
    version_number BIGINT       NOT NULL
);
