package com.fleetops.reporting.integration.messaging;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Base de los manejadores que escriben en una proyección de la base de lectura: guarda el JdbcTemplate, los
 * event_type que atiende y el nombre de la tabla. Cada subclase solo implementa {@link #aplicar(SobreEvento)}.
 */
public abstract class ManejadorProyeccion implements ManejadorEvento {

    protected final JdbcTemplate jdbc;
    private final String proyeccion;
    private final List<String> tipos;

    /**
     * @param jdbc       acceso a la base de lectura (dentro de la transacción de {@link ProcesadorEventos})
     * @param proyeccion tabla que actualiza, por ejemplo proyeccion_combustible
     * @param tipos      event_type que atiende; el primero es el nombre principal
     */
    protected ManejadorProyeccion(JdbcTemplate jdbc, String proyeccion, String... tipos) {
        this.jdbc = jdbc;
        this.proyeccion = proyeccion;
        this.tipos = List.of(tipos);
    }

    @Override
    public final String tipoEvento() {
        return tipos.getFirst();
    }

    @Override
    public final List<String> tiposEvento() {
        return tipos;
    }

    @Override
    public final String proyeccion() {
        return proyeccion;
    }
}
