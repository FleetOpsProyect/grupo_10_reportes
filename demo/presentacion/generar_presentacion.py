#!/usr/bin/env python3
"""Genera la presentacion del Grupo 10 en PowerPoint (G10_presentacion.pptx).

Uso:  python3 demo/presentacion/generar_presentacion.py
Salida: G10_presentacion.pptx en el mismo directorio.

Diez diapositivas para una expo de 7-10 minutos (solo tecnico). Los bullets
llevan el tiempo sugerido en el titulo de cada seccion; las notas del ponente
tienen el guion hablado.
"""
import os
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.util import Emu, Pt

AZUL = RGBColor(0x0F, 0x2B, 0x46)       # fondo oscuro
AZUL_CLARO = RGBColor(0x1B, 0x4F, 0x72)
ACENTO = RGBColor(0x00, 0xB8, 0xD4)     # cian para destacar
BLANCO = RGBColor(0xFF, 0xFF, 0xFF)
GRIS = RGBColor(0xD9, 0xDC, 0xE0)
VERDE = RGBColor(0x2E, 0xCC, 0x71)
NARANJA = RGBColor(0xF3, 0x9C, 0x12)

prs = Presentation()
prs.slide_width = Emu(12192000)   # 16:9
prs.slide_height = Emu(6858000)
ANCHO = prs.slide_width
ALTO = prs.slide_height


def fondo(slide, color=AZUL):
    slide.background.fill.solid()
    slide.background.fill.fore_color.rgb = color


def cuadro(slide, left, top, width, height, color):
    from pptx.enum.shapes import MSO_SHAPE
    forma = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, left, top, width, height)
    forma.fill.solid()
    forma.fill.fore_color.rgb = color
    linea = forma.line
    linea.fill.background()
    forma.shadow.inherit = False
    return forma


def texto(slide, left, top, width, height, cadena, tam=18, color=BLANCO,
          negrita=False, alinear=PP_ALIGN.LEFT, fuente="Calibri"):
    caja = slide.shapes.add_textbox(left, top, width, height)
    marco = caja.text_frame
    marco.word_wrap = True
    par = marco.paragraphs[0]
    par.alignment = alinear
    run = par.add_run()
    run.text = cadena
    run.font.size = Pt(tam)
    run.font.bold = negrita
    run.font.color.rgb = color
    run.font.name = fuente
    return caja


def bullets(slide, left, top, width, height, items, tam=17, color=BLANCO, sangria=0):
    """items: lista de (texto, nivel) o (texto, nivel, color)."""
    caja = slide.shapes.add_textbox(left, top, width, height)
    marco = caja.text_frame
    marco.word_wrap = True
    for i, item in enumerate(items):
        cadena, nivel = item[0], item[1]
        tono = item[2] if len(item) > 2 else color
        par = marco.paragraphs[0] if i == 0 else marco.add_paragraph()
        par.level = nivel
        par.space_after = Pt(7)
        run = par.add_run()
        prefijo = "" if nivel == 0 and cadena.startswith("▪") else ("• " if nivel == 0 else "– ")
        run.text = prefijo + cadena
        run.font.size = Pt(tam if nivel == 0 else tam - 2)
        run.font.color.rgb = tono
        run.font.name = "Calibri"
        par.alignment = PP_ALIGN.LEFT
    return caja


def titulo_diapositiva(slide, titulo, seccion=None):
    cuadro(slide, 0, 0, ANCHO, Emu(1200000), AZUL_CLARO)
    cuadro(slide, 0, Emu(1200000), ANCHO, Emu(46000), ACENTO)
    texto(slide, Emu(500000), Emu(250000), Emu(11000000), Emu(800000),
          titulo, tam=32, negrita=True)
    if seccion:
        texto(slide, Emu(9600000), Emu(300000), Emu(2100000), Emu(500000),
              seccion, tam=14, color=ACENTO, alinear=PP_ALIGN.RIGHT)


def notas(slide, cadena):
    slide.notes_slide.notes_text_frame.text = cadena


def nueva(color=AZUL):
    slide = prs.slides.add_slide(prs.slide_layouts[6])  # en blanco
    fondo(slide, color)
    return slide


