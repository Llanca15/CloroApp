# 1. Nombre del proyecto

**CloroApp — Monitoreo de Cloro Libre** (Evaluación Parcial 3 — DSY1105 Desarrollo de Aplicaciones Móviles)

Aplicación móvil nativa para Android desarrollada en **Kotlin** y **Jetpack Compose** bajo arquitectura **MVVM** (`domain`, `data`, `ui/viewmodel`, `ui/screen`), conectada a dos microservicios **Spring Boot** propios (`ms-monitoreo` en puerto `8081` y `ms-alertas` en puerto `8082`), persistencia local con **Room (SQLite)** y **DataStore**, y consumo desacoplado de la API meteorológica externa **Open-Meteo** mediante **Retrofit**.

---

## 2. Integrantes

- **Integrante 1:** *(Completar Nombre y Apellido)*
- **Integrante 2:** *(Completar Nombre y Apellido)*

---

## 3. Funcionalidades

- **Autenticación y control de acceso por rol:**
  - **Operario (`operario1..9@cloroapp.cl`):** visualiza puntos de sus granjas asignadas, registra mediciones manuales de cloro libre (0,00 – 10,00 ppm) con evidencia fotográfica y gestiona acciones correctivas en alertas abiertas.
  - **Supervisor (`supervisor1..4@cloroapp.cl`):** todo lo del operario + creación, edición y eliminación de puntos de medición (CRUD), validación y cierre de alertas una vez verificado el retorno al rango normal (3,00 – 5,00 ppm), panel estadístico y configuración de umbrales.
  - **Jefatura (`jefatura1..2@cloroapp.cl`):** supervisión global de todas las granjas, panel ejecutivo de cumplimiento, gestión del catálogo de puntos de medición y exportación de reportes.
  - Contraseña de demostración para las 15 cuentas: `cloro123`.
- **CRUD en tiempo real conectado a microservicios Spring Boot y Room:**
  - **Crear (`POST`):** creación de nuevos puntos de medición validados con `ValidadorFormularios`, registro de mediciones de cloro libre y registro de acciones correctivas.
  - **Leer (`GET`):** sincronización de catálogo de puntos, últimas mediciones y alertas activas desde los microservicios hacia Room (`Flow` reactivo hacia Jetpack Compose).
  - **Actualizar (`PUT`):** edición de galpón, ubicación física y tipo de un punto de medición; edición de la descripción de una acción correctiva antes del cierre; escalamiento y cierre validado de alertas.
  - **Eliminar (`DELETE`):** eliminación de puntos de medición (con diálogo de confirmación), eliminación de mediciones y eliminación de acciones correctivas tanto en el backend como en el DAO local.
- **Gestión inteligente de alertas y umbrales configurables:**
  - Clasificación automática sin huecos: **Normal** (`3,00 – 5,00 ppm`), **Advertencia** (`2,00 – <3,00 ppm` o `>5,00 – 6,00 ppm`) y **Crítico** (`<2,00 ppm` o `>6,00 ppm`), distinguiendo entre *Cloro insuficiente* y *Cloro excesivo*.
- **Integración de recursos nativos del dispositivo:**
  - **Cámara (`TakePicture` + `FileProvider`):** captura y almacenamiento seguro de fotografías del fotómetro y de acciones correctivas en terreno.
  - **Notificaciones locales (`NotificationManager`):** canal de alta prioridad para alertas críticas con permiso `POST_NOTIFICATIONS` en Android 13+.
  - **Vibración háptica (`Vibrator` / `VibratorManager`):** patrón de vibración ante desviaciones críticas y pulso de confirmación al registrar controles.
  - **Compartir reportes (`Intent.ACTION_SEND`):** exportación nativa de reportes ejecutivos y fichas de alerta mediante Android Sharesheet.
