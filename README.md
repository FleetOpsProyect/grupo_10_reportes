# FleetOps · MS Reportes Operativos (Grupo 10)

Microservicio de Reportes Operativos. Expone `GET /reportes/disponibilidad` con los KPIs gerenciales de la flota. Usa un modelo híbrido, solo con endpoints y eventos que ya existen:

- **estado actual por HTTP:** consultas en paralelo a los microservicios (Scatter-Gather con Circuit Breaker);
- **lo que pasó en el período por eventos:** 10 eventos de AWS SNS de 5 topics, recibidos en las colas SQS `reporting_queue` y `reporting_notifications_queue.fifo`, que alimentan una base de lectura propia en PostgreSQL (Neon). Para rangos anteriores a `REPORTES_EVENTOS_DESDE`, el período sale por HTTP como respaldo.

## Stack

| Tema | Herramienta |
|---|---|
| Lenguaje / framework | Java 21 · Spring Boot 4.1 (Spring MVC) |
| Resiliencia | Spring Cloud Circuit Breaker + Resilience4j |
| Mensajería | AWS SDK v2 (SQS) |
| Base de lectura | Neon (PostgreSQL serverless) · Spring Data JPA · Flyway |
| Operación | Actuator en un puerto aparte del de la API (`/health`, `/metrics`) · `/livez` y `/readyz` en el puerto de la API · Micrometer Prometheus · logs JSON |
| Calidad | JUnit 5 · JaCoCo · SonarQube |
| Entrega | Docker · GitHub Actions · GHCR (GitHub Packages) · AWS EC2 |

## Estructura

```
src/main/java/com/fleetops/reporting
├── api/                      Controlador, JSON de error, filtro del X-Correlation-Id, ejemplos OpenAPI
├── application/              Orquestador (ServicioReporte), período, caché y la respuesta del contrato
│   ├── fuentes/              Scatter-Gather con Circuit Breaker por fuente y puertos hacia integration
│   └── kpi/                  Estrategias de cálculo de KPIs (una por HU de indicadores)
├── integration/
│   ├── http/                 Catálogo de llamadas (10 o 13) y cliente HTTP de las fuentes
│   ├── messaging/            Consumidor de las dos colas SQS, sobre del evento, idempotencia y DLQ
│   ├── persistence/          Base de lectura: eventos_procesados y lectura de todas las proyecciones en una instantánea
│   └── microservicios/       Un paquete por microservicio que publica eventos: su manejador y el lector de su proyección
│       ├── vehiculos/        HU-03 · proyeccion_estado_vehiculo
│       ├── mantenimiento/    HU-04 · proyeccion_mantenimiento
│       ├── combustible/      HU-05 · proyeccion_combustible
│       ├── telemetria/       HU-06 · proyeccion_rutas
│       ├── incidentes/       HU-07 · proyeccion_incidentes
│       ├── notificaciones/   HU-08 · proyeccion_alertas
│       └── documentos/       HU-09 · proyeccion_documentos
└── config/                   Propiedades reporting.*, pools propios, cliente SQS y OpenAPI
src/main/resources
├── application.yml           Configuración (variables de entorno o .env en local)
└── db/migration/             Migraciones Flyway
deploy/docker-compose.prod.yml  Compose que usa la EC2
docker/localstack/init-aws.sh   SNS/SQS simulados para desarrollo local
monitoring/                     Prometheus y Grafana para correr en local
```

Cada paquete tiene un `package-info.java` que explica qué va ahí.

## Qué está implementado