# ---------------------------------------------------------------------------
# 1 · Portada
# ---------------------------------------------------------------------------
s = nueva()
cuadro(s, 0, Emu(2400000), ANCHO, Emu(140000), ACENTO)
texto(s, Emu(700000), Emu(1250000), Emu(10800000), Emu(900000),
      "FleetOps · MS Reportes Operativos", tam=44, negrita=True, alinear=PP_ALIGN.CENTER)
texto(s, Emu(700000), Emu(1500000), Emu(10800000), Emu(700000),
      "Microservicio de KPIs gerenciales de la flota — Grupo 10",
      tam=22, color=GRIS, alinear=PP_ALIGN.CENTER)
texto(s, Emu(700000), Emu(2700000), Emu(10800000), Emu(1400000),
      "GET /reportes/disponibilidad\nJava 21 · Spring Boot · AWS SNS/SQS · PostgreSQL",
      tam=20, color=ACENTO, alinear=PP_ALIGN.CENTER)
texto(s, Emu(700000), Emu(5900000), Emu(10800000), Emu(500000),
      "Exposición técnica · 7-10 minutos", tam=16, color=GRIS, alinear=PP_ALIGN.CENTER)
notas(s, "Portada (15 s). 'Somos el Grupo 10 y les presentamos el MS Reportes "
         "Operativos de FleetOps: un microservicio que expone un único endpoint con "
         "los KPIs gerenciales de toda la flota.'")

# ---------------------------------------------------------------------------
# 2 · Qué resuelve
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "¿Qué resuelve?", "1 · 45 s")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4800000), [
    ("Un solo endpoint: GET /reportes/disponibilidad con los KPIs de las HU-03 a HU-09", 0, ACENTO),
    ("Flota · Mantenimiento · Combustible · Uso · Incidentes · Alertas · Documentos", 1, GRIS),
    ("Rango opcional: HOY, SEMANA_ACTUAL, MES_ACTUAL o PERSONALIZADO (en hora de Colombia)", 0),
    ("Estado actual de la flota = lo que pasa AHORA", 0, VERDE),
    ("Período = lo que pasó entre dos fechas", 0, NARANJA),
    ("La dificultad: esos datos viven en 7 microservicios distintos y en eventos de 7 topics de SNS", 0, ACENTO),
    ("Respuesta siempre con todos los campos del contrato; si una fuente falla, sus KPIs van en null", 0),
], tam=18)
notas(s, "45 s. 'El problema: los KPIs gerenciales están repartidos en siete microservicios "
         "y en el histórico de eventos. Nosotros los consolidamos en un solo contrato JSON. "
         "La respuesta siempre trae todos los campos; la novedad es que distingue entre el "
         "estado actual —lo que pasa ahora— y el período —lo que pasó—, porque salen de "
         "fuentes distintas.'")

# ---------------------------------------------------------------------------
# 3 · Arquitectura hibrida (pieza central)
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Arquitectura híbrida (HU-02)", "2 · 1:30")

# Bloque izquierdo: HTTP
cuadro(s, Emu(500000), Emu(1600000), Emu(5400000), Emu(3900000), AZUL_CLARO)
texto(s, Emu(700000), Emu(1750000), Emu(5000000), Emu(500000),
      "ESTADO ACTUAL → HTTP", tam=20, negrita=True, color=VERDE)
bullets(s, Emu(700000), Emu(2300000), Emu(5000000), Emu(3100000), [
    ("Scatter-Gather: 6 llamadas en paralelo", 0),
    ("Vehículos · Asignaciones · Mantenimiento · Telemetría ×2 · Notificaciones", 1, GRIS),
    ("Pool propio, timeout de 3 s", 0),
    ("Circuit Breaker por fuente (Resilience4j)", 0),
    ("Respaldos HTTP del período si el rango es anterior a REPORTES_EVENTOS_DESDE", 0, GRIS),
], tam=15)

# Bloque derecho: eventos
cuadro(s, Emu(6300000), Emu(1600000), Emu(5400000), Emu(3900000), AZUL_CLARO)
texto(s, Emu(6500000), Emu(1750000), Emu(5000000), Emu(5000000),
      "PERÍODO → EVENTOS", tam=20, negrita=True, color=NARANJA)
