package com.fleetops.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.Fixtures;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class VentanaTiempoTest {

    @Test
    void sinRangoNiFechaDeSuscripcionArrancaDesdeElPrincipio() {
        VentanaTiempo v = VentanaTiempo.de(PeriodoConsulta.sinRango(), Optional.empty(), Fixtures.RELOJ);

        assertThat(v.inicio()).isEqualTo(Instant.EPOCH);
        assertThat(v.fin()).isEqualTo(Fixtures.RELOJ.instant());
        assertThat(v.vacia()).isFalse();
    }

    @Test
    void unRangoQueTerminaHoyNoPasaDeAhora() {
        var hoy = new PeriodoConsulta(RangoReporte.HOY, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 26), true);

        VentanaTiempo v = VentanaTiempo.de(hoy, Optional.empty(), Fixtures.RELOJ);

        assertThat(v.inicio()).isEqualTo(Instant.parse("2026-11-26T05:00:00Z"));
        assertThat(v.fin()).isEqualTo(Fixtures.RELOJ.instant());
    }

    @Test
    void unaVentanaSinDuracionEstaVacia() {
        Instant t = Instant.parse("2026-11-26T05:00:00Z");

        assertThat(new VentanaTiempo(t, t).vacia()).isTrue();
    }

    @Test
    void datosBaseLecturaDevuelveSoloResultadosDelTipoPedido() {
        var datos = new DatosBaseLectura(null, Map.of("flota", "texto"));

        assertThat(datos.resultado("flota", String.class)).contains("texto");
        assertThat(datos.resultado("flota", Integer.class)).isEmpty();
        assertThat(datos.resultado("otra", String.class)).isEmpty();
        assertThat(new DatosBaseLectura(null, null).resultados()).isEmpty();
    }
}