- `GET /reportes/disponibilidad` con `rango` opcional (`HOY`, `SEMANA_ACTUAL`, `MES_ACTUAL`, `PERSONALIZADO` con `fecha_desde` y `fecha_hasta`), en hora de Colombia. La respuesta trae siempre todos los campos del contrato, más `periodo`, `fuentes_no_disponibles` y `fecha_generacion`.
- Errores con el JSON común: 400 `RANGO_INVALIDO`, 405 `METODO_NO_PERMITIDO`, 503 `FUENTES_NO_DISPONIBLES` y 500 `ERROR_INTERNO` sin trazas.
- Todas las fuentes se consultan en paralelo, en un pool propio, con timeout y un Circuit Breaker por fuente. Si una falla, sus KPIs van en `null` y aparece en `fuentes_no_disponibles`. Si fallan todas, responde 503.
- Modelo híbrido: si el rango empieza en `REPORTES_EVENTOS_DESDE` o después, el período sale de la base de lectura (6 llamadas HTTP). Si no, salen también los 3 respaldos del período (9 llamadas).
- Consumo de las dos colas con long polling, idempotencia por `event_id` en `eventos_procesados` y DLQ para mensajes inválidos.
- `X-Correlation-Id` y validación interna de `IdToken` JWT RS256 de Cognito (exigiendo rol `FLEET_ADMIN` o `MANAGEMENT` cuando `COGNITO_ISSUER_URI` está configurado; activo por defecto en el perfil `prod`), además de propagación segura hacia las fuentes HTTP, logs en JSON en producción, caché de reportes completos, métricas propias en `/metrics` y contrato OpenAPI en `/docs`.

- **HU-03 · Flota:** disponibilidad de hoy desde `GET /vehicles` y `GET /assignment/active?page=1` (soporta estados en bloque `summary`/`resumen` o bajo `por_estado`/`by_status`, configurable en `reporting.resumen.fuentes`), y tiempo disponible y top 5 fuera de servicio del período desde `vehicle_status_changed_event` (`proyeccion_estado_vehiculo`, con control de orden por `version_number`).
- **HU-04 · Mantenimiento:** órdenes abiertas, preventivas y correctivas, porcentaje preventivo y tiempo medio de reparación desde `GET /maintenance?page=1`; completados del período por tipo y top 5 de vehículos desde `maintenance_completed_event` (`proyeccion_mantenimiento`).
- **HU-05 · Combustible:** costo, galones y registros anómalos del período desde `fuel_record_registered_event` (`proyeccion_combustible`), o desde el `summary` de `GET /fuel_records` como respaldo; top 5 por costo, rendimiento promedio y top 5 por anomalías siempre desde los eventos.
- **HU-06 · Uso de la flota:** distancia total y rutas en curso desde `GET /route` de Telemetría (soporta tanto su contrato paginado `{contenido, total}` + `estado=EN_CURSO` como bloque `summary`/`resumen`), asignaciones pendientes desde `GET /assignment/active`; km del período, rutas iniciadas, finalizadas e interrumpidas y duración promedio desde `route_started_event` y `route_completed_event` de Telemetría (topic `fleetops-eventos`, en `us-east-2` suscrito hacia `reporting_queue`) (`proyeccion_rutas`). Reemplaza al evento de odómetro de Vehículos.
- **HU-07 · Incidentes:** total, leves y graves del período desde `minor_`/`severe_incident_reported_event` (`proyeccion_incidentes`), o desde `total` y `summary.by_severity` de `GET /incidents` como respaldo; top 5 de vehículos siempre desde los eventos.
- **HU-08 · Alertas:** alertas críticas pendientes, alertas por severidad y envíos de hoy desde `GET /notifications/status`; alertas y envíos del período desde los 4 eventos de la cola FIFO (`proyeccion_alertas`, una fila por notificación), o desde el `summary` de `GET /notifications` como respaldo; tiempo promedio de atención por `alert_id`, general y por severidad.
- **HU-09 · Documentos:** por vencer en 30 días y vencidos, de vehículos y conductores, desde `document_registered_event`, `document_expiring_soon_event`, `document_expired_event` y `document_renewed_event` (topic `fleetops_document_events`) (`proyeccion_documentos`, una fila por documento con control de orden por `occurred_at`; estado actual en hora de Colombia, `PROPERTY_CARD` y reemplazados nunca cuentan). Reemplaza a las 4 llamadas HTTP de Documentación. *Pendiente:* para que esos eventos lleguen en local hay que agregar en `docker/localstack/init-aws.sh` la suscripción `suscribir fleetops_document_events "$QUEUE_ARN" document_registered_event document_expiring_soon_event document_expired_event document_renewed_event` (no se agregó para no tocar el script de SQS; en AWS real la suscripción se crea fuera de este repositorio). *Limitación:* G1 todavía no publica `document_renewed_event` ni el paso diario a EXPIRED (HU-DOC-07).

