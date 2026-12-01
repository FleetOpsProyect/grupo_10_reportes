package com.fleetops.reporting.application.kpi.alertas;

import java.math.BigDecimal;
import java.util.Map;

/**
 * KPIs del período de la HU-08 que salen de proyeccion_alertas (created_at dentro de la ventana).
 *
 * @param alertasPorSeveridad   alertas distintas (por alert_id) por severidad
 * @param envios                notificaciones por estado de envío (SENT, FAILED, PENDING)
 * @param atencionPorSeveridad  minutos promedio entre la creación y la primera atención de cada alerta, por
 *                              severidad; solo alertas ya atendidas
 * @param atencionGeneral       lo mismo sin separar por severidad; null si ninguna alerta fue atendida
 */
public record AlertasPeriodo(Map<String, Long> alertasPorSeveridad, Map<String, Long> envios,
                             Map<String, BigDecimal> atencionPorSeveridad, BigDecimal atencionGeneral) {
}