bullets(s, Emu(6500000), Emu(2300000), Emu(5000000), Emu(3100000), [
    ("14 eventos de 7 topics de SNS", 0),
    ("Colas: reporting_queue + reporting_notifications_queue.fifo", 1, GRIS),
    ("Base de lectura propia (PostgreSQL/Neon) con Flyway", 0),
    ("Una proyección por HU, con control de orden (version / occurred_at)", 0),
    ("Idempotencia por event_id + DLQ", 0),
], tam=15)

texto(s, Emu(500000), Emu(5700000), Emu(11200000), Emu(600000),
      "Cada KPI sale de la fuente que mejor responde su pregunta; el periodocubierto_por_eventos lo dice en la respuesta",
      tam=15, color=ACENTO, alinear=PP_ALIGN.CENTER)
notas(s, "1:30 — la diapositiva central. 'Acá está el diseño. Todo lo que es estado "
         "actual —cuántos vehículos hay, cuántas órdenes abiertas— lo preguntamos por "
         "HTTP: seis llamadas en paralelo en el camino normal —más los respaldos si el "
         "período no está cubierto—, con un Circuit Breaker por fuente. "
         "Todo lo que es período —lo que pasó en el mes— lo leemos de eventos: catorce tipos "
         "de evento de siete topics de SNS llegan por dos colas SQS y alimentan nuestra "
         "propia base de lectura, una proyección por HU. Si un rango empieza antes de "
         "REPORTES_EVENTOS_DESDE, no tenemos eventos y el período sale por HTTP como "
         "respaldo. Por eso la respuesta trae periodo.cubierto_por_eventos: el contrato "
         "dice de dónde salió cada cifra.'")

# ---------------------------------------------------------------------------
# 4 · Flujo de eventos
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Flujo de eventos: de SNS a la proyección", "3 · 1:15")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4700000), [
    ("SNS (7 topics) → filtros por message attribute event_type → 2 colas SQS", 0, ACENTO),
    ("reporting_queue (estándar) · reporting_notifications_queue.fifo (alertas, orden por grupo)", 1, GRIS),
    ("Consumidor con long polling; un hilo por cola", 0),
    ("Sobre común: event_id, event_type, occurred_at, source, data (Tolerant Reader)", 0),
    ("Idempotencia: event_id en eventos_procesados, en la misma transacción que la proyección", 0, VERDE),
    ("Mensaje inválido → DLQ con el motivo, sin reintentos; error transitorio → SQS reintenta (3 intentos)", 0),
    ("Fuera de orden: version_number (vehículos) y occurred_at (documentos) lo descartan", 0, GRIS),
    ("HU-03 a HU-09: una proyección por HU, leída en una instantánea REPEATABLE READ", 0),
], tam=17)
notas(s, "1:15. 'El recorrido de un evento: nace en el microservicio publicador, pasa por "
         "SNS, que filtra por el atributo event_type —así cada cola solo recibe los eventos "
         "que le interesan—, y llega a nuestras dos colas SQS: una estándar y una FIFO para "
         "alertas, donde el orden por grupo importa. El consumidor usa long "
         "polling. Cada mensaje trae un sobre común con un event_id, que es la clave de "
         "idempotencia: el cambio en la proyección y el registro en eventos_procesados van "
         "en la misma transacción, así un evento repetido no se aplica dos veces. Un mensaje "
         "mal formado va a la DLQ con el motivo —nunca se pierde— y un error transitorio lo "
         "reintenta SQS hasta tres veces. Y hay control de orden: los eventos fuera de orden "
         "se descartan —con version_number en vehículos y occurred_at en documentos—.'")

