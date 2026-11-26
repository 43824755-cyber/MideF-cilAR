# MideFácil AR — app de medidas para Android

App nativa para Android, parecida a **Medidas** del iPhone. Mide en vivo con la cámara usando realidad aumentada (ARCore de Google), guarda las medidas y calcula m², m³ y metros lineales.

## Qué hace

**Medir (pantalla principal, cámara en vivo)**
- Un punto de mira en el centro detecta pisos, paredes y mesas. Si el teléfono tiene sensor de profundidad, también detecta cualquier superficie.
- Tocas **+** para marcar cada punto, igual que en el iPhone.
- **Distancia:** dos puntos y te da la medida al instante.
- **Lineal:** varios tramos seguidos (zócalos, cercos, tuberías). Terminas con **✓**.
- **Área:** marcas las esquinas y te da los m² y el perímetro. Para cerrar, vuelves a la primera esquina (el punto se "imanta") o tocas **✓**. Funciona en piso, pared o techo.
- Cada tramo muestra su longitud sobre la imagen. La medida en curso se ve en grande arriba.
- **↶** deshace el último punto. Si lo mantienes presionado, borra todo lo de la pantalla.
- **Guardar medida** le pone nombre y la guarda en el teléfono.

**Calcular**
- **m²:** largo × ancho, o un área medida con la cámara.
- **Volumen:** largo × ancho × alto, o un área guardada × espesor. También da el resultado en litros.
- **Metro lineal:** suma de tramos.
- Cada campo acepta m, cm o mm, y puede tomar una medida guardada.
- Puedes añadir un % de desperdicio y un precio en S/ para obtener el costo.

**Guardados**
- Lista de medidas y cálculos, con filtros para verlos por tipo.
- Puedes eliminarlos y **exportarlos como CSV**. Se comparten por WhatsApp, Gmail o Drive y se abren en Excel.

## Requisitos

- Android 8.0 o superior.
- Un teléfono **compatible con ARCore**. La mayoría de gama media y alta lo son. Puedes revisar la lista en <https://developers.google.com/ar/devices>.
- La app pide instalar "Servicios de Google Play para RA" si falta.
- En teléfonos sin ARCore, la calculadora y los guardados siguen funcionando.

## Cómo obtener el APK

### Opción A — Sin instalar nada (GitHub)
1. Crea una cuenta en <https://github.com> y un repositorio nuevo, por ejemplo `midefacil-ar`.
2. Sube todo el contenido de esta carpeta con "Add file → Upload files". Incluye la carpeta oculta `.github`.
3. Ve a la pestaña **Actions**. La compilación "Compilar APK" se inicia sola y tarda unos 5 minutos.
4. Cuando termine, entra a la compilación y descarga **MideFacil-AR-apk** desde la sección *Artifacts*.
5. Pasa `app-debug.apk` al celular, ábrelo y permite "instalar apps de origen desconocido".

### Opción B — Android Studio
1. Instala Android Studio desde <https://developer.android.com/studio>.
2. Elige **File → Open** y abre esta carpeta. Espera a que termine de sincronizar Gradle.
3. Conecta tu teléfono con la depuración USB activada y pulsa ▶ **Run**.

## Consejos para medir con precisión
- Al abrir la app, mueve el teléfono despacio unos segundos para que reconozca el ambiente.
- Necesitas buena luz. Las superficies lisas y de un solo color (paredes blancas, vidrio) se detectan peor.
- Acércate a los extremos al marcar los puntos. Lo normal es 1–2 cm de error en distancias cortas y un poco más en distancias largas.

## Estructura del código
```
app/src/main/java/pe/midefacil/medidas/
  MainActivity.kt        Pantalla de cámara, permisos, sesión ARCore, guardar
  ArRenderer.kt          Bucle AR: detección de superficies, puntos, imán, medidas
  BackgroundRenderer.kt  Dibuja la imagen de la cámara (OpenGL ES 2)
  OverlayView.kt         Dibuja líneas, puntos, etiquetas y punto de mira
  Model.kt               Geometría (distancia, perímetro, área 3D) y formatos
  Store.kt               Guardado local en JSON y exportación CSV
  CalcActivity.kt        Calculadora m² / m³ / metro lineal
  SavedActivity.kt       Lista de guardados
```
