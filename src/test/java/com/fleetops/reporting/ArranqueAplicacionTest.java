package com.fleetops.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Arranque completo de la aplicación contra PostgreSQL real: valida que todos los beans se crean, que Flyway aplica
 * las migraciones y que Hibernate las valida, y hace una petición de punta a punta. Las fuentes HTTP apuntan a un
 * puerto cerrado, así que responden como caídas y solo la base de lectura contesta.
 */
@SpringBootTest(properties = {
        "management.server.port=",
        "reporting.timeout=1500ms",
        "reporting.cache-ttl=0s",
        "reporting.sqs.enabled=false",
        // Aísla del REPORTES_EVENTOS_DESDE del .env local: sin esto HOY queda cubierto por eventos, solo se
        // consultan 6 fuentes HTTP y el conteo de fuentes caídas falla solo en local (en CI no hay .env).
        "reporting.eventos-desde=",
        "reporting.fuentes.vehiculos=http://127.0.0.1:9",
        "reporting.fuentes.asignaciones=http://127.0.0.1:9",
        "reporting.fuentes.mantenimiento=http://127.0.0.1:9",
        "reporting.fuentes.telemetria=http://127.0.0.1:9",
        "reporting.fuentes.notificaciones=http://127.0.0.1:9",
        "reporting.fuentes.incidentes=http://127.0.0.1:9",
        "reporting.fuentes.combustible=http://127.0.0.1:9"})
@AutoConfigureMockMvc
class ArranqueAplicacionTest {

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        PostgreSQLContainer c = PostgresDePrueba.contenedor();
        registro.add("DATABASE_URL", c::getJdbcUrl);
        registro.add("DATABASE_USER", c::getUsername);
        registro.add("DATABASE_PASSWORD", c::getPassword);
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void arrancaYRespondeConLaBaseDeLecturaAunqueLasFuentesHttpEstenCaidas() throws Exception {
        mvc.perform(get("/reportes/disponibilidad").param("rango", "HOY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fuentes_no_disponibles.length()").value(7))
                .andExpect(jsonPath("$.periodo.rango").value("HOY"))
                .andExpect(jsonPath("$.total_flota").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.documentos_por_vencer_30d.total").value(0))
                .andExpect(jsonPath("$.documentos_vencidos.total").value(0));
    }
}