- **Consumo de API externa de clima (Open-Meteo) con Retrofit:**
  - Consulta independiente y desacoplada en tiempo real para **Granja Melipilla**, **Granja Pomaire** y **Granja San Pedro**, mostrando temperatura (`°C`), humedad relativa (`%`), condición meteorológica WMO, nota operativa térmica (advertencia de mayor evaporación de cloro libre cuando la temperatura supera los `25 °C`) y botón de reintento.
- **Pruebas unitarias con cobertura JaCoCo ≥ 80%:**
  - Suite de **35 pruebas unitarias** con **JUnit 4**, **MockK** y **Kotlinx Coroutines Test** que valida `domain`, `data` (`CloroRepository`, `ClimaRepository`) y los **7 ViewModels**, alcanzando **87% de cobertura de instrucciones** (**88,4% de cobertura de líneas**).

---

## 4. Endpoints utilizados

### 4.1 Microservicio `ms-monitoreo` (`http://10.0.2.2:8081/`)

| Método | Endpoint | Descripción | Cuerpo / Parámetros |
|--------|----------|-------------|---------------------|
| `GET` | `/api/puntos` | Obtiene el catálogo de puntos de medición de las granjas | — |
| `POST` | `/api/puntos` | Crea un nuevo punto de medición | `PuntoDto` (`codigo`, `granja`, `ubicacionGranja`, `galpon`, `ubicacion`, `tipo`) |
| `PUT` | `/api/puntos/{codigo}` | Actualiza galpón, ubicación y tipo de un punto existente | Path: `codigo` · Body: `PuntoDto` |
| `DELETE` | `/api/puntos/{codigo}` | Elimina un punto de medición por su código | Path: `codigo` |
| `GET` | `/api/mediciones/ultimas` | Obtiene la última medición registrada por cada punto | — |
| `GET` | `/api/mediciones` | Lista el historial general de mediciones | — |
| `POST` | `/api/mediciones` | Registra una nueva medición de cloro libre en ppm | `MedicionDto` (`codigoPunto`, `valorPpm`, `fechaHoraMillis`, `observacion`, `registradoPor`) |
| `PUT` | `/api/mediciones/{id}` | Actualiza una medición existente | Path: `id` · Body: `MedicionDto` |
| `DELETE` | `/api/mediciones/{id}` | Elimina una medición por su identificador | Path: `id` |

### 4.2 Microservicio `ms-alertas` (`http://10.0.2.2:8082/`)

| Método | Endpoint | Descripción | Cuerpo / Parámetros |
|--------|----------|-------------|---------------------|
| `GET` | `/api/alertas` | Lista todas las alertas de cloro fuera de rango | — |
| `POST` | `/api/alertas` | Crea una nueva alerta cuando una medición sale de rango | `AlertaDto` (`codigoPunto`, `tipo`, `severidad`, `valorPpm`, `fechaHoraMillis`, `estado`) |
| `PUT` | `/api/alertas/{id}` | Actualiza el estado o severidad de una alerta (escalamiento / en gestión) | Path: `id` · Body: `AlertaDto` |
| `PUT` | `/api/alertas/{id}/cerrar` | Valida y cierra una alerta verificada por un supervisor | Path: `id` · Body: `AlertaDto` (`cerradaPor`, `fechaCierreMillis`) |
| `DELETE` | `/api/alertas/{id}` | Elimina una alerta por su identificador | Path: `id` |
| `GET` | `/api/alertas/{alertaId}/acciones` | Obtiene las acciones correctivas asociadas a una alerta | Path: `alertaId` |
| `GET` | `/api/acciones` | Lista todas las acciones correctivas registradas | — |
| `POST` | `/api/acciones` | Registra una acción correctiva realizada en terreno | `AccionCorrectivaDto` (`alertaId`, `codigoPunto`, `descripcion`, `responsable`, `fechaHoraMillis`) |
| `PUT` | `/api/acciones/{id}` | Edita la descripción de una acción correctiva antes de cerrar la alerta | Path: `id` · Body: `AccionCorrectivaDto` |
| `DELETE` | `/api/acciones/{id}` | Elimina una acción correctiva antes de cerrar la alerta | Path: `id` |