# ---------------------------------------------------------------------------
# 5 · Resiliencia
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Resiliencia: nunca inventamos datos", "4 · 1:15")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4700000), [
    ("Scatter-Gather en un pool propio, con timeout de 3 s por llamada", 0),
    ("Circuit Breaker por fuente: N fallos seguidos → circuito abierto → fallo rápido", 0),
    ("Una fuente caída → sus KPIs en null + fuente en fuentes_no_disponibles (HTTP 200)", 0, VERDE),
    ("KPI en null ≠ 0: nunca publicamos cifras falsas", 0, ACENTO),
    ("Si fallan todas las fuentes → 503 FUENTES_NO_DISPONIBLES con el JSON de error común", 0, NARANJA),
    ("La base de lectura es una fuente más: si cae, los KPIs HTTP siguen saliendo", 0),
    ("Caché de reportes completos (60 s), clave por rango + hash del token", 0, GRIS),
], tam=17)
notas(s, "1:15. 'Todas las fuentes se consultan en paralelo, cada una con timeout y su "
         "propio Circuit Breaker. Si una cae, sus KPIs salen en null y la fuente aparece en "
         "fuentes_no_disponibles, pero la respuesta sigue siendo 200 y el resto del "
         "reporte sale completo. Detalle importante: null no es cero — preferimos no "
         "publicar una cifra antes que publicar una falsa. Si fallan todas, respondemos "
         "503 con el JSON de error común. En la demo van a ver esto en vivo: voy a apagar "
         "un microservicio y el reporte va a seguir saliendo.'")

# ---------------------------------------------------------------------------
# 6 · Contrato API
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Contrato de la API", "5 · 1:00")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4700000), [
    ("GET /reportes/disponibilidad?rango=…  (+ fecha_desde / fecha_hasta en PERSONALIZADO)", 0, ACENTO),
    ("Respuesta: periodo + fuentes_no_disponibles + fecha_generacion + todos los KPIs", 0),
    ("Errores con JSON común: 400 RANGO_INVALIDO · 405 · 503 · 500 sin trazas", 0),
    ("X-Correlation-Id en cada request y propagado hacia las fuentes", 0, GRIS),
    ("Authorization: Bearer <JWT> propagado de forma segura a las fuentes HTTP", 0, GRIS),
    ("Seguridad (prod): IdToken JWT RS256 de Cognito en /reportes/** · 4297 solo loopback", 0, GRIS),
    ("Contrato OpenAPI publicado en /docs (Swagger UI)", 0, VERDE),
], tam=17)
notas(s, "1:00. 'El contrato es un solo GET con un parámetro rango opcional. La respuesta "
         "siempre trae periodo, fuentes_no_disponibles, fecha_generacion y todos los KPIs "
         "del contrato. Los errores usan un JSON común con código y mensaje, sin trazas. "
         "Propagamos el X-Correlation-Id para poder rastrear una petición de punta a punta, "
         "y el JWT hacia las fuentes que lo necesitan. En producción el endpoint valida "
         "el IdToken JWT RS256 de Cognito (roles FLEET_ADMIN y MANAGEMENT) y el puerto "
         "4297 solo escucha en loopback: el tráfico externo entra por Caddy. Todo el "
         "contrato está publicado en /docs con OpenAPI.'")

# ---------------------------------------------------------------------------
# 7 · Tabla de HUs
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "HU-03 a HU-09: qué calcula cada una", "6 · 1:15")
filas = [
    ("HU-03", "Flota", "Disponibilidad actual (HTTP) · tiempo disponible y top fuera de servicio (evento)"),
    ("HU-04", "Mantenimiento", "Órdenes abiertas y % preventivo (HTTP) · completados del período (evento)"),
    ("HU-05", "Combustible", "Costo, galones, anomalías y rendimiento (evento)"),
    ("HU-06", "Uso de flota", "Distancia y rutas en curso (HTTP) · km y rutas del período (eventos)"),
    ("HU-07", "Incidentes", "Leves y graves del período (evento) · top 5 de vehículos"),
    ("HU-08", "Alertas", "Críticas pendientes (HTTP) · envíos, severidad y tiempo de atención (eventos FIFO)"),
    ("HU-09", "Documentos", "Por vencer en 30 días y vencidos, solo con eventos (4 tipos)"),
]
tabla = s.shapes.add_table(len(filas) + 1, 3, Emu(500000), Emu(1500000),
                           Emu(11200000), Emu(4600000)).table
