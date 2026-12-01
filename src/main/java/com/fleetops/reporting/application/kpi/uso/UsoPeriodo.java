package com.fleetops.reporting.application.kpi.uso;

import java.math.BigDecimal;

/**
 * KPIs del período de la HU-06 que salen de proyeccion_rutas (eventos de Telemetría, G6).
 *
 * @param kmRecorridos            suma de distancia de las rutas cerradas en el rango (finalizadas e interrumpidas)
 * @param rutasIniciadas          rutas que empezaron en el rango
 * @param rutasFinalizadas        rutas terminadas normalmente en el rango
 * @param rutasInterrumpidas      rutas cerradas por interrupción en el rango
 * @param duracionPromedioMinutos duración promedio de las rutas finalizadas en el rango (un decimal); null si no hay
 */
public record UsoPeriodo(BigDecimal kmRecorridos, long rutasIniciadas, long rutasFinalizadas, long rutasInterrumpidas,
                         BigDecimal duracionPromedioMinutos) {
}