Cada HU de indicadores agrega un `CalculadorKpi` (cálculo), un `LectorProyeccion` (lectura del período) y un `ManejadorEvento` (consumo) con su migración. Los KPIs de las HU que todavía no están salen en `null`, y un evento sin manejador se manda a la DLQ en vez de perderse.

## Base de datos (Neon)

La base de lectura vive en [Neon](https://neon.tech), un PostgreSQL serverless que se suspende cuando no hay consultas. Ni en local ni en la EC2 corre un contenedor de PostgreSQL. El proyecto de Neon tiene dos ramas:

| Rama de Neon | Se usa en | Dónde se configura |
|---|---|---|
| `develop` | Desarrollo local (IDE o `docker compose`) | `.env` en la raíz del proyecto |
| `production` | La EC2 (lo que se despliega desde `main`) | Secretos del environment `production` en GitHub; el deploy genera `~/reporting/.env` |

Para obtener la cadena de conexión: en Neon, entra a **Connect**, elige la rama, activa *Connection pooling* y copia la cadena en formato **JDBC (Java)**. Luego sepárala en tres variables (ver `.env.example`):

```properties
DATABASE_URL=jdbc:postgresql://HOST-pooler/BASE?sslmode=require&channelBinding=require
DATABASE_USER=USUARIO
DATABASE_PASSWORD=CLAVE
```

- **No dejes `user=` ni `password=` dentro de la URL.** Flyway y Hibernate imprimen la URL al arrancar, así que la clave terminaría en los logs (y en CloudWatch).
- El formato `postgresql://USUARIO:CLAVE@HOST/...` que Neon muestra por defecto **no** funciona: la URL tiene que empezar con `jdbc:postgresql://`.

Las tablas las crea Flyway al arrancar, con las migraciones de `src/main/resources/db/migration`.

## Correr en local

```bash
cp .env.example .env
```

Luego llena `DATABASE_*` con los datos de la rama `develop` de Neon. Después tienes dos opciones.

**Desde el IDE o la terminal.** Spring Boot lee el `.env` de la raíz automáticamente:

```bash
./mvnw spring-boot:run
```

**Con Docker.** Levanta la API y LocalStack, que crea `reporting_queue`, `reporting_notifications_queue.fifo`, sus DLQ y los topics a los que nos suscribimos:

```bash
docker compose up --build
```

La API queda en `http://localhost:4297` (salud en `/readyz`). Si tu `.env` es de antes, cambia `SERVER_PORT=3010` por `SERVER_PORT=4297`. Actuator (`/health` y `/metrics`) va en un puerto aparte, definido en `application.yml`.

### Si no arranca

| Error | Causa | Solución |
|---|---|---|
| `'url' must start with "jdbc"` | No existe `.env` en la raíz, le falta `DATABASE_URL` o la cadena no está en formato JDBC | Crear el `.env` a partir de `.env.example`. En IntelliJ, el *Working directory* de la configuración de ejecución debe ser la raíz del proyecto. |
| `Connection to localhost:5432 refused` | `DATABASE_URL` apunta a localhost | Usar la URL de la rama `develop` de Neon. |
| `UnknownHostException` / timeout | Host de Neon mal copiado, o sin internet | Revisar el host en Neon → Connect. |
| `password authentication failed` | `DATABASE_USER` o `DATABASE_PASSWORD` no coinciden con la rama de Neon | Copiarlos de nuevo desde Neon → Connect, de la misma rama que la URL. |

## Ramas y pipelines

```
feature/*  ──PR──►  develop  ──PR──►  main  ──►  EC2
hotfix/*   ─────────────────────PR──►  main
```


| Workflow | Cuándo | Qué hace |
|---|---|---|
| `ci.yml` | PR hacia `develop`, o manual sobre `develop` | `mvn verify` (compilación, pruebas, JaCoCo) + análisis SonarQube. En el PR el Quality Gate bloquea el merge; la ejecución manual (*Actions → CI → Run workflow*) actualiza el Overview de `develop` en SonarCloud |
| `pr-main.yml` | PR hacia `main` | Solo valida que el PR venga de `develop` o `hotfix/*` |
| `deploy.yml` | Push a `main` (merge) o manual | Construye la imagen, la publica en GHCR (GitHub Packages) y la despliega en la EC2 por SSH junto con los exporters (node_exporter y cAdvisor); luego verifica `/readyz` |

### Protección de ramas (Settings → Branches)

- `develop`: requerir PR y el check **CI / Build, pruebas y SonarQube**.
- `main`: requerir PR y el check **PR a main / Validar rama de origen**.

### Secretos y variables

**Del repositorio** (Settings → Secrets and variables → Actions → *Repository secrets*):

| Nombre | Tipo | Para qué |
|---|---|---|
| `SONAR_TOKEN` | secret | Token de análisis de SonarQube Cloud |

**Del environment `production`** (Settings → Environments → `production`). Solo los ve el job de despliegue:

| Nombre | Tipo | Para qué |
|---|---|---|
| `EC2_HOST` | secret | Elastic IP de la EC2 |
| `EC2_USER` | secret | Usuario SSH (`ubuntu`) |
| `EC2_SSH_KEY` | secret | Llave privada SSH (contenido completo del `.pem`) |
| `DATABASE_URL` | secret | URL JDBC de la rama `production` de Neon, **sin** `user=` ni `password=` |
| `DATABASE_USER` | secret | Usuario de esa rama de Neon |
| `DATABASE_PASSWORD` | secret | Clave de esa rama de Neon |
| `REPORTES_TIMEOUT_MS`, `REPORTES_CB_FALLOS`, `REPORTES_CB_ESPERA_S`, `REPORTES_CACHE_TTL_S`, `REPORTES_EVENTOS_DESDE` | variables (opcionales) | Si no se definen, se usan los valores por defecto de `application.yml` |
| `FUENTE_*_URL` (8) | variables (opcionales) | URLs internas de los otros microservicios, a medida que se desplieguen |
| `DOMINIO_API` | variable (opcional) | Dominio del certificado HTTPS de Caddy; por defecto `reportes-ms.isroot.in` |
| `SQS_ENABLED`, `SQS_QUEUE_URL`, `SQS_NOTIFICATIONS_QUEUE_URL`, `AWS_REGION` | variables (opcionales) | Consumo de eventos (cola estándar y cola FIFO), cuando se active |

En cada deploy, `deploy.yml` arma `~/reporting/.env` con estos valores, lo copia a la EC2 con permisos `600` y lo borra del runner. El paso falla con un mensaje claro si falta un secreto de la base de datos o si `DATABASE_URL` trae credenciales. Para cambiar un valor: se edita en GitHub y se relanza el workflow (*Actions → Deploy EC2 → Run workflow*). Nunca se edita el `.env` a mano en la EC2, porque el siguiente deploy lo sobrescribe.

### SonarQube Cloud

El proyecto es [FleetOpsProyect_grupo_10_reportes](https://sonarcloud.io/project/overview?id=FleetOpsProyect_grupo_10_reportes), en la organización `fleetopsproyect-1`. El host, la organización y el `projectKey` están en el `pom.xml`; el pipeline solo necesita el secreto `SONAR_TOKEN`.

Hay que desactivar el **Automatic Analysis** del proyecto (Administration → Analysis Method), porque el análisis lo hace el pipeline. Si quedan los dos activos, el análisis del CI falla.

### Revisión con IA (CodeRabbit)

[CodeRabbit](https://coderabbit.ai) es una GitHub App instalada en la organización, gratis para repos públicos. No reemplaza a SonarCloud: Sonar mide reglas estáticas y cobertura, y CodeRabbit revisa la lógica del cambio y deja comentarios en español. No bloquea el merge.

- Revisa automáticamente cada PR hacia `develop` que no esté en borrador (un borrador se revisa cuando se marca como listo) y los commits nuevos que se suban. Después de varios commits revisados en un mismo PR, CodeRabbit pausa la revisión automática (lo avisa en el PR); se reanuda comentando `@coderabbitai resume` o se pide una revisión puntual con `@coderabbitai review`.
- En un PR se le puede escribir: `@coderabbitai review` (revisa los commits que todavía no revisó; no repite los ya revisados), `@coderabbitai summary` o una pregunta en lenguaje natural.
- La configuración está en `.coderabbit.yaml`: idioma, ramas y reglas por carpeta (KPIs en `null` si falla la fuente, idempotencia de los eventos, migraciones que no se editan).

Antes de fusionar un PR se leen y atienden sus comentarios: se corrige lo que aplica y se responde lo que queda por diseño.

## Observabilidad (Prometheus + Grafana)

**En la EC2 solo corren los exporters**, que son livianos, y **Prometheus y Grafana corren en la máquina de quien monitorea**, que lee la EC2 por su IP (modelo pull). Así no se gasta memoria de producción en el monitoreo.

| Dónde | Servicio | Qué hace |
|---|---|---|
| EC2 | API (Actuator) | Expone `/metrics` y `/health` en un puerto aparte del de la API |
| EC2 | node_exporter | Métricas del host: CPU, RAM, disco y red |
| EC2 | cAdvisor | Métricas de cada contenedor: CPU, memoria, red y disco |
| Local | Prometheus | Recoge las métricas cada 15 s y guarda 15 días (mientras esté encendido) |
| Local | Grafana | Dashboards **FleetOps · Reportes Operativos (G10)** y **Node Exporter Full** (ID 1860), ya provisionados |

Los puertos de los exporters solo se abren en el Security Group para las IPs del equipo.

### Levantar el monitoreo en tu máquina

1. Copia `monitoring/objetivo/host.example.json` a `monitoring/objetivo/host.json` y pon la IP elástica de la EC2. Ese archivo no se sube al repo.
2. Levanta Prometheus y Grafana:

   ```bash
   docker compose -f monitoring/docker-compose.yml up -d
   ```

3. Abre Grafana (`admin`/`admin`; los puertos están en `monitoring/docker-compose.yml`). La fuente de datos y los dashboards ya vienen cargados.
4. Para comprobar que llega a la EC2: en Prometheus, *Status → Targets* debe mostrar `reporting-api`, `node-exporter` y `cadvisor` en **UP**. Si salen DOWN, tu IP no está en el Security Group o cambió.

Para monitorear la API corriendo en local (`docker compose up` en la raíz), pon `"host.docker.internal"` en `host.json`. Los paneles del host y de contenedores quedan vacíos porque en local no corren los exporters.

La configuración está versionada en `monitoring/`: el `prometheus.yml`, la fuente de datos de Grafana y los dashboards en JSON. El dashboard no se edita desde la UI de Grafana: se cambia el JSON en el repo.

#### Memoria en la `t3.small` (2 GiB)

Los límites salen del consumo medido con `docker stats` en la EC2:

| Contenedor | Consumo medido | Límite |
|---|---|---|
| API (JVM con `MaxRAMPercentage=60`) | ~250 MB | 640 MB |
| cAdvisor | ~60 MB (estimado, medir tras el primer despliegue) | 128 MB |
| node_exporter | ~12 MB | 64 MB |

La EC2 tiene además 2 GB de swap como red de seguridad: es más lento que la RAM, pero evita que el kernel mate procesos en un pico. Los logs de Docker rotan en 3 archivos de 10 MB. Para revisar el consumo:

```bash
free -h && docker stats --no-stream
```

Si un contenedor pasa del 85–90 % de su límite, hay que subírselo. Si la RAM total no alcanza, se pasa a `t3.medium` (4 GiB): se detiene la instancia, se cambia el tipo y la Elastic IP se mantiene.


### Preparar la EC2 (una sola vez)

1. **Crear la instancia:** Ubuntu, `t3.small`, 20 GiB gp3, con un key pair (`.pem`). En *Advanced details → User data* va este script, que instala Docker y deja lista la carpeta del despliegue:

   ```bash
   #!/bin/bash
   apt-get update -y
   apt-get install -y docker.io docker-compose-v2 curl
   systemctl enable --now docker
   usermod -aG docker ubuntu
   mkdir -p /home/ubuntu/reporting
   chown ubuntu:ubuntu /home/ubuntu/reporting
   # 2 GB de swap (Ubuntu en EC2 no trae)
   fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
   echo '/swapfile none swap sw 0 0' >> /etc/fstab
   ```

   En una instancia que ya existe, el swap se crea una vez por SSH:

   ```bash
   sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile && echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
   ```

2. **Asignarle una Elastic IP**, para que `EC2_HOST` no cambie al detener e iniciar la instancia.
3. **Configurar el Security Group:**
   - puerto 22 (SSH) desde `0.0.0.0/0`, porque GitHub Actions entra desde IPs que cambian. Solo se accede con la llave `.pem`.
   - puertos 80 y 443 (Caddy) desde `0.0.0.0/0`: son la entrada pública con HTTPS. Caddy usa el 80 para obtener y renovar el certificado.
   - puerto 4297 (API): cerrarlo cuando `https://reportes-ms.isroot.in/livez` responda. Caddy llega a la API por la red interna de Docker.
   - los puertos de monitoreo (métricas de la API, node_exporter y cAdvisor) solo desde las IPs del equipo (`/32`), nunca desde `0.0.0.0/0`. Grafana y Prometheus no corren en la EC2, así que no se abren.
4. **Cargar los secretos del environment `production`** en GitHub (ver la tabla de arriba). El `.env` de la EC2 lo genera el deploy, no se crea a mano.
5. **Rol IAM de la instancia** con `sqs:ReceiveMessage`, `sqs:DeleteMessage` y `sqs:GetQueueAttributes` sobre `reporting_queue` y `reporting_notifications_queue.fifo` (cuando se active el consumo de eventos).

### HTTPS con Caddy

En la EC2, Caddy recibe el tráfico en los puertos 80 y 443 y lo pasa a la API. Pide y renueva solo el certificado de Let's Encrypt para `reportes-ms.isroot.in` (o el dominio de `DOMINIO_API`) y lo guarda en el volumen `caddy-data`, así que no se pierde entre despliegues. La configuración está en `deploy/Caddyfile`.

- La API pública queda en `https://reportes-ms.isroot.in` (por ejemplo `/reportes/disponibilidad`, `/readyz`, `/docs`).
- Actuator (`/health`, `/metrics`) no pasa por Caddy: sigue en su puerto aparte, solo para las IPs del equipo.
- Requisitos: el DNS del dominio apunta a la Elastic IP y el Security Group permite 80 y 443.

### Seguridad de los workflows

- Todas las GitHub Actions están fijadas al **SHA de un commit** (`uses: owner/action@<sha> # vX.Y.Z`), no a una etiqueta. Una etiqueta se puede mover a otro código; un SHA no. SonarCloud lo exige: una action sin SHA baja el *Security Rating* y rompe el Quality Gate.
- **Dependabot** (`.github/dependabot.yml`) revisa cada semana si hay versiones nuevas y abre un PR hacia `develop` con el SHA actualizado. Los PR de Dependabot no reciben los secretos normales del repo, así que para que su CI pase hay que cargar `SONAR_TOKEN` también en *Settings → Secrets and variables → Dependabot*.
- Dentro de un `run:` no se usa `${{ … }}` directamente: los valores entran por `env:`, para evitar inyección de comandos.
