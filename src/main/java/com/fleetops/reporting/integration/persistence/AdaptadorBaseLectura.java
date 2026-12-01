package com.fleetops.reporting.integration.persistence;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.DatosBaseLectura;
import com.fleetops.reporting.application.fuentes.PuertoBaseLectura;
import com.fleetops.reporting.application.fuentes.SolicitudConsulta;
import com.fleetops.reporting.config.ReportingProperties;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Component;

/**
 * La base de lectura (Neon) como una fuente más del Scatter-Gather, con su propio Circuit Breaker y el mismo
 * timeout (JdbcTemplate "jdbcLectura"). Lee todas las proyecciones para la ventana del período. Si la base
 * no responde, "base_lectura" aparece en fuentes_no_disponibles y los KPIs por HTTP se siguen entregando
 * (HU-02, criterio 12).
 * <p>
 * Todas las proyecciones se leen en una sola transacción de solo lectura REPEATABLE READ: salen de la misma
 * instantánea, así un evento que llega a mitad de la lectura no deja totales y tops inconsistentes entre sí.
 */
@Component
public class AdaptadorBaseLectura implements PuertoBaseLectura {

    public static final String ID_LECTURA = Consultas.LECTURA;

    private final JdbcTemplate jdbc;
    private final List<LectorProyeccion> lectores;
    private final Optional<LocalDate> eventosDesde;
    private final Clock reloj;
    private final TransactionTemplate instantanea;

    @Autowired
    public AdaptadorBaseLectura(@Qualifier("jdbcLectura") JdbcTemplate jdbc, ObjectProvider<LectorProyeccion> lectores,
                                ReportingProperties props,
                                Clock reloj) {
        this(jdbc, lectores.orderedStream().toList(), props.fechaEventosDesde(), reloj);
    }

    AdaptadorBaseLectura(JdbcTemplate jdbc, List<LectorProyeccion> lectores, Optional<LocalDate> eventosDesde,
                         Clock reloj) {
        this.jdbc = jdbc;
        this.lectores = lectores;
        this.eventosDesde = eventosDesde;
        this.reloj = reloj;
        this.instantanea = jdbc.getDataSource() == null ? null : instantanea(jdbc);
    }

    private static TransactionTemplate instantanea(JdbcTemplate jdbc) {
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx;
    }

    @Override
    public SolicitudConsulta consulta(PeriodoConsulta periodo) {
        VentanaTiempo ventana = VentanaTiempo.de(periodo, eventosDesde, reloj);
        return new SolicitudConsulta(Fuente.BASE_LECTURA, ID_LECTURA, () -> leer(ventana));
    }

    DatosBaseLectura leer(VentanaTiempo ventana) {
        return instantanea == null ? leerTodo(ventana) : instantanea.execute(estado -> leerTodo(ventana));
    }

    private DatosBaseLectura leerTodo(VentanaTiempo ventana) {
        OffsetDateTime ultimo = jdbc.queryForObject("SELECT max(occurred_at) FROM eventos_procesados",
                OffsetDateTime.class);
        Map<String, Object> resultados = new LinkedHashMap<>();
        for (LectorProyeccion lector : lectores) {
            resultados.put(lector.clave(), lector.leer(ventana));
        }
        return new DatosBaseLectura(ultimo, resultados);
    }
}
