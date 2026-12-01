-- HU-05: tanqueos, alimentados por fuel_record_registered_event. fuel_record_id es único.
CREATE TABLE proyeccion_combustible (
    fuel_record_id           VARCHAR(100)  PRIMARY KEY,
    vehicle_id               VARCHAR(100)  NOT NULL,
    total_cost               NUMERIC(14, 2) NOT NULL,
    gallons_purchased        NUMERIC(12, 3) NOT NULL,
    efficiency_km_per_gallon NUMERIC(10, 2),
    anomalous_consumption    BOOLEAN       NOT NULL,
    recorded_at              TIMESTAMPTZ   NOT NULL
);

CREATE INDEX ix_combustible_recorded_at ON proyeccion_combustible (recorded_at);
