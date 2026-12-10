package com.fleetops.reporting.integration.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.SolicitudConsulta;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogoConsultasHttpTest {

    private final ClienteHttpFuentes cliente = mock(ClienteHttpFuentes.class);
    private final CatalogoConsultasHttp catalogo = new CatalogoConsultasHttp(cliente);

    @Test
    void conElPeriodoCubiertoPorEventosSoloSeConsultaElEstadoActual() {
        var periodo = new PeriodoConsulta(RangoReporte.MES_ACTUAL, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 26), true);

        List<ConsultaHttp> consultas = catalogo.planificar(periodo);

        assertThat(consultas).hasSize(10);
        assertThat(consultas).extracting(ConsultaHttp::fuente)
                .doesNotContain(Fuente.INCIDENTES, Fuente.COMBUSTIBLE);
        assertThat(consultas).extracting(ConsultaHttp::ruta).doesNotContain("/notifications");
    }

    @Test
    void sinCoberturaSeAgreganLosTresRespaldosDelPeriodoConSusFechas() {
        var periodo = new PeriodoConsulta(RangoReporte.PERSONALIZADO, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), false);

        List<ConsultaHttp> consultas = catalogo.planificar(periodo);

        assertThat(consultas).hasSize(13);
        ConsultaHttp incidentes = consultas.stream().filter(c -> c.fuente() == Fuente.INCIDENTES).findFirst().orElseThrow();
        assertThat(incidentes.ruta()).isEqualTo("/incidents");
        assertThat(incidentes.parametros()).containsEntry("reported_from", "2026-10-01T00:00:00-05:00").containsEntry("reported_to", "2026-10-31T23:59:59-05:00");
        ConsultaHttp combustible = consultas.stream().filter(c -> c.fuente() == Fuente.COMBUSTIBLE).findFirst().orElseThrow();
        assertThat(combustible.parametros()).containsEntry("date_from", "2026-10-01T00:00:00-05:00").containsEntry("date_to", "2026-10-31T23:59:59-05:00");
    }

    @Test
    void sinRangoLosRespaldosNoLlevanFechas() {
        List<ConsultaHttp> consultas = catalogo.planificar(PeriodoConsulta.sinRango());

        assertThat(consultas).hasSize(13);
        assertThat(consultas).filteredOn(c -> c.fuente() == Fuente.COMBUSTIBLE)
                .allSatisfy(c -> assertThat(c.parametros()).doesNotContainKeys("date_from", "date_to"));
    }

    @Test
    void configuraTelemetriaConListadoPaginadoYConteoEnCurso() {
        List<ConsultaHttp> consultas = catalogo.planificar(PeriodoConsulta.sinRango());

        assertThat(consultas).filteredOn(c -> c.ruta().equals("/vehicles")).singleElement()
                .satisfies(c -> assertThat(c.parametros()).containsEntry("page", "0").containsEntry("size", "1"));
        assertThat(consultas).filteredOn(c -> c.fuente() == Fuente.ASIGNACIONES).singleElement()
                .satisfies(c -> assertThat(c.parametros()).containsEntry("page", "1").containsEntry("size", "1"));
        assertThat(consultas).filteredOn(c -> c.fuente() == Fuente.MANTENIMIENTO).singleElement()
                .satisfies(c -> assertThat(c.parametros()).containsEntry("page", "1").containsEntry("size", "1"));
        assertThat(consultas).filteredOn(c -> c.fuente() == Fuente.DOCUMENTACION).hasSize(4);

        List<ConsultaHttp> telemetria = consultas.stream().filter(c -> c.fuente() == Fuente.TELEMETRIA).toList();
        assertThat(telemetria).hasSize(2);
        assertThat(telemetria.get(0).id()).isEqualTo(Consultas.RESUMEN);
        assertThat(telemetria.get(0).paginado()).isTrue();
        assertThat(telemetria.get(0).parametros()).containsEntry("page", "0").containsEntry("size", "100");
        assertThat(telemetria.get(1).id()).isEqualTo(Consultas.EN_CURSO);
        assertThat(telemetria.get(1).parametros())
                .containsEntry("estado", "EN_CURSO").containsEntry("page", "0").containsEntry("size", "1");
    }

    @Test
    void propagaCorrelacionYAutorizacionAlEjecutarLasConsultas() throws Exception {
        var periodo = new PeriodoConsulta(RangoReporte.HOY, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 26), true);

        List<SolicitudConsulta> conToken = catalogo.consultas(periodo, "corr-1", "Bearer tok-1");
        conToken.getFirst().accion().call();
        List<SolicitudConsulta> sinToken = catalogo.consultas(periodo, "corr-2");
        sinToken.getFirst().accion().call();

        ConsultaHttp primera = catalogo.planificar(periodo).getFirst();
        verify(cliente).consultar(primera, "corr-1", "Bearer tok-1");
        verify(cliente).consultar(primera, "corr-2", null);
    }
}
