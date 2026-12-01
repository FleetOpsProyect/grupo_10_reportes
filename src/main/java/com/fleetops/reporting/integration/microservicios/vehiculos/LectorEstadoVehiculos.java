package com.fleetops.reporting.integration.microservicios.vehiculos;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.flota.CalculadorFlota;
import com.fleetops.reporting.application.kpi.flota.FlotaPeriodo;
import com.fleetops.reporting.application.kpi.flota.TramoEstado;
import com.fleetops.reporting.config.AliasResumen;
import com.fleetops.reporting.integration.persistence.LectorProyeccion;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * HU-03 · Lee los tramos de estado que tocan la ventana y calcula el tiempo disponible y el top fuera de servicio.
 * Los tramos en estado de baja no cuentan: un vehículo dado de baja ya no es parte de la flota (igual que en
 * total_flota del estado actual).
 */
@Component
public class LectorEstadoVehiculos implements LectorProyeccion {

    private final JdbcTemplate jdbc;
    private final Set<String> estadosBaja;

    public LectorEstadoVehiculos(@Qualifier("jdbcLectura") JdbcTemplate jdbc, AliasResumen alias) {
        this.jdbc = jdbc;
        this.estadosBaja = alias.de("vehiculos", "baja").stream().map(e -> e.toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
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
        List<TramoEstado> enFlota = tramos.stream()
                .filter(t -> !estadosBaja.contains(t.estado().toUpperCase(Locale.ROOT)))
                .toList();
        return FlotaPeriodo.calcular(enFlota, ventana);
    }
}
