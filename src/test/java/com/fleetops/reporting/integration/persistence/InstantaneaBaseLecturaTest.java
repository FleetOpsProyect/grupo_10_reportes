package com.fleetops.reporting.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetops.reporting.Fixtures;
import com.fleetops.reporting.PostgresDePrueba;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Las proyecciones se leen en una misma transacción de solo lectura REPEATABLE READ (misma instantánea). */
class InstantaneaBaseLecturaTest {

    @Test
    void todosLosLectoresCorrenEnUnaTransaccionRepeatableReadDeSoloLectura() throws Exception {
        JdbcTemplate jdbc = PostgresDePrueba.jdbcLimpio();
        LectorProyeccion espia = new LectorProyeccion() {
            @Override
            public String clave() {
                return "transaccion";
            }

            @Override
            public Object leer(VentanaTiempo ventana) {
                return jdbc.queryForObject("SELECT current_setting('transaction_isolation') || '/' "
                        + "|| current_setting('transaction_read_only')", String.class)
                        + "|" + jdbc.queryForObject("SELECT txid_current()", Long.class);
            }
        };
        LectorProyeccion espia2 = new LectorProyeccion() {
            @Override
            public String clave() {
                return "transaccion2";
            }

            @Override
            public Object leer(VentanaTiempo ventana) {
                return jdbc.queryForObject("SELECT txid_current()", Long.class);
            }
        };
        var adaptador = new AdaptadorBaseLectura(jdbc, List.of(espia, espia2), Optional.empty(), Fixtures.RELOJ);

        DatosBaseLectura datos = (DatosBaseLectura) adaptador.consulta(PeriodoConsulta.sinRango()).accion().call();

        String[] partes = datos.resultado("transaccion", String.class).orElseThrow().split("\\|");
        assertThat(partes[0]).startsWith("repeatable read/on");
        // Los dos lectores ven el mismo identificador de transacción: es una sola transacción
        assertThat(datos.resultado("transaccion2", Long.class)).contains(Long.valueOf(partes[1]));
    }
}
