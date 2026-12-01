-- HU-08: una fila por notificación, alimentada por notification_created/sent/failed/acknowledged_event.
-- La cola FIFO entrega en orden los eventos de una misma notificación (MessageGroupId = notification_id);
-- igual cada evento hace upsert para tolerar un desorden.
CREATE TABLE proyeccion_alertas (
    notification_id  VARCHAR(100) PRIMARY KEY,
    alert_id         VARCHAR(100),
    type             VARCHAR(40),
    severity         VARCHAR(20),
    created_at       TIMESTAMPTZ,
    delivery_status  VARCHAR(20)  NOT NULL DEFAULT 'PENDING',   -- PENDING, SENT o FAILED
    sent_at          TIMESTAMPTZ,
    failed_at        TIMESTAMPTZ,
    acknowledged_at  TIMESTAMPTZ
);

CREATE INDEX ix_alertas_created_at ON proyeccion_alertas (created_at);
CREATE INDEX ix_alertas_alert_id ON proyeccion_alertas (alert_id);
