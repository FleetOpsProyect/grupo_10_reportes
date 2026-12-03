-- HU-09: estado actual de cada documento, alimentado por document_registered_event, document_expiring_soon_event,
-- document_expired_event y document_renewed_event (Documentación, G1). Una fila por documento: el estado vigente es
-- el del evento más reciente; un evento con occurred_at anterior al guardado se ignora (HU-05, criterio 8).
CREATE TABLE proyeccion_documentos (
    document_id     VARCHAR(100) PRIMARY KEY,
    document_type   VARCHAR(40)  NOT NULL,   -- SOAT, TECHNICAL_INSPECTION, PROPERTY_CARD o DRIVER_LICENSE
    owner_type      VARCHAR(20)  NOT NULL,   -- VEHICLE o DRIVER
    owner_id        VARCHAR(100) NOT NULL,
    expiration_date DATE,                    -- null en PROPERTY_CARD, que no vence
    status          VARCHAR(20)  NOT NULL,   -- VALID, EXPIRING_SOON, EXPIRED, REPLACED o CANCELLED
    occurred_at     TIMESTAMPTZ  NOT NULL
);

-- Ventana de "por vencer" (expiration_date entre hoy y hoy + 30 días).
CREATE INDEX ix_documentos_expiracion ON proyeccion_documentos (expiration_date);
