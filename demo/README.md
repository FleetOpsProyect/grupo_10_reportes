# Demo local completa con mocks — MS Reportes Operativos (Grupo 10)

Demo **100 % local**: la API real + Postgres (base de lectura) + LocalStack (SNS/SQS)
+ **un mock por cada microservicio fuente**. No depende de que los demás equipos tengan
algo desplegado ni de servicios en la nube.

Guion completo, tiempos y troubleshooting: [`DEMO.md`](DEMO.md).

## Prerrequisitos

- Docker + Docker Compose (v2)
- Git

No hace falta Java, Maven ni Node: la API se compila dentro de su imagen.

## Paso a paso

### 1. Clonar y entrar a la rama de la demo

```bash
git clone https://github.com/FleetOpsProyect/grupo_10_reportes.git
cd grupo_10_reportes
git checkout demo/local-completa
```

### 2. Crear el `.env` de la demo

```bash
cp demo/.env.demo.example .env
```

Ese archivo ya trae la configuración correcta para la demo (Postgres local en el
puerto 5433, caché desactivada para ver los eventos en vivo, SQS contra LocalStack).
**No hace falta cambiar nada.**

> Si ya tienes un `.env` (por ejemplo el de `.env.example` apuntando a Neon), guárdalo
> aparte: la demo necesita el suyo propio y luego puedes volver a copiarlo.

### 3. Levantar el stack completo

```bash
export COMPOSE_FILE=docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml
docker compose up --build -d
```

Levanta: API + Postgres local + LocalStack + los 7 mocks (uno por microservicio fuente)
+ el **tablero visual** (`front`).
La primera vez tarda ~1-3 min (compila la imagen de la API).

### 4. Sembrar los eventos de ejemplo

```bash
./demo/sembrar-eventos.sh
```

Publica ~44 eventos (HU-03 a HU-09) en los topics de LocalStack. Es **idempotente**:
se puede correr las veces que quieras.

### 5. Verificar que todo está en verde

```bash
./demo/verificar.sh
```

Comprueba contenedores, `GET /readyz`, que el reporte salga **sin fuentes caídas** y
que las colas queden vacías.

## Links de la demo

Con la API en marcha (`http://localhost:4297`):

| Qué | URL |
|---|---|
| **Tablero visual (front)** | http://localhost:4298 |
| Swagger / contrato OpenAPI | http://localhost:4297/docs |
| Salud | http://localhost:4297/readyz |
| Reporte (mes actual) | http://localhost:4297/reportes/disponibilidad?rango=MES_ACTUAL |
| Reporte (rango inválido → 400) | http://localhost:4297/reportes/disponibilidad?rango=TRIMESTRE |

## La demo en vivo (~3 min)

```bash
./demo/demo.sh
```

Guion paso a paso con pausas (detalle en [`DEMO.md`](DEMO.md)):

1. `GET /readyz` y `/docs` — salud y contrato.
2. `GET /reportes/disponibilidad?rango=MES_ACTUAL` — reporte completo,
   `fuentes_no_disponibles: []`.
3. `./demo/evento-vivo.sh combustible` y reconsultar — **modelo híbrido en vivo**:
   el evento recién publicado (SNS → SQS → proyección) cambia un KPI al instante.
4. `docker stop g10-mock-telemetria` y reconsultar — **resiliencia**: esa fuente cae,
   sus KPIs van a `null` (nunca a 0) y aparece en `fuentes_no_disponibles`; el resto
   sigue completo (Circuit Breaker).
5. `?rango=TRIMESTRE` — contrato de errores: 400 `RANGO_INVALIDO`.

Para el **503 `FUENTES_NO_DISPONIBLES`** (todo caído), apaga mocks y base:

```bash
docker compose stop postgres mock-vehiculos mock-asignaciones mock-mantenimiento \
    mock-telemetria mock-notificaciones mock-incidentes mock-combustible
# ... la siguiente consulta responde 503 ...
docker compose start postgres mock-vehiculos mock-asignaciones mock-mantenimiento \
    mock-telemetria mock-notificaciones mock-incidentes mock-combustible
```

## Cómo está armado

| Archivo | Qué hace |
|---|---|
| `docker-compose.local.yml` | Extensión local: Postgres de la base de lectura (puerto 5433) |
| `demo/docker-compose.demo.yml` | Extiende el compose del repo con 7 mocks y la suscripción de `fleetops_document_events` |
| `demo/mocks/servidor.py` | Mock HTTP con el JSON que la API espera de cada fuente |
| `demo/front/` | Tablero visual (HTML + nginx con proxy hacia la API) en el puerto 4298 |
| `demo/localstack/init-demo-documentos.sh` | Suscribe `fleetops_document_events` → `reporting_queue` (solo en local) |
| `demo/sembrar-eventos.sh` | Publica los eventos de ejemplo con `event_id` fijos (idempotente) |
| `demo/evento-vivo.sh` | Publica UN evento con `occurred_at = ahora` para verlo llegar en vivo |
| `demo/demo.sh` | Guion de la demo, paso a paso, con pausas |
| `demo/verificar.sh` | Chequeo pre-expo: contenedores, `/readyz`, reporte completo, colas vacías |
| `demo/DEMO.md` | Documentación completa: guion hablado, detalles y troubleshooting |

Los mocks son **contenedores separados a propósito**: así se puede apagar solo uno
(paso 4) y ver el Circuit Breaker de esa fuente sin tumbar el resto.

## Troubleshooting rápido

| Problema | Solución |
|---|---|
| `Connection to postgres:5432 refused` | Falta `docker-compose.local.yml` en `COMPOSE_FILE` |
| `fuentes_no_disponibles` trae todas las fuentes | No corriste `sembrar-eventos.sh`, o la API arrancó antes que LocalStack: `docker compose restart reporting-api` |
| El reporte sale parcial solo en Telemetría | Dejaste el mock apagado del paso 4: `docker start g10-mock-telemetria` |
| Puerto 4297 ocupado | Cambia `SERVER_PORT` en `.env` y usa `http://localhost:$SERVER_PORT` |

Más casos en [`DEMO.md`](DEMO.md#troubleshooting).

## Parar la demo

```bash
docker compose down        # para los contenedores (conserva la base)
docker compose down -v     # borra también la base: la próxima vez hay que re-sembrar
unset COMPOSE_FILE         # vuelve al modo normal del repo (sin mocks)
```
