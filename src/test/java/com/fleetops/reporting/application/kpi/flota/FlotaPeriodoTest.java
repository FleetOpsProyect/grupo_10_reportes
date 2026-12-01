package com.fleetops.reporting.application.kpi.flota;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.application.VentanaTiempo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlotaPeriodoTest {

    private static final Instant T0 = Instant.parse("2026-11-01T05:00:00Z");
    private final VentanaTiempo ventana = new VentanaTiempo(T0, T0.plusSeconds(10 * 3600));

    private static Instant h(int horas) {
        return T0.plusSeconds(horas * 3600L);
    }

    @Test
    void calculaElPorcentajeDeTiempoDisponibleYElTopFueraDeServicio() {
        List<TramoEstado> tramos = List.of(
                // V1: 6 h disponible y 4 h bloqueado
                new TramoEstado("V1", "ACTIVE", true, h(0), h(6)),
                new TramoEstado("V1", "BLOCKED", false, h(6), null),
                // V2: empezó antes de la ventana (solo cuentan las 10 h de adentro), 8 h disponible y 2 h en mantenimiento
                new TramoEstado("V2", "ACTIVE", true, h(-5), h(8)),
                new TramoEstado("V2", "IN_MAINTENANCE", false, h(8), h(10)));

        FlotaPeriodo f = FlotaPeriodo.calcular(tramos, ventana);

        // (6 + 8) / 20 = 70 %
        assertThat(f.porcentajeTiempoDisponible()).isEqualTo("70.0%");
        assertThat(f.topFueraDeServicio()).extracting(VehiculoFueraServicio::vehicleId).containsExactly("V1", "V2");
        assertThat(f.topFueraDeServicio().getFirst().horas()).hasToString("4.0");
        assertThat(f.topFueraDeServicio().getFirst().estado()).isEqualTo("BLOCKED");
    }

    @Test
    void elEstadoMasFrecuenteEsElDeMasHoras() {
        FlotaPeriodo f = FlotaPeriodo.calcular(List.of(
                new TramoEstado("V1", "BLOCKED", false, h(0), h(1)),
                new TramoEstado("V1", "IN_MAINTENANCE", false, h(1), h(4))), ventana);

        assertThat(f.topFueraDeServicio().getFirst().estado()).isEqualTo("IN_MAINTENANCE");
        assertThat(f.topFueraDeServicio().getFirst().horas()).hasToString("4.0");
        assertThat(f.porcentajeTiempoDisponible()).isEqualTo("0.0%");
    }

    @Test
    void elTopTieneComoMaximoCincoVehiculos() {
        List<TramoEstado> tramos = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            tramos.add(new TramoEstado("V" + i, "BLOCKED", false, h(0), h(i)));
        }

        FlotaPeriodo f = FlotaPeriodo.calcular(tramos, ventana);

        assertThat(f.topFueraDeServicio()).hasSize(5).first().extracting(VehiculoFueraServicio::vehicleId).isEqualTo("V7");
    }

    @Test
    void sinTramosEnLaVentanaElPorcentajeEsNull() {
        FlotaPeriodo f = FlotaPeriodo.calcular(List.of(new TramoEstado("V1", "ACTIVE", true, h(-10), h(-2))), ventana);

        assertThat(f.porcentajeTiempoDisponible()).isNull();
        assertThat(f.topFueraDeServicio()).isEmpty();
    }
}
