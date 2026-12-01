package com.fleetops.reporting.application.kpi.flota;

import com.fleetops.reporting.application.VentanaTiempo;
import com.fleetops.reporting.application.kpi.Formato;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * KPIs del período de la HU-03 que salen de proyeccion_estado_vehiculo.
 *
 * @param porcentajeTiempoDisponible horas asignables / horas totales × 100 ("87.5%"); null si ningún vehículo tiene
 *                                   tramos en el rango (no hay con qué calcularlo)
 * @param topFueraDeServicio         los 5 vehículos con más horas no asignables
 */
public record FlotaPeriodo(String porcentajeTiempoDisponible, List<VehiculoFueraServicio> topFueraDeServicio) {

    static final int TOP = 5;

    /** Calcula los KPIs recortando cada tramo a la ventana (HU-03, criterios 7 y 8). */
    public static FlotaPeriodo calcular(List<TramoEstado> tramos, VentanaTiempo ventana) {
        double totalSegundos = 0;
        double asignablesSegundos = 0;
        Map<String, Double> fueraPorVehiculo = new HashMap<>();
        Map<String, Map<String, Double>> fueraPorEstado = new HashMap<>();
        for (TramoEstado t : tramos) {
            double segundos = segundosDentro(t, ventana);
            if (segundos <= 0) {
                continue;
            }
            totalSegundos += segundos;
            if (t.asignable()) {
                asignablesSegundos += segundos;
            } else {
                fueraPorVehiculo.merge(t.vehicleId(), segundos, Double::sum);
                fueraPorEstado.computeIfAbsent(t.vehicleId(), v -> new HashMap<>()).merge(t.estado(), segundos, Double::sum);
            }
        }
        String porcentaje = totalSegundos == 0 ? null : Formato.porcentaje(asignablesSegundos, totalSegundos, 1);
        List<VehiculoFueraServicio> top = fueraPorVehiculo.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(TOP)
                .map(e -> new VehiculoFueraServicio(e.getKey(), Formato.redondear(e.getValue() / 3600, 1),
                        estadoMasFrecuente(fueraPorEstado.get(e.getKey()))))
                .toList();
        return new FlotaPeriodo(porcentaje, top);
    }

    private static double segundosDentro(TramoEstado t, VentanaTiempo v) {
        Instant ini = t.desde().isAfter(v.inicio()) ? t.desde() : v.inicio();
        Instant hastaTramo = t.hasta() == null ? v.fin() : t.hasta();
        Instant fin = hastaTramo.isBefore(v.fin()) ? hastaTramo : v.fin();
        return fin.isAfter(ini) ? Duration.between(ini, fin).toMillis() / 1000.0 : 0;
    }

    private static String estadoMasFrecuente(Map<String, Double> porEstado) {
        // Más horas gana; con empate, el primero en orden alfabético (resultado estable)
        Comparator<Map.Entry<String, Double>> orden = Map.Entry.<String, Double>comparingByValue()
                .thenComparing(Map.Entry::getKey, Comparator.reverseOrder());
        return porEstado.entrySet().stream().max(orden).map(Map.Entry::getKey).orElse(null);
    }
}
