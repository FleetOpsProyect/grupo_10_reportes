package com.fleetops.reporting;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * PostgreSQL efímero (Testcontainers) compartido por todas las pruebas que tocan la base de lectura. Arranca una
 * sola vez, aplica las migraciones de Flyway igual que en Neon y se apaga al terminar la JVM. Si no hay Docker
 * (por ejemplo en un equipo sin Docker Desktop), las pruebas que lo usan se saltan en vez de fallar.
 */
public final class PostgresDePrueba {

    private static PostgreSQLContainer contenedor;

    private PostgresDePrueba() {
    }

    public static synchronized PostgreSQLContainer contenedor() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker no está disponible");
        if (contenedor == null) {
            contenedor = new PostgreSQLContainer("postgres:17-alpine");
            contenedor.start();
            Flyway.configure().dataSource(dataSource()).locations("classpath:db/migration").load().migrate();
        }
        return contenedor;
    }

    public static DataSource dataSource() {
        PostgreSQLContainer c = contenedor;
        return new DriverManagerDataSource(c.getJdbcUrl(), c.getUsername(), c.getPassword());
    }

    /** JdbcTemplate sobre una base limpia: borra los datos de las proyecciones antes de cada prueba. */
    public static JdbcTemplate jdbcLimpio() {
        contenedor();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource());
        jdbc.execute("""
                DO $$ DECLARE t text; BEGIN
                  FOR t IN SELECT tablename FROM pg_tables WHERE schemaname = 'public'
                           AND tablename <> 'flyway_schema_history' LOOP
                    EXECUTE 'TRUNCATE TABLE ' || quote_ident(t) || ' CASCADE';
                  END LOOP;
                END $$""");
        return jdbc;
    }
}
