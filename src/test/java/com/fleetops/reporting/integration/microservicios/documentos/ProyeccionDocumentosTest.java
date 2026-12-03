package com.fleetops.reporting.integration.microservicios.documentos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.documentos.DocumentosEstado;
import com.fleetops.reporting.integration.messaging.MensajeInvalidoException;
import com.fleetops.reporting.integration.messaging.SobreEvento;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** HU-09 contra PostgreSQL real. */
class ProyeccionDocumentosTest {

    /** Hoy fijo en 2026-06-15 (hora de Colombia): la ventana de "por vencer" es 2026-06-15 a 2026-07-15. */
    private static final Clock HOY = Clock.fixed(Instant.parse("2026-06-15T12:00:00-05:00"), VentanaTiempo.ZONA);

    private final JsonMapper json = JsonMapper.builder().build();
    private JdbcTemplate jdbc;
    private ManejadorDocumento manejador;
    private LectorDocumentos lector;

    @BeforeEach
    void preparar() {
        jdbc = PostgresDePrueba.jdbcLimpio();
        manejador = new ManejadorDocumento(jdbc);
        lector = new LectorDocumentos(jdbc, HOY);
    }

    private void registrado(String id, String tipo, String dueno, String expiracion, String estado, String cuando) {
        String vence = expiracion == null ? "null" : "\"" + expiracion + "\"";
        aplicar("document_registered_event", id, cuando, """
                {"document_id":"%s","document_type":"%s","owner_type":"%s","owner_id":"dueno-%s",
                 "expiration_date":%s,"status":"%s","issuing_entity":"Transito"}""".formatted(
                id, tipo, dueno, id, vence, estado));
    }

    private void vencido(String id, String tipo, String dueno, String expiracion, String cuando) {
        aplicar("document_expired_event", id, cuando, """
                {"document_id":"%s","document_type":"%s","owner_type":"%s","owner_id":"dueno-%s",
                 "expiration_date":"%s"}""".formatted(id, tipo, dueno, id, expiracion));
    }

    private void renovado(String id, String anterior, String tipo, String dueno, String expiracion, String cuando) {
        aplicar("document_renewed_event", id, cuando, """
                {"document_id":"%s","previous_document_id":"%s","document_type":"%s","owner_type":"%s",
                 "owner_id":"dueno-%s","expiration_date":"%s"}""".formatted(id, anterior, tipo, dueno, id, expiracion));
    }

    private void aplicar(String tipo, String id, String cuando, String data) {
        manejador.aplicar(new SobreEvento("e-" + tipo + "-" + id + "-" + cuando, tipo, OffsetDateTime.parse(cuando),
                "document", null, json.readTree(data)));
    }

    private DocumentosEstado leer() {
        return lector.leer(new VentanaTiempo(Instant.parse("2026-06-01T05:00:00Z"),
                Instant.parse("2026-07-01T05:00:00Z")));
    }

    @Test
    void cuentaPorVencerDentroDeLaVentanaDeHoy() {
        registrado("d1", "SOAT", "VEHICLE", "2026-06-25", "VALID", "2026-06-01T09:00:00-05:00");   // dentro
        registrado("d2", "DRIVER_LICENSE", "DRIVER", "2026-07-15", "VALID", "2026-06-01T09:00:00-05:00");  // borde hoy + 30
        registrado("d3", "SOAT", "VEHICLE", "2026-07-16", "VALID", "2026-06-01T09:00:00-05:00");   // un día fuera
        registrado("d4", "TECHNICAL_INSPECTION", "VEHICLE", "2026-06-14", "VALID", "2026-06-01T09:00:00-05:00");  // ya pasó

        DocumentosEstado e = leer();

        assertThat(e.porVencer()).containsEntry("total", 2L).containsEntry("VEHICLE", 1L).containsEntry("DRIVER", 1L);
        assertThat(e.vencidos()).containsEntry("total", 0L);
    }

