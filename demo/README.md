# Demo local completa con mocks — MS Reportes Operativos (Grupo 10)

Demo **100 % local**: la API real + Postgres (base de lectura) + LocalStack (SNS/SQS)
+ **un mock por cada microservicio fuente**. No depende de que los demás equipos tengan
algo desplegado ni de servicios en la nube.

Guion completo, tiempos y troubleshooting: [`DEMO.md`](DEMO.md).

## Qué muestra la demo

Seis momentos, en este orden, cada uno respaldando una diapositiva de la presentación
(`demo/presentacion/`):

| # | Momento | Qué demuestra | Slide |
|---|---|---|---|
| 1 | `GET /readyz` + `/docs` | Salud del servicio y contrato OpenAPI publicado | 6 |
| 2 | `GET /reportes/disponibilidad?rango=MES_ACTUAL` | Reporte completo: `fuentes_no_disponibles: []`, todos los KPIs poblados | 2, 7 |
| 3 | `./demo/evento-vivo.sh combustible` + reconsulta | **Modelo híbrido en vivo**: el evento (SNS → SQS → proyección) cambia un KPI al instante | 3, 4 |
| 4 | `docker stop g10-mock-telemetria` + reconsulta | **Resiliencia**: esa fuente cae, sus KPIs van a `null` (nunca a 0), el resto sale completo | 5 |
| 5 | `?rango=TRIMESTRE` | Contrato de errores: 400 `RANGO_INVALIDO` con JSON común | 6 |
| 6 | Tablero visual en `localhost:4298` | Los mismos KPIs consumidos por el endpoint, en tarjetas con indicador de fuentes | 9 |

El paso 6 (503 con todo caído) es opcional y está más abajo.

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

## La demo en vivo (~3 min), paso a paso con salidas esperadas

```bash
./demo/demo.sh
```

`demo.sh` ejecuta los 5 pasos con pausas. A mano, y con lo que debería salir en cada uno:

**Paso 1 · Salud y contrato**

```bash
curl http://localhost:4297/readyz          # → {"estado":"ok", ...}
open http://localhost:4297/docs            # → Swagger con el GET /reportes/disponibilidad
```

**Paso 2 · Reporte completo**

```bash
curl "http://localhost:4297/reportes/disponibilidad?rango=MES_ACTUAL"
```

```json
{
  "periodo": { "rango": "MES_ACTUAL", "fecha_desde": "2026-12-01",
               "fecha_hasta": "2026-12-10", "cubierto_por_eventos": true },
  "fuentes_no_disponibles": [],
  "total_flota": 47,
  "porcentaje_disponibilidad_flota": "51.1%",
  ...
}
```

También se ve en el tablero: http://localhost:4298 (banner en verde, 7/7 fuentes).

**Paso 3 · Evento en vivo (modelo híbrido)**

```bash
./demo/evento-vivo.sh combustible    # publica un tanqueo de 150.00 USD con occurred_at = ahora
curl "http://localhost:4297/reportes/disponibilidad?rango=MES_ACTUAL"
```

Un KPI cambia al instante (caché desactivada en la demo):

```text
costo_total_combustible:  585.05  →  735.05     (+150.00)
galones_totales:           147.5   →  185.0
```

> Los valores absolutos dependen de cuántas veces corriste `evento-vivo.sh`; lo que
> importa para la expo es el **salto de +150.00** antes/después.

**Paso 4 · Resiliencia (una fuente cae)**

```bash
docker stop g10-mock-telemetria
curl "http://localhost:4297/reportes/disponibilidad?rango=MES_ACTUAL"
```

```json
"fuentes_no_disponibles": ["telemetria"]
```

Los KPIs de Telemetría (`distancia_total_recorrida_km`, `rutas_en_curso`, …) salen en
**`null`** y el resto del reporte sigue completo (Circuit Breaker). Recuperación:

```bash
docker start g10-mock-telemetria
# El Circuit Breaker queda abierto hasta 30 s: espera ese tiempo y verificar.sh vuelve a verde
```

**Paso 5 · Contrato de errores (400)**

```bash
curl "http://localhost:4297/reportes/disponibilidad?rango=TRIMESTRE"
```

```json
{
  "codigo": "RANGO_INVALIDO",
  "mensaje": "El rango 'TRIMESTRE' no existe. Valores aceptados: HOY, SEMANA_ACTUAL, MES_ACTUAL o PERSONALIZADO",
  "timestamp": "2026-12-10T02:18:03-05:00",
  "ruta": "/reportes/disponibilidad",
  "correlation_id": "11e387de-6819-4953-8667-08dc09eae2d5"
}
```