### 4.3 API Externa Pública — Open-Meteo (`https://api.open-meteo.com/`)

| Método | Endpoint | Descripción | Parámetros Query |
|--------|----------|-------------|------------------|
| `GET` | `/v1/forecast` | Obtiene temperatura actual, humedad relativa y código climático WMO de cada granja (Melipilla, Pomaire, San Pedro) | `latitude`, `longitude`, `current=temperature_2m,relative_humidity_2m,weather_code` |

---

## 5. Pasos detallados para ejecutar

### 5.1 Levantar la Base de Datos y los Microservicios Spring Boot (`BACKEND_CloroApp`)

1. Abrir una terminal en la carpeta del proyecto backend (`c:\Users\B\BACKEND_CloroApp`).
2. Los microservicios utilizan **H2 Database en modo archivo persistente** (`./data/clorodb-monitoreo` y `./data/clorodb-alertas`), por lo que la base de datos se crea e inicializa automáticamente al iniciar cada servicio sin requerir instalación externa.
3. Iniciar el microservicio **`ms-monitoreo` (puerto 8081)**:
   ```powershell
   cd c:\Users\B\BACKEND_CloroApp\ms-monitoreo
   mvn spring-boot:run
   ```
   - Swagger UI disponible en: `http://localhost:8081/swagger-ui.html`
   - Consola H2 disponible en: `http://localhost:8081/h2-console`
4. En una segunda terminal, iniciar el microservicio **`ms-alertas` (puerto 8082)**:
   ```powershell
   cd c:\Users\B\BACKEND_CloroApp\ms-alertas
   mvn spring-boot:run
   ```
   - Swagger UI disponible en: `http://localhost:8082/swagger-ui.html`
   - Consola H2 disponible en: `http://localhost:8082/h2-console`

### 5.2 Abrir y ejecutar `CloroApp` en Android Studio o instalar el APK firmado

1. Abrir Android Studio y seleccionar **Open** → `c:\Users\B\CloroApp`.
2. Esperar a que Gradle sincronice las dependencias.
   - Si se ejecuta en el **Emulador de Android Studio**, las URLs en `CloroApi.kt` ya apuntan a `http://10.0.2.2:8081/` y `http://10.0.2.2:8082/`.
   - Si se ejecuta en un **dispositivo físico** en la misma red Wi-Fi, reemplazar `10.0.2.2` por la IP local del PC (ej. `http://192.168.1.100:8081/`).
3. Presionar **Run ('app')** sobre un emulador o dispositivo con Android 7.0+ (API 24+), o instalar directamente el APK firmado ubicado en:
   - `release/CloroApp-release.apk`
   - Keystore `.jks`: `release/cloroapp-release.jks` (alias: `cloroapp`).

### 5.3 Ejecutar las pruebas unitarias y generar el reporte de cobertura JaCoCo

```powershell
cd c:\Users\B\CloroApp
.\gradlew.bat testDebugUnitTest jacocoTestReport
```

- El reporte HTML de cobertura se genera en:
  `app/build/reports/jacoco/jacocoTestReport/html/index.html` (**87% de cobertura total**).

---

## 6. Captura del APK firmado y del archivo `.jks`

Archivos generados en la carpeta [`release/`](release/):

- **Keystore de firma (`.jks`):** `release/cloroapp-release.jks`
- **APK de producción firmado:** `release/CloroApp-release.apk`

> *(Insertar aquí las capturas de pantalla manuales y enlace de Trello)*
>
> - **Captura del archivo `.jks` y APK firmado (`release/`):**
>   `![Captura APK firmado y archivo JKS](docs/captura-apk-jks.png)`
> - **Captura / Enlace del tablero de Trello:**
>   `![Tablero Trello](docs/captura-trello.png)`
