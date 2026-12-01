package com.fleetops.reporting.application.kpi.incidentes;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.incidentes.IncidentesPeriodo.VehiculoIncidentes;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorIncidentesTest {

    private static final PeriodoConsulta CUBIERTO = new PeriodoConsulta(RangoReporte.MES_ACTUAL,
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), true);
    private static final IncidentesPeriodo BASE = new IncidentesPeriodo(3, 1,
            List.of(new VehiculoIncidentes("V1", 2, 1)));

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorIncidentes calculador = new CalculadorIncidentes();

    private static ResultadosFuentes conBase() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorIncidentes.PROYECCION, BASE)));
        return r;
    }

    @Test
    void conElPeriodoCubiertoCuentaDesdeLosEventos() {
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(conBase(), CUBIERTO, reporte);

        assertThat(reporte.kpi("incidentes_total")).isEqualTo(4L);
        assertThat(reporte.kpi("incidentes_leves")).isEqualTo(3L);
        assertThat(reporte.kpi("incidentes_graves")).isEqualTo(1L);
        assertThat(reporte.kpi("top_vehiculos_incidentes")).isEqualTo(BASE.topVehiculos());
    }

    @Test
    void sinCoberturaUsaTotalYBySeverityDeGetIncidents() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = conBase();
        r.registrarExito(Fuente.INCIDENTES, Consultas.PERIODO, json.readTree("""
                {"content":[],"page":0,"size":1,"total":15,"summary":{"by_severity":{"minor":12,"severe":3}}}"""));

        calculador.calcular(r, periodo, reporte);

        assertThat(reporte.kpi("incidentes_total")).isEqualTo(15L);
        assertThat(reporte.kpi("incidentes_leves")).isEqualTo(12L);
        assertThat(reporte.kpi("incidentes_graves")).isEqualTo(3L);
        assertThat(reporte.kpi("top_vehiculos_incidentes")).isEqualTo(BASE.topVehiculos());
    }

    @Test
    void sinCoberturaYConIncidentesCaidoQuedanEnNull() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = conBase();
        r.registrarFallo(Fuente.INCIDENTES);

        calculador.calcular(r, periodo, reporte);

        assertThat(reporte.kpi("incidentes_total")).isNull();
        assertThat(reporte.kpi("incidentes_graves")).isNull();
    }

    @Test
    void unTotalPositivoSinDesgloseCuentaComoCaidaPeroUnTotalCeroEsValido() {
        var periodo = PeriodoConsulta.sinRango();
        ResultadosFuentes incompleto = new ResultadosFuentes();
        incompleto.registrarExito(Fuente.INCIDENTES, Consultas.PERIODO,
                json.readTree("{\"total\":15,\"summary\":{\"by_severity\":{}}}"));
        var reporte = new ReporteDisponibilidad(periodo, "x");

        calculador.calcular(incompleto, periodo, reporte);

        assertThat(incompleto.codigosNoDisponibles()).containsExactly("incidentes");
        assertThat(reporte.kpi("incidentes_total")).isNull();

        ResultadosFuentes vacio = new ResultadosFuentes();
        vacio.registrarExito(Fuente.INCIDENTES, Consultas.PERIODO,
                json.readTree("{\"total\":0,\"summary\":{\"by_severity\":{}}}"));
        var reporteVacio = new ReporteDisponibilidad(periodo, "x");

        calculador.calcular(vacio, periodo, reporteVacio);

        assertThat(vacio.codigosNoDisponibles()).isEmpty();
        assertThat(reporteVacio.kpi("incidentes_total")).isEqualTo(0L);
        assertThat(reporteVacio.kpi("incidentes_graves")).isEqualTo(0L);
    }

    @Test
    void unConteoNegativoCuentaComoCaida() {
        var periodo = PeriodoConsulta.sinRango();
        for (String cuerpo : new String[] {"{\"total\":-1,\"summary\":{\"by_severity\":{}}}",
                "{\"total\":2,\"summary\":{\"by_severity\":{\"minor\":-1,\"severe\":3}}}"}) {
            ResultadosFuentes r = new ResultadosFuentes();
            r.registrarExito(Fuente.INCIDENTES, Consultas.PERIODO, json.readTree(cuerpo));
            var reporte = new ReporteDisponibilidad(periodo, "x");

            calculador.calcular(r, periodo, reporte);

            assertThat(r.codigosNoDisponibles()).as(cuerpo).containsExactly("incidentes");
            assertThat(reporte.kpi("incidentes_total")).as(cuerpo).isNull();
        }
    }

    @Test
    void unaRespuestaSinBySeverityCuentaComoCaida() {
        var periodo = PeriodoConsulta.sinRango();
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.INCIDENTES, Consultas.PERIODO, json.readTree("{\"total\":15,\"summary\":{}}"));

        calculador.calcular(r, periodo, new ReporteDisponibilidad(periodo, "x"));

        assertThat(r.codigosNoDisponibles()).containsExactly("incidentes");
    }
}
