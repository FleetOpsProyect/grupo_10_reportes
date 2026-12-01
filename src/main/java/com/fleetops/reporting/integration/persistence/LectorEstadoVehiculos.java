package com.fleetops.reporting.integration.persistence;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.flota.CalculadorFlota;
import com.fleetops.reporting.application.kpi.flota.FlotaPeriodo;
import com.fleetops.reporting.application.kpi.flota.TramoEstado;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** HU-03 · Lee los tramos de estado que tocan la ventana y calcula el tiempo disponible y el top fuera de servicio. */
@Component
public class LectorEstadoVehiculos implements LectorProyeccion {

    private final JdbcTemplate jdbc;

    public LectorEstadoVehiculos(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String clave() {
        return CalculadorFlota.PROYECCION;
    }

    @Override
    public FlotaPeriodo leer(VentanaTiempo ventana) {
        List<TramoEstado> tramos = jdbc.query(
                "SELECT vehicle_id, status, is_assignable, desde, hasta FROM proyeccion_estado_vehiculo "
                        + "WHERE desde < ? AND (hasta IS NULL OR hasta > ?)",
                (rs, i) -> {
                    OffsetDateTime hasta = rs.getObject("hasta", OffsetDateTime.class);
                    return new TramoEstado(rs.getString("vehicle_id"), rs.getString("status"),
                            rs.getBoolean("is_assignable"), rs.getObject("desde", OffsetDateTime.class).toInstant(),
                            hasta == null ? null : hasta.toInstant());
                },
                ventana.fin().atOffset(ZoneOffset.UTC), ventana.inicio().atOffset(ZoneOffset.UTC));
        return FlotaPeriodo.calcular(tramos, ventana);
    }
}
