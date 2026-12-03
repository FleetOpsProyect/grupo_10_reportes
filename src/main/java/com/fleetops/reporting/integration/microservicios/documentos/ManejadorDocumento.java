package com.fleetops.reporting.integration.microservicios.documentos;

import com.fleetops.reporting.integration.messaging.CamposEvento;
import com.fleetops.reporting.integration.messaging.ManejadorProyeccion;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * HU-09 · los cuatro eventos de fleetops_document_events (Documentación, G1) → proyeccion_documentos.
 * <p>
 * document_registered_event crea o actualiza la fila con el estado que trae; document_expiring_soon_event y
 * document_expired_event la marcan EXPIRING_SOON y EXPIRED; document_renewed_event marca al anterior como
 * REPLACED y crea o actualiza el nuevo (HU-09, criterio 2). El upsert solo pisa si el evento es más reciente o
 * igual que el guardado (HU-05, criterio 8): uno que llegó fuera de orden se ignora, sin perder el estado actual.
 * El event_id repetido ya lo descarta {@code ProcesadorEventos} con eventos_procesados.
 * <p>
 * document_renewed_event está implementado según el criterio, pero G1 todavía no lo publica.
 */
@Component
public class ManejadorDocumento extends ManejadorProyeccion {

    private static final Logger log = LoggerFactory.getLogger(ManejadorDocumento.class);

    private static final String REGISTRADO = "document_registered_event";
    private static final String POR_VENCER = "document_expiring_soon_event";
    private static final String VENCIDO = "document_expired_event";
    private static final String RENOVADO = "document_renewed_event";

    private static final Set<String> TIPOS_DOCUMENTO =
            Set.of("SOAT", "TECHNICAL_INSPECTION", "PROPERTY_CARD", "DRIVER_LICENSE");
    private static final Set<String> TIPOS_DUENO = Set.of("VEHICLE", "DRIVER");
    private static final Set<String> ESTADOS =
            Set.of("VALID", "EXPIRING_SOON", "EXPIRED", "REPLACED", "CANCELLED");

    private static final String UPSERT = "INSERT INTO proyeccion_documentos "
            + "(document_id, document_type, owner_type, owner_id, expiration_date, status, occurred_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (document_id) DO UPDATE "
            + "SET document_type = EXCLUDED.document_type, owner_type = EXCLUDED.owner_type, "
            + "owner_id = EXCLUDED.owner_id, expiration_date = EXCLUDED.expiration_date, "
            + "status = EXCLUDED.status, occurred_at = EXCLUDED.occurred_at "
            + "WHERE proyeccion_documentos.occurred_at <= EXCLUDED.occurred_at";

    public ManejadorDocumento(JdbcTemplate jdbc) {
        super(jdbc, "proyeccion_documentos", REGISTRADO, POR_VENCER, VENCIDO, RENOVADO);
    }

    @Override
    public void aplicar(SobreEvento evento) {
        JsonNode d = evento.data();
        String documentId = CamposEvento.texto(d, "document_id");
        switch (evento.eventType()) {
            case REGISTRADO -> guardar(evento, documentId, d, estado(CamposEvento.texto(d, "status")));
            case POR_VENCER -> guardar(evento, documentId, d, "EXPIRING_SOON");
            case VENCIDO -> guardar(evento, documentId, d, "EXPIRED");
            case RENOVADO -> {
                reemplazar(evento, CamposEvento.texto(d, "previous_document_id"));
                String estado = CamposEvento.textoOpcional(d, "status");
                guardar(evento, documentId, d, estado == null ? "VALID" : estado(estado));
            }
            default -> throw new MensajeInvalidoException("event_type desconocido: " + evento.eventType());
        }
    }

    private void guardar(SobreEvento evento, String documentId, JsonNode d, String status) {
        int filas = jdbc.update(UPSERT, documentId, tipoDocumento(d), dueno(d), CamposEvento.texto(d, "owner_id"),
                CamposEvento.fechaLocalOpcional(d, "expiration_date"), status, evento.occurredAt());
        if (filas == 0) {
            log.atInfo().addKeyValue("event_id", evento.eventId()).addKeyValue("document_id", documentId)
                    .log("Evento de documento fuera de orden ({} ≤ el guardado): se ignora", evento.occurredAt());
        }
    }

    /** Marca el documento reemplazado como REPLACED (HU-09, criterio 2); si aún no está en la proyección, no hace nada. */
    private void reemplazar(SobreEvento evento, String anterior) {
        int filas = jdbc.update("UPDATE proyeccion_documentos SET status = 'REPLACED', occurred_at = ? "
                        + "WHERE document_id = ? AND occurred_at <= ?",
                evento.occurredAt(), anterior, evento.occurredAt());
        if (filas == 0) {
            log.atInfo().addKeyValue("event_id", evento.eventId()).addKeyValue("document_id", anterior)
                    .log("Documento reemplazado ausente o más reciente que la renovación: se omite el REPLACED");
        }
    }

    private static String tipoDocumento(JsonNode d) {
        return enumerado(CamposEvento.texto(d, "document_type"), TIPOS_DOCUMENTO, "document_type");
    }

    private static String dueno(JsonNode d) {
        return enumerado(CamposEvento.texto(d, "owner_type"), TIPOS_DUENO, "owner_type");
    }

    private static String estado(String valor) {
        return enumerado(valor, ESTADOS, "status");
    }

    /** Valor de un campo cerrado (catálogo de G1); otro valor convierte el mensaje en inválido (va a la DLQ). */
    private static String enumerado(String valor, Set<String> permitidos, String campo) {
        String normal = valor.toUpperCase(Locale.ROOT);
        if (!permitidos.contains(normal)) {
            throw new MensajeInvalidoException(campo + " desconocido: " + valor);
        }
        return normal;
    }
}
