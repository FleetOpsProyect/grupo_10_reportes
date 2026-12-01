package com.fleetops.reporting.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Intervalo [inicio, fin) en el que se leen las proyecciones de la base de lectura.
 * <ul>
 *   <li>Con rango: desde las 00:00 de fecha_desde hasta las 00:00 del día siguiente a fecha_hasta, en hora de
 *       Colombia, sin pasar de ahora.</li>
 *   <li>Sin rango: desde REPORTES_EVENTOS_DESDE (o desde el primer evento guardado) hasta ahora (HU-02, criterio 7).</li>
 * </ul>
 *
 * @param inicio inicio incluido
 * @param fin    fin excluido
 */
public record VentanaTiempo(Instant inicio, Instant fin) {

    public static final ZoneId ZONA = ZoneId.of("America/Bogota");

    public static VentanaTiempo de(PeriodoConsulta periodo, Optional<LocalDate> eventosDesde, Clock reloj) {
        Instant ahora = reloj.instant();
        if (periodo.tieneRango()) {
            Instant ini = periodo.fechaDesde().atStartOfDay(ZONA).toInstant();
            Instant fin = periodo.fechaHasta().plusDays(1).atStartOfDay(ZONA).toInstant();
            return new VentanaTiempo(ini, fin.isAfter(ahora) ? ahora : fin);
        }
        Instant ini = eventosDesde.map(d -> d.atStartOfDay(ZONA).toInstant()).orElse(Instant.EPOCH);
        return new VentanaTiempo(ini, ahora);
    }

    public boolean vacia() {
        return !fin.isAfter(inicio);
    }
}