tabla.columns[0].width = Emu(1300000)
tabla.columns[1].width = Emu(2600000)
tabla.columns[2].width = Emu(7300000)
encabezados = ("HU", "Área", "KPIs y fuente")
for j, texto_cab in enumerate(encabezado for encabezado in encabezados):
    celda = tabla.cell(0, j)
    celda.text = texto_cab
    celda.fill.solid()
    celda.fill.fore_color.rgb = AZUL_CLARO
    par = celda.text_frame.paragraphs[0]
    par.runs[0].font.size = Pt(15)
    par.runs[0].font.bold = True
    par.runs[0].font.color.rgb = BLANCO
for i, fila in enumerate(filas, start=1):
    for j, valor in enumerate(fila):
        celda = tabla.cell(i, j)
        celda.text = valor
        celda.fill.solid()
        celda.fill.fore_color.rgb = AZUL if i % 2 else RGBColor(0x14, 0x38, 0x58)
        par = celda.text_frame.paragraphs[0]
        par.runs[0].font.size = Pt(13)
        par.runs[0].font.color.rgb = ACENTO if j == 0 else BLANCO
        par.runs[0].font.bold = j == 0
notas(s, "1:15. 'Cada HU de indicadores quedó materializada en la arquitectura en tres "
         "piezas: un CalculadorKpi que hace el cálculo, un LectorProyección que lee el "
         "período y un ManejadorEvento que consume. El detalle por HU está en la tabla: "
         "combinan estado actual por HTTP y período por eventos según lo que convenga. "
         "Los KPIs de las HU que todavía no tienen evento salen en null, y un evento sin "
         "manejador va a la DLQ en vez de perderse.'")

# ---------------------------------------------------------------------------
# 8 · Operacion
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Operación y calidad", "7 · 1:00")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4700000), [
    ("CI: mvn verify (JUnit + JaCoCo) + SonarQube Cloud, Quality Gate bloquea el merge", 0, ACENTO),
    ("Revisión con CodeRabbit en cada PR; Dependabot semanal", 0, GRIS),
    ("CD: GitHub Actions → GHCR → EC2, verificando /readyz tras el deploy", 0),
    ("HTTPS con Caddy en https://reportes-ms.isroot.in", 0, GRIS),
    ("Observabilidad: Actuator en puerto aparte, Micrometer/Prometheus, logs JSON con correlation_id", 0),
    ("Prometheus + Grafana en local; exporters (node_exporter, cAdvisor) en la EC2", 0, GRIS),
    ("Base de lectura en Neon (PostgreSQL serverless): rama develop para dev, production para main", 0),
], tam=16)
notas(s, "1:00. 'De operación: el pipeline de CI corre las pruebas con cobertura y el "
         "análisis de SonarCloud, que bloquea el merge si el Quality Gate falla; además "
         "CodeRabbit revisa la lógica de cada PR. El deploy construye la imagen, la publica "
         "en GHCR y la sube a la EC2, y después verifica /readyz. Caddy maneja el HTTPS. "
         "Para observabilidad, Actuator va en un puerto aparte del de la API, con métricas "
         "Prometheus y logs JSON que llevan el correlation_id; Prometheus y Grafana corren "
         "en la máquina de quien monitorea, no en la EC2.'")

# ---------------------------------------------------------------------------
# 9 · Demo
# ---------------------------------------------------------------------------
s = nueva()
cuadro(s, 0, 0, ANCHO, ALTO, RGBColor(0x08, 0x1C, 0x30))
cuadro(s, 0, 0, ANCHO, Emu(1150000), AZUL_CLARO)
cuadro(s, 0, Emu(1150000), ANCHO, Emu(46000), ACENTO)
texto(s, Emu(500000), Emu(300000), Emu(7000000), Emu(700000),
      "Demo en vivo", tam=34, negrita=True)
texto(s, Emu(7800000), Emu(380000), Emu(3900000), Emu(500000),
      "~2 min · ver demo/DEMO.md", tam=15, color=ACENTO, alinear=PP_ALIGN.RIGHT)

