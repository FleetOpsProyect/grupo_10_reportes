package com.fleetops.reporting.application.fuentes;

/** Identificadores de las llamadas dentro de cada fuente; los comparten integration (quien llama) y kpi (quien lee). */
public final class Consultas {

    /** Listado con page=0&amp;size=1 para leer el bloque summary/resumen (estado actual). */
    public static final String RESUMEN = "resumen";
    /** Conteo de rutas activas: GET /route?estado=EN_CURSO&amp;page=0&amp;size=1. */
    public static final String EN_CURSO = "en_curso";
    /** GET /notifications/status. */
    public static final String ESTADO = "estado";
    /** Respaldo HTTP del período (incidentes, combustible, notificaciones). */
    public static final String PERIODO = "periodo";
    /** Lectura de la base de lectura. */
    public static final String LECTURA = "lectura";

    private Consultas() {
    }

    /** Documentos por vencer de un tipo de dueño (VEHICLE o DRIVER). */
    public static String porVencer(String dueno) {
        return "por_vencer_" + dueno;
    }

    /** Documentos vencidos de un tipo de dueño (VEHICLE o DRIVER). */
    public static String vencidos(String dueno) {
        return "vencidos_" + dueno;
    }
}