**Paso 6 (opcional) · 503 con todo caído**

Apaga mocks y base; la siguiente consulta responde 503 `FUENTES_NO_DISPONIBLES`, y
con `start` vuelve todo:

```bash
docker compose stop postgres mock-vehiculos mock-asignaciones mock-mantenimiento \
    mock-telemetria mock-notificaciones mock-incidentes mock-combustible
# ... la siguiente consulta responde 503 ...
docker compose start postgres mock-vehiculos mock-asignaciones mock-mantenimiento \
    mock-telemetria mock-notificaciones mock-incidentes mock-combustible
```

## Presentación y guiones

Todo vive en [`demo/presentacion/`](presentacion/):

| Archivo | Qué es |
|---|---|
| `G10_presentacion.pptx` | Presentación de la expo: **10 diapositivas, notas del ponente en todas**, 2 capturas reales en la 9 |
| `GUION_LECTURA.md` | Guion en **texto corrido para leer** (~9 min), sin indicaciones de escena |
| `GUION.md` | Guion estructurado por diapositiva con tiempos, qué pulsar en cada momento y qué decir |
| `generar_presentacion.py` | Regenera el `.pptx` (lee las capturas de `capturas/`) |
| `capturas/dashboard.png`, `capturas/swagger.png` | Capturas del tablero y de `/docs` incrustadas en la slide 9 |

Regenerar la presentación tras tocar algo (solo hace falta Python con `python-pptx`):

```bash
python3 demo/presentacion/generar_presentacion.py
cp demo/presentacion/G10_presentacion.pptx <carpeta-de-entrega>/
```

**Sincronía:** el guion está escrito sobre las 10 diapositivas actuales; si cambias el
`.pptx`, revisa `GUION_LECTURA.md` y `GUION.md`.

## Checklist pre-expo (10 minutos antes)

```bash
cd grupo_10_reportes
export COMPOSE_FILE=docker-compose.yml:docker-compose.local.yml:demo/docker-compose.demo.yml
docker compose down -v          # arranque limpio desde cero
docker compose up --build -d
./demo/sembrar-eventos.sh
./demo/verificar.sh             # debe terminar en verde: "Demo lista."
```

Abrir en el navegador (pestañas preparadas):

1. http://localhost:4298 — tablero (slide 9)
2. http://localhost:4297/docs — contrato (slide 6)
3. La presentación en modo presentador (con las notas visibles para ti)

Y practicar una vez el flujo sin pausas: `PAUSA=0 ./demo/demo.sh`.

> **Entorno:** la demo es **local**. El entorno desplegado
> (`https://reportes-ms.isroot.in`) exige IdToken JWT de Cognito en `/reportes/**`
> (responde 401 sin token): no usarlo para la expo.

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
| `demo/presentacion/` | Presentación `.pptx`, guiones y capturas de la expo |
| `demo/DEMO.md` | Documentación completa: guion hablado, detalles y troubleshooting |

Los mocks son **contenedores separados a propósito**: así se puede apagar solo uno
(paso 4) y ver el Circuit Breaker de esa fuente sin tumbar el resto.

## Troubleshooting rápido

| Problema | Solución |
|---|---|
| `Connection to postgres:5432 refused` | Falta `docker-compose.local.yml` en `COMPOSE_FILE` |
| `fuentes_no_disponibles` trae todas las fuentes | No corriste `sembrar-eventos.sh`, o la API arrancó antes que LocalStack: `docker compose restart reporting-api` |
| El reporte sale parcial solo en Telemetría | Dejaste el mock apagado del paso 4: `docker start g10-mock-telemetria` |
| Tras el paso 4, `verificar.sh` sigue fallando ~30 s | Es el Circuit Breaker abierto esperando: espera 30 s y vuelve a correrlo |
| Producción (`reportes-ms.isroot.in`) devuelve 401 | Esperado: exige IdToken JWT de Cognito. La expo se hace en local |
| Puerto 4297 ocupado | Cambia `SERVER_PORT` en `.env` y usa `http://localhost:$SERVER_PORT` |

Más casos en [`DEMO.md`](DEMO.md#troubleshooting).

## Parar la demo

```bash
docker compose down        # para los contenedores (conserva la base)
docker compose down -v     # borra también la base: la próxima vez hay que re-sembrar
unset COMPOSE_FILE         # vuelve al modo normal del repo (sin mocks)
```
