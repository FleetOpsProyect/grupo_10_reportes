package com.fleetops.reporting.integration.http;

import com.fleetops.reporting.application.Fuente;
import com.fleetops.reporting.application.PeriodoConsulta;
import com.fleetops.reporting.application.fuentes.Consultas;
import com.fleetops.reporting.application.fuentes.PuertoFuentesHttp;
import com.fleetops.reporting.application.fuentes.SolicitudConsulta;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Qué endpoints se llaman para un período (modelo híbrido, HU-02).
 * <ul>
 *   <li>Estado actual, siempre por HTTP (10 llamadas): Vehículos, Asignaciones, Mantenimiento, 2 de Telemetría
 *       (listado y conteo EN_CURSO), estado de Notificaciones y 4 de Documentación.</li>
 *   <li>Respaldo del período (3 llamadas más), solo sin rango o con un rango que empieza antes de
 *       REPORTES_EVENTOS_DESDE: Incidentes, Combustible y el listado de Notificaciones.</li>
 * </ul>
 */
@Component
public class CatalogoConsultasHttp implements PuertoFuentesHttp {

    public static final String ID_RESUMEN = Consultas.RESUMEN;
    public static final String ID_ESTADO = Consultas.ESTADO;
    public static final String ID_PERIODO = Consultas.PERIODO;
    /** Inicio y fin del día en hora de Colombia, para los filtros que piden fecha y hora ISO 8601 con offset. */
    private static final String INICIO_DIA = "T00:00:00-05:00";
    private static final String FIN_DIA = "T23:59:59-05:00";

    private static final List<String> BLOQUE_RESUMEN = List.of("summary", "resumen");
    private static final List<String> TOTAL_ELEMENTOS = List.of("total_elements");
    private static final List<String> TOTAL_RUTAS = List.of("total", "total_elements");
    private static final String VEHICULO = "VEHICLE";
    private static final String CONDUCTOR = "DRIVER";

    private final ClienteHttpFuentes cliente;

    public CatalogoConsultasHttp(ClienteHttpFuentes cliente) {
        this.cliente = cliente;
    }

    @Override
    public List<SolicitudConsulta> consultas(PeriodoConsulta periodo, String correlationId) {
        return consultas(periodo, correlationId, null);
    }

    @Override
    public List<SolicitudConsulta> consultas(PeriodoConsulta periodo, String correlationId, String authorization) {
        return planificar(periodo).stream()
                .map(c -> new SolicitudConsulta(c.fuente(), c.id(),
                        () -> cliente.consultar(c, correlationId, authorization)))
                .toList();
    }

    /** Las llamadas HTTP que necesita el período, sin ejecutarlas. */
    public List<ConsultaHttp> planificar(PeriodoConsulta periodo) {
        List<ConsultaHttp> consultas = new ArrayList<>();
        // Estado actual (HU-03, HU-04, HU-06, HU-08, HU-09)
        consultas.add(resumen(Fuente.VEHICULOS, "/vehicles", "0"));
        consultas.add(resumen(Fuente.ASIGNACIONES, "/assignment/active", "1"));
        consultas.add(resumen(Fuente.MANTENIMIENTO, "/maintenance", "1"));
        // Telemetría (G6): GET /route responde {contenido, page, size, total} sin summary; acepta summary si se agrega
        consultas.add(new ConsultaHttp(Fuente.TELEMETRIA, ID_RESUMEN, "/route",
                parametros("page", "0", "size", "100"), BLOQUE_RESUMEN, false, true));
        consultas.add(new ConsultaHttp(Fuente.TELEMETRIA, Consultas.EN_CURSO, "/route",
                parametros("estado", "EN_CURSO", "page", "0", "size", "1"), TOTAL_RUTAS, true));
        consultas.add(new ConsultaHttp(Fuente.NOTIFICACIONES, ID_ESTADO, "/notifications/status", Map.of(),
                List.of("critical_alerts_pending"), true));
        for (String dueno : List.of(VEHICULO, CONDUCTOR)) {
            consultas.add(new ConsultaHttp(Fuente.DOCUMENTACION, Consultas.porVencer(dueno), "/documents/expiring-soon",
                    parametros("days", "30", "owner_type", dueno, "page", "0", "size", "1"), TOTAL_ELEMENTOS, true));
            consultas.add(new ConsultaHttp(Fuente.DOCUMENTACION, Consultas.vencidos(dueno), "/documents",
                    parametros("status", "EXPIRED", "owner_type", dueno, "page", "0", "size", "1"), TOTAL_ELEMENTOS, true));
        }
        // Respaldo del período (HU-05, HU-07, HU-08) cuando no lo cubre la base de lectura
        if (!periodo.cubiertoPorEventos()) {
            // Incidentes y Combustible filtran con fecha y hora ISO 8601 (-05:00); Notificaciones con AAAA-MM-DD
            consultas.add(periodo(Fuente.INCIDENTES, "/incidents", "reported_from", "reported_to", periodo, true));
            consultas.add(periodo(Fuente.COMBUSTIBLE, "/fuel_records", "date_from", "date_to", periodo, true));
            consultas.add(periodo(Fuente.NOTIFICACIONES, "/notifications", "date_from", "date_to", periodo, false));
        }
        return consultas;
    }

    private static ConsultaHttp resumen(Fuente fuente, String ruta, String paginaInicial) {
        return new ConsultaHttp(fuente, ID_RESUMEN, ruta, parametros("page", paginaInicial, "size", "1"),
                BLOQUE_RESUMEN, false);
    }

    private static ConsultaHttp periodo(Fuente fuente, String ruta, String paramDesde, String paramHasta,
                                        PeriodoConsulta periodo, boolean conHora) {
        Map<String, String> parametros = parametros("page", "0", "size", "1");
        if (periodo.tieneRango()) {
            parametros.put(paramDesde, periodo.fechaDesde() + (conHora ? INICIO_DIA : ""));
            parametros.put(paramHasta, periodo.fechaHasta() + (conHora ? FIN_DIA : ""));
        }
        return new ConsultaHttp(fuente, ID_PERIODO, ruta, parametros, List.of("summary"), false);
    }

    private static Map<String, String> parametros(String... claveValor) {
        Map<String, String> mapa = new LinkedHashMap<>();
        for (int i = 0; i < claveValor.length; i += 2) {
            mapa.put(claveValor[i], claveValor[i + 1]);
        }
        return mapa;
    }
}
