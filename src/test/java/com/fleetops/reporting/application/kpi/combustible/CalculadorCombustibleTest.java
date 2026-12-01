package com.fleetops.reporting.application.kpi.combustible;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.RangoReporte;
import com.fleetops.reporting.application.ReporteDisponibilidad;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.ResultadosFuentes;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo.VehiculoAnomalias;
import com.fleetops.reporting.application.kpi.combustible.CombustiblePeriodo.VehiculoCosto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculadorCombustibleTest {

    private static final PeriodoConsulta CUBIERTO = new PeriodoConsulta(RangoReporte.MES_ACTUAL,
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), true);
    private static final CombustiblePeriodo BASE = new CombustiblePeriodo(new BigDecimal("330000.00"),
            new BigDecimal("20.000"), 1, new BigDecimal("28.50"),
            List.of(new VehiculoCosto("V1", new BigDecimal("330000.00"))), List.of(new VehiculoAnomalias("V1", 1)));

    private final JsonMapper json = JsonMapper.builder().build();
    private final CalculadorCombustible calculador = new CalculadorCombustible();

    private static ResultadosFuentes conBase() {
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.BASE_LECTURA, Consultas.LECTURA,
                new DatosBaseLectura(null, Map.of(CalculadorCombustible.PROYECCION, BASE)));
        return r;
    }

    @Test
    void conElPeriodoCubiertoTodoSaleDeLaBaseDeLectura() {
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");

        calculador.calcular(conBase(), CUBIERTO, reporte);

        assertThat(reporte.kpi("costo_total_combustible")).isEqualTo(new BigDecimal("330000.00"));
        assertThat(reporte.kpi("galones_totales")).isEqualTo(new BigDecimal("20.000"));
        assertThat(reporte.kpi("registros_consumo_anomalo")).isEqualTo(1L);
        assertThat(reporte.kpi("rendimiento_promedio_flota_km_gal")).isEqualTo(new BigDecimal("28.50"));
        assertThat(reporte.kpi("top_vehiculos_costo")).isEqualTo(BASE.topCosto());
        assertThat(reporte.kpi("top_vehiculos_anomalias")).isEqualTo(BASE.topAnomalias());
    }

    @Test
    void sinCoberturaLosTotalesSalenDelSummaryHttpSinRecalcular() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = conBase();
        r.registrarExito(Fuente.COMBUSTIBLE, Consultas.PERIODO, json.readTree("""
                {"content":[],"summary":{"total_cost":165000.00,"total_gallons":10.000,"anomalous_records":0,
                 "total_records":1}}"""));

        calculador.calcular(r, periodo, reporte);

        assertThat(reporte.kpi("costo_total_combustible")).isEqualTo(new BigDecimal("165000.00"));
        assertThat(reporte.kpi("galones_totales")).isEqualTo(new BigDecimal("10.000"));
        assertThat(reporte.kpi("registros_consumo_anomalo")).isEqualTo(0L);
        // Los tops y el rendimiento siguen saliendo de los eventos guardados
        assertThat(reporte.kpi("top_vehiculos_costo")).isEqualTo(BASE.topCosto());
    }

    @Test
    void sinCoberturaYConCombustibleCaidoLosTotalesQuedanEnNull() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = conBase();
        r.registrarFallo(Fuente.COMBUSTIBLE);

        calculador.calcular(r, periodo, reporte);

        assertThat(reporte.kpi("costo_total_combustible")).isNull();
        assertThat(reporte.kpi("registros_consumo_anomalo")).isNull();
        assertThat(reporte.kpi("top_vehiculos_costo")).isEqualTo(BASE.topCosto());
    }

    @Test
    void unSummaryIncompletoCuentaComoFuenteCaida() {
        var periodo = PeriodoConsulta.sinRango();
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.COMBUSTIBLE, Consultas.PERIODO, json.readTree("{\"summary\":{\"total_cost\":1}}"));

        calculador.calcular(r, periodo, new ReporteDisponibilidad(periodo, "x"));

        assertThat(r.codigosNoDisponibles()).containsExactly("combustible");
    }

    @Test
    void unConteoDeAnomaliasConDecimalesCuentaComoCaidaYNoSeTrunca() {
        var periodo = PeriodoConsulta.sinRango();
        var reporte = new ReporteDisponibilidad(periodo, "x");
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarExito(Fuente.COMBUSTIBLE, Consultas.PERIODO, json.readTree(
                "{\"summary\":{\"total_cost\":100.0,\"total_gallons\":2.0,\"anomalous_records\":1.9}}"));

        calculador.calcular(r, periodo, reporte);

        assertThat(r.codigosNoDisponibles()).containsExactly("combustible");
        assertThat(reporte.kpi("registros_consumo_anomalo")).isNull();
    }

    @Test
    void conLaBaseCaidaLosKpisDeEventosQuedanEnNull() {
        var reporte = new ReporteDisponibilidad(CUBIERTO, "x");
        ResultadosFuentes r = new ResultadosFuentes();
        r.registrarFallo(Fuente.BASE_LECTURA);

        calculador.calcular(r, CUBIERTO, reporte);

        assertThat(reporte.kpi("costo_total_combustible")).isNull();
        assertThat(reporte.kpi("rendimiento_promedio_flota_km_gal")).isNull();
    }
}