    @Test
    void cuentaVencidosPorStatusSinPropertyCard() {
        registrado("d1", "SOAT", "VEHICLE", "2026-06-01", "VALID", "2026-05-01T09:00:00-05:00");
        vencido("d1", "SOAT", "VEHICLE", "2026-06-01", "2026-06-02T09:00:00-05:00");
        // Registro ya vencido: G1 publica registered con status EXPIRED (HU-DOC-01/02).
        registrado("d2", "SOAT", "DRIVER", "2026-05-01", "EXPIRED", "2026-05-02T09:00:00-05:00");
        // PROPERTY_CARD no vence: ni siquiera un evento vencido la hace contar (HU-09, criterio 4).
        registrado("d3", "PROPERTY_CARD", "VEHICLE", null, "VALID", "2026-05-01T09:00:00-05:00");
        vencido("d3", "PROPERTY_CARD", "VEHICLE", "2026-06-20", "2026-06-10T09:00:00-05:00");

        DocumentosEstado e = leer();

        assertThat(e.vencidos()).containsEntry("total", 2L).containsEntry("VEHICLE", 1L).containsEntry("DRIVER", 1L);
        assertThat(e.porVencer()).containsEntry("total", 0L);
    }

    @Test
    void losReemplazadosNoCuentan() {
        registrado("d1", "DRIVER_LICENSE", "DRIVER", "2026-06-20", "VALID", "2026-06-01T09:00:00-05:00");
        assertThat(leer().porVencer()).containsEntry("total", 1L);

        renovado("d2", "d1", "DRIVER_LICENSE", "DRIVER", "2026-08-01", "2026-06-10T09:00:00-05:00");

        // d1 sale (REPLACED) y d2 queda fuera de la ventana: el total baja a 0.
        assertThat(leer().porVencer()).containsEntry("total", 0L).containsEntry("DRIVER", 0L);
        assertThat(jdbc.queryForObject("SELECT status FROM proyeccion_documentos WHERE document_id = 'd1'",
                String.class)).isEqualTo("REPLACED");
        assertThat(jdbc.queryForObject("SELECT status FROM proyeccion_documentos WHERE document_id = 'd2'",
                String.class)).isEqualTo("VALID");
    }

    @Test
    void elEventoMasRecienteDelDocumentoGana() {
        // d1: vence más tarde que su registro; un registro aún más viejo no lo devuelve a VALID.
        registrado("d1", "SOAT", "VEHICLE", "2026-06-01", "VALID", "2026-06-01T09:00:00-05:00");
        vencido("d1", "SOAT", "VEHICLE", "2026-06-01", "2026-06-05T09:00:00-05:00");
        registrado("d1", "SOAT", "VEHICLE", "2026-06-01", "VALID", "2026-05-20T09:00:00-05:00");
        // d2: al revés, un registro posterior al vencimiento lo devuelve a VALID.
        vencido("d2", "DRIVER_LICENSE", "DRIVER", "2026-06-01", "2026-06-01T09:00:00-05:00");
        registrado("d2", "DRIVER_LICENSE", "DRIVER", "2026-06-01", "VALID", "2026-06-10T09:00:00-05:00");

        DocumentosEstado e = leer();

        assertThat(e.vencidos()).containsEntry("total", 1L).containsEntry("VEHICLE", 1L).containsEntry("DRIVER", 0L);
    }

    @Test
    void camposObligatoriosFaltantesOInvalidosSonInvalidos() {
        var sinId = new SobreEvento("e1", "document_registered_event", OffsetDateTime.now(), "document", null,
                json.readTree("""
                        {"document_type":"SOAT","owner_type":"VEHICLE","owner_id":"o1",
                         "expiration_date":"2026-12-31","status":"VALID"}"""));
        var sinAnterior = new SobreEvento("e2", "document_renewed_event", OffsetDateTime.now(), "document", null,
                json.readTree("""
                        {"document_id":"x","document_type":"SOAT","owner_type":"VEHICLE","owner_id":"o1"}"""));
        var estadoDesconocido = new SobreEvento("e3", "document_registered_event", OffsetDateTime.now(), "document",
                null, json.readTree("""
                        {"document_id":"d9","document_type":"SOAT","owner_type":"VEHICLE","owner_id":"o1",
                         "expiration_date":"2026-12-31","status":"BROKEN"}"""));

        assertThatThrownBy(() -> manejador.aplicar(sinId)).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> manejador.aplicar(sinAnterior)).isInstanceOf(MensajeInvalidoException.class);
        assertThatThrownBy(() -> manejador.aplicar(estadoDesconocido)).isInstanceOf(MensajeInvalidoException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM proyeccion_documentos", Long.class)).isZero();
    }

    @Test
    void soloAtiendeLosCuatroEventosDeLaHu() {
        assertThat(manejador.tiposEvento()).containsExactly("document_registered_event",
                "document_expiring_soon_event", "document_expired_event", "document_renewed_event");
        assertThat(manejador.proyeccion()).isEqualTo("proyeccion_documentos");
    }
}