# Capturas reales de la demo (demo/presentacion/capturas/*.png).
_capturas = os.path.join(os.path.dirname(os.path.abspath(__file__)), "capturas")
_ancho_img = Emu(5500000)          # 1600x1000 → alto 3437500
for _archivo, _x in (("dashboard.png", 500000), ("swagger.png", 6200000)):
    _ruta = os.path.join(_capturas, _archivo)
    if os.path.exists(_ruta):
        s.shapes.add_picture(_ruta, Emu(_x), Emu(1500000), width=_ancho_img)
    else:   # si falta la captura, queda un recuadro con el nombre del archivo
        cuadro(s, Emu(_x), Emu(1500000), _ancho_img, Emu(3437500), AZUL_CLARO)
        texto(s, Emu(_x), Emu(3050000), _ancho_img, Emu(400000),
              _archivo, tam=16, color=GRIS, alinear=PP_ALIGN.CENTER)
texto(s, Emu(500000), Emu(5000000), Emu(5500000), Emu(400000),
      "localhost:4298 · tablero con todos los KPIs", tam=14, color=GRIS,
      alinear=PP_ALIGN.CENTER)
texto(s, Emu(6200000), Emu(5000000), Emu(5500000), Emu(400000),
      "localhost:4297/docs · contrato OpenAPI", tam=14, color=GRIS,
      alinear=PP_ALIGN.CENTER)
texto(s, Emu(500000), Emu(5550000), Emu(11200000), Emu(1000000),
      "1 · Reporte completo (verificar.sh en verde)   ·   2 · Evento en vivo: "
      "SNS → SQS → proyección → KPI cambia   ·   3 · Fuente caída → Circuit Breaker → "
      "KPIs en null", tam=16, color=BLANCO, alinear=PP_ALIGN.CENTER)
notas(s, "Transición a la demo (~2 min). Ver demo/DEMO.md. Antes de empezar: stack "
         "levantado y ./demo/verificar.sh en verde. El tablero de la izquierda es el front "
         "de la demo (http://localhost:4298): consume el mismo GET /reportes/disponibilidad "
         "y muestra las cifras del contrato en tarjetas, con fuentes_no_disponibles en "
         "verde. A la derecha, /docs con el contrato OpenAPI. Los pasos en vivo son los "
         "mismos de siempre: reporte completo, evento que cambia un KPI, y una fuente "
         "apagada que deja sus KPIs en null sin tumbar el resto.")

# ---------------------------------------------------------------------------
# 10 · Limites y trabajo futuro
# ---------------------------------------------------------------------------
s = nueva()
titulo_diapositiva(s, "Límites y trabajo futuro", "8 · 45 s")
bullets(s, Emu(600000), Emu(1500000), Emu(11000000), Emu(4700000), [
    ("Los otros microservicios aún no están desplegados: la demo corre con mocks sobre el contrato real del API Gateway", 0, NARANJA),
    ("G1 todavía no publica document_renewed_event ni el paso diario a EXPIRED (HU-DOC-07)", 0),
    ("La suscripción de fleetops_document_events la crea la demo (init-demo-documentos.sh); en AWS se crea fuera del repo", 0, GRIS),
    ("Los alias de los bloques summary siguen configurables por variable de entorno (tolerancia al JSON de cada equipo)", 0, GRIS),
    ("Siguiente: cerrar HUs pendientes y pasar los respaldos HTTP a solo eventos", 0, ACENTO),
], tam=17)
texto(s, Emu(600000), Emu(5700000), Emu(11000000), Emu(600000),
      "¡Gracias!  ·  Preguntas", tam=26, negrita=True, color=ACENTO, alinear=PP_ALIGN.CENTER)
notas(s, "45 s. 'Sobre límites: los microservicios de los demás equipos todavía no están "
         "desplegados, así que la demo corre con mocks sobre el contrato real del API "
         "Gateway. Documentación todavía no publica la renovación de documentos ni el "
         "paso diario a vencido; la suscripción de esos eventos en local la crea un "
         "script de la demo y en AWS real se crea fuera del repositorio. Los alias de los "
         "bloques summary siguen configurables por variable de entorno como tolerancia "
         "al JSON de cada equipo. Eso es todo, preguntas.'")

salida = __file__.rsplit("/", 1)[0] + "/G10_presentacion.pptx"
prs.save(salida)
print(f"Presentacion generada: {salida} ({len(prs.slides)} diapositivas)")
