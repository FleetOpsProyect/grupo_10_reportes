package com.fleetops.reporting.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfiguracionReportesTest {

    @Test
    void elTimeoutDeLecturaSeRedondeaHaciaArribaConMinimoUnSegundo() {
        assertThat(ConfiguracionReportes.segundosTimeout(Duration.ofMillis(500))).isEqualTo(1);
        assertThat(ConfiguracionReportes.segundosTimeout(Duration.ofMillis(3000))).isEqualTo(3);
        assertThat(ConfiguracionReportes.segundosTimeout(Duration.ofMillis(2500))).isEqualTo(3);
        assertThat(ConfiguracionReportes.segundosTimeout(Duration.ZERO)).isEqualTo(1);
    }

    @Test
    void losAliasDevuelvenListaVaciaSiNoEstanConfigurados() {
        AliasResumen alias = AliasResumen.con(Map.of("vehiculos", Map.of("activo", List.of("ACTIVO"))));

        assertThat(alias.de("vehiculos", "activo")).containsExactly("ACTIVO");
        assertThat(alias.de("vehiculos", "otro")).isEmpty();
        assertThat(alias.de("otra_fuente", "activo")).isEmpty();
    }
}
