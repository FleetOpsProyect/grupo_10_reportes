package com.fleetops.reporting.application;

import com.fleetops.reporting.config.ReportingProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Caché opcional de reportes completos (HU-01, criterio 11): dura REPORTES_CACHE_TTL_S y la clave incluye el
 * rango y la huella SHA-256 del token Authorization, para no entregar en caché respuestas obtenidas con otro
 * token o sin credenciales. Un reporte parcial nunca se guarda. Con TTL 0 no guarda nada.
 */
@Component
public class CacheReportes {

    private static final int MAX_ENTRADAS = 256;

    private record Entrada(ReporteDisponibilidad reporte, long expiraNanos) {
    }

    private final Map<String, Entrada> entradas = new ConcurrentHashMap<>();
    private final Duration ttl;
    private final LongSupplier relojNanos;

    @Autowired
    public CacheReportes(ReportingProperties props) {
        this(props.cacheTtl(), System::nanoTime);
    }

    CacheReportes(Duration ttl, LongSupplier relojNanos) {
        this.ttl = ttl;
        this.relojNanos = relojNanos;
    }

    public Optional<ReporteDisponibilidad> buscar(PeriodoConsulta periodo) {
        return buscar(periodo, null);
    }

    public Optional<ReporteDisponibilidad> buscar(PeriodoConsulta periodo, String authorization) {
        if (!activa()) {
            return Optional.empty();
        }
        String clave = clave(periodo, authorization);
        Entrada entrada = entradas.get(clave);
        if (entrada == null) {
            return Optional.empty();
        }
        if (relojNanos.getAsLong() - entrada.expiraNanos() >= 0) {
            entradas.remove(clave, entrada);
            return Optional.empty();
        }
        return Optional.of(entrada.reporte());
    }

    public void guardar(PeriodoConsulta periodo, ReporteDisponibilidad reporte) {
        guardar(periodo, null, reporte);
    }

    public void guardar(PeriodoConsulta periodo, String authorization, ReporteDisponibilidad reporte) {
        if (!activa() || !reporte.esCompleto()) {
            return;
        }
        long ahora = relojNanos.getAsLong();
        if (entradas.size() >= MAX_ENTRADAS) {
            entradas.entrySet().removeIf(e -> ahora - e.getValue().expiraNanos() >= 0);
            if (entradas.size() >= MAX_ENTRADAS) {
                entradas.clear();
            }
        }
        entradas.put(clave(periodo, authorization), new Entrada(reporte, ahora + ttl.toNanos()));
    }

    private static String clave(PeriodoConsulta periodo, String authorization) {
        if (authorization == null || authorization.isBlank()) {
            return periodo.claveCache() + "|anon";
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(authorization.getBytes(StandardCharsets.UTF_8));
            return periodo.claveCache() + "|" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private boolean activa() {
        return !ttl.isZero() && !ttl.isNegative();
    }
}
