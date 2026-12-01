package com.fleetops.reporting.config;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sql.DataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** Beans técnicos del servicio. */
@Configuration
@EnableConfigurationProperties({ReportingProperties.class, AliasResumen.class})
public class ConfiguracionReportes {

    /** Hora de Colombia (GMT-5): con ella se calculan los rangos y fecha_generacion. */
    public static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    /** JdbcTemplate general (escrituras de los consumidores de eventos): sin timeout de consulta. */
    @Bean
    @Primary
    JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    /**
     * JdbcTemplate de las lecturas del reporte: no esperan más que el timeout de una fuente (HU-02, criterio 13).
     * JDBC trabaja en segundos enteros, así que se redondea hacia arriba con un mínimo de 1 s (0 sería sin límite).
     */
    @Bean
    JdbcTemplate jdbcLectura(DataSource dataSource, ReportingProperties props) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.setQueryTimeout(segundosTimeout(props.timeout()));
        return jdbc;
    }

    static int segundosTimeout(Duration timeout) {
        return (int) Math.max(1, (timeout.toMillis() + 999) / 1000);
    }

    @Bean
    Clock reloj() {
        return Clock.system(ZONA_COLOMBIA);
    }

    /**
     * Pool propio para las consultas a las fuentes (Bulkhead): si todas las fuentes están lentas, se ocupan estos
     * hilos y no los de Tomcat, así /health y /readyz siguen respondiendo.
     */
    @Bean(destroyMethod = "shutdown")
    ExecutorService ejecutorFuentes() {
        return Executors.newFixedThreadPool(24, Thread.ofPlatform().name("fuente-", 0).daemon(true).factory());
    }

    /** Cliente HTTP de las fuentes, con su propio pool de conexiones e hilos (no comparte con el resto). */
    @Bean
    HttpClient httpClientFuentes(ReportingProperties props) {
        return HttpClient.newBuilder()
                .connectTimeout(props.timeout())
                .executor(Executors.newFixedThreadPool(8, Thread.ofPlatform().name("http-fuentes-", 0).daemon(true).factory()))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }
}
