# Mis Precios

App Android (Kotlin + Jetpack Compose) para seguir precios de productos por URL y avisarte
cuando cambian.

## ⚠️ Importante: cómo conseguir el APK

Este proyecto **no viene con un .apk ya compilado** porque el entorno donde lo armé no tiene
acceso a los servidores de Google (dl.google.com / maven.google.com) que hacen falta para
compilar una app Android. Por eso preparé el repo para que **GitHub lo compile solo**, gratis,
sin que instales nada en tu computadora. Seguí estos pasos:

### 1. Crear cuenta de GitHub (si no tenés)
Andá a https://github.com/signup y creá una cuenta gratuita.

### 2. Crear un repositorio nuevo
- Entrá a https://github.com/new
- Ponele un nombre, por ejemplo `mis-precios`
- Dejalo en **Public** o **Private** (cualquiera funciona)
- No marques "Add a README" (ya tenemos uno)
- Tocá **Create repository**

### 3. Subir estos archivos
En la página del repo recién creado vas a ver un link que dice **"uploading an existing file"**.
Tocalo, y arrastrá **todo el contenido** de la carpeta descomprimida (incluida la carpeta oculta
`.github`, muy importante, es la que arma el APK automáticamente). Confirmá el commit con
**Commit changes**.

> Si no ves la carpeta `.github` al descomprimir, activá "mostrar archivos ocultos" en tu
> explorador de archivos — en algunos sistemas las carpetas que empiezan con punto están
> ocultas por defecto.

### 4. Cargar la clave de firma (una sola vez)
El APK se firma con una clave privada que **no está en el repo**. En **Settings > Secrets and
variables > Actions** tienen que existir estos dos secretos:

- `ANDROID_KEYSTORE_BASE64`: el archivo de la clave (PKCS12, alias `misprecios`) en base64.
- `ANDROID_KEYSTORE_PASSWORD`: su contraseña.

Guardá una copia de la clave y la contraseña fuera de GitHub. Si se pierden, las versiones
nuevas no se pueden instalar encima de la anterior: hay que desinstalar, y eso borra los datos
(exportá antes una copia desde Ajustes).

### 5. Esperar a que se compile
- Andá a la pestaña **Actions** de tu repositorio
- Vas a ver un workflow llamado **Build APK** corriendo (círculo amarillo). Tarda entre 3 y 6
  minutos.
- Cuando termine (tilde verde ✅), tocalo, y abajo de todo vas a ver un archivo para descargar
  llamado **MisPrecios-build…** (es un .zip que contiene el .apk adentro).

### 6. Instalar en tu teléfono
- Descargá ese .zip en tu celular (o pasalo desde la PC por cable, Drive, WhatsApp, etc.)
- Descomprimilo, vas a tener `MisPrecios-build….apk`
- Tocalo para instalar. Android te va a pedir permiso para "instalar apps de orígenes
  desconocidos" la primera vez — es normal, aceptalo solo para este archivo.

Cada vez que quieras una versión actualizada (si le pedís cambios), solo hace falta subir los
archivos nuevos al mismo repo y Actions genera un APK nuevo solo.

### Alternativa: Android Studio
Si en algún momento preferís compilarlo vos desde una computadora, también funciona como
proyecto normal de Android Studio: `File > Open`, elegís esta carpeta, esperás que sincronice
Gradle (ahí sí con tu propia conexión a internet) y `Build > Build Bundle(s)/APK(s) > Build APK(s)`.

## Qué hace la app

- **Inicio**: lista de productos seguidos con precio actual y variación.
- **Agregar producto**: pegás una URL, la app detecta nombre/precio/imagen (usa JSON-LD,
  Open Graph, microdata o un patrón de moneda como respaldo — funciona en la mayoría de
  tiendas online, pero algunos sitios con protección anti-bot pueden fallar).
- **Detalle**: precio actual, gráfico de historial y lista de cambios.
- **Ajustes**: elegís entre "modo rápido" (foreground service con notificación fija,
  configurable de 1 a 14 min, pensado para pruebas cortas) o "modo ahorro" (WorkManager en
  segundo plano, de 15 a 120 min, mucho más eficiente en batería — recomendado para uso diario).
- **Notificaciones**: se disparan cuando el precio de un producto cambia, con opción de avisar
  solo en bajadas.

## Estructura del proyecto

```
app/src/main/java/com/rodrigo/misprecios/
  data/           Room (base de datos local) + DataStore (ajustes)
  notifications/  Canales y notificaciones
  work/           WorkManager (modo ahorro)
  service/        Foreground Service (modo rápido)
  ui/             Pantallas en Jetpack Compose + navegación

shared/scraper/   Scraper de precios (OkHttp + Jsoup), compartido por Android y escritorio
  src/main/...    PriceScraper (estrategias), PriceParser (formatos de precio y monedas)
  src/test/...    Tests con HTML de ejemplo (se corren con `gradle test` dentro de desktop/)

shared/core/      Lógica común a Android y escritorio (cada app la compila como parte suya)
  data/Product.kt              Modelo de producto e historial (con anotaciones de Room)
  data/BackupJson.kt           Copia de seguridad JSON (mismo formato en las dos apps)
  data/PriceChangeDetector.kt  Qué cambió al revisar un producto y si hay que avisar
  src/test/...                 Tests (también se corren con `gradle test` dentro de desktop/)
```

### Cómo detecta el precio

1. **Selector CSS personalizado** (opcional, por producto) — manda sobre todo lo demás.
2. **JSON-LD** (`schema.org/Product`, `ProductGroup`, `AggregateOffer`, `priceSpecification`).
3. **APIs de Shopify y VTEX**, para tiendas que cargan el precio con JavaScript.
4. **Open Graph / meta tags** y **microdata** (`itemprop="price"`).
5. **Elementos con clase de precio** (`price`, `precio`), ignorando precios tachados, cuotas,
   envío, carrito y productos relacionados.
6. **Patrón de moneda en el texto**, empezando desde el título del producto.

Los precios se interpretan según el formato (`9.990` = nueve mil novecientos noventa,
`19,99` = diecinueve con noventa y nueve). Si un precio cambia de golpe más de un 70 % hacia
abajo o se triplica, la app espera a que la revisión siguiente lo confirme antes de avisar.

## Antes de publicar en Play Store

- Cuenta de developer: 25 USD, pago único.
- Cuentas personales nuevas necesitan pasar 12 testers usando la app 14 días seguidos
  (closed testing) antes de habilitar producción.
- Para monetizar con anuncios hay que integrar el SDK de AdMob (no incluido todavía en este
  proyecto) y, si tenés usuarios en Europa/UK, sumar el SDK de consentimiento (Google UMP).
- El foreground service está declarado con tipo `specialUse` (el tipo `dataSync` se corta a las
  6 horas por día desde Android 15). Play Store pide justificar ese tipo, así que
  conviene revisar la política de Play Console sobre foreground services
  antes de publicar.
