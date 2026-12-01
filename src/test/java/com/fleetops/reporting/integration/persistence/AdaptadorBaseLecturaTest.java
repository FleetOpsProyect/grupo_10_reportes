package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.reporting.Fixtures;
import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class AdaptadorBaseLecturaTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AtomicReference<VentanaTiempo> ventanaRecibida = new AtomicReference<>();
    private final LectorProyeccion lector = new LectorProyeccion() {
        @Override
        public String clave() {
            return "prueba";
        }

        @Override
        public Object leer(VentanaTiempo ventana) {
            ventanaRecibida.set(ventana);
            return 42;
        }
    };
    private final AdaptadorBaseLectura adaptador = new AdaptadorBaseLectura(jdbc, List.of(lector),
            Optional.of(LocalDate.of(2026, 11, 1)), Fixtures.RELOJ);

    @Test
    void esLaFuenteBaseLecturaYJuntaElResultadoDeCadaProyeccion() throws Exception {
        OffsetDateTime ultimo = OffsetDateTime.parse("2026-11-26T09:00:00-05:00");
        when(jdbc.queryForObject(anyString(), eq(OffsetDateTime.class))).thenReturn(ultimo);

        var solicitud = adaptador.consulta(PeriodoConsulta.sinRango());
        DatosBaseLectura datos = (DatosBaseLectura) solicitud.accion().call();

        assertThat(solicitud.fuente()).isEqualTo(Fuente.BASE_LECTURA);
        assertThat(datos.ultimoEventoAplicado()).isEqualTo(ultimo);
        assertThat(datos.resultado("prueba", Integer.class)).contains(42);
        // Sin rango: desde REPORTES_EVENTOS_DESDE (00:00 en Colombia) hasta ahora
        assertThat(ventanaRecibida.get().inicio()).isEqualTo(Instant.parse("2026-11-01T05:00:00Z"));
        assertThat(ventanaRecibida.get().fin()).isEqualTo(Fixtures.RELOJ.instant());
    }

    @Test
    void conRangoLaVentanaVaDeLaFechaDesdeHastaElDiaSiguienteSinPasarDeAhora() throws Exception {
        var periodo = new PeriodoConsulta(RangoReporte.PERSONALIZADO, LocalDate.of(2026, 11, 10),
                LocalDate.of(2026, 11, 12), true);

        adaptador.consulta(periodo).accion().call();

        assertThat(ventanaRecibida.get()).isEqualTo(new VentanaTiempo(Instant.parse("2026-11-10T05:00:00Z"),
                Instant.parse("2026-11-13T05:00:00Z")));
    }

    @Test
    void siLaBaseNoRespondeLaLlamadaFalla() {
        when(jdbc.queryForObject(anyString(), eq(OffsetDateTime.class)))
                .thenThrow(new DataAccessResourceFailureException("Neon no responde"));

        var solicitud = adaptador.consulta(PeriodoConsulta.sinRango());

        assertThatThrownBy(() -> solicitud.accion().call()).isInstanceOf(DataAccessResourceFailureException.class);
    }
}
