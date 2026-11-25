# Protocolo de fotos para entrenar el reconocimiento (plan IA, fase 2.2–2.3)

Sirve para las sesiones de fotos del equipo. Lo que se consiga con este protocolo será el
primer dataset real de Collectioneer. Hasta ahora no existe ninguna foto real.

## 1. Qué se fotografía

- **Solo objetos reales** que tú tengas o que puedas fotografiar con permiso de su dueño.
- **Nunca** uses imágenes de tiendas, de webs ni de catálogos, ni capturas de pantalla.
- Cada objeto pertenece a **una sola** categoría de la taxonomía
  (`src/main/resources/taxonomy/categories-v1.json`):

| Carpeta | Qué va |
| --- | --- |
| `videojuego` | Cartuchos, discos y juegos completos (con o sin caja) |
| `consola` | Consolas de sobremesa y portátiles, mandos y accesorios |
| `carta-tcg` | Cartas coleccionables y deportivas, sueltas o gradeadas |
| `lego-set` | Sets de LEGO y de construcción |
| `figura` | Figuras de acción, estatuas, vinilos de colección |
| `reloj` | Relojes de pulsera y de bolsillo |
| `vinilo-disco` | Discos de vinilo, CD y casetes |
| `memorabilia` | Autógrafos, entradas, camisetas y recuerdos |

## 2. Cómo se fotografía cada objeto

Toma entre **4 y 6 fotos por objeto**:

1. Frente, con el objeto ocupando al menos la mitad del encuadre.
2. Dorso.
3. Etiqueta, número de serie o texto impreso, legible.
4. Ángulo de 45°.
5. Con su caja o empaque, si lo tiene, y sin ella.
6. Al menos 2 condiciones distintas entre las fotos del mismo objeto: luz natural y luz artificial, y 2 fondos (mesa y tela, por ejemplo).

Evita:

- **Personas, caras, documentos, pantallas con datos y el interior reconocible de una casa.**
- Fotos movidas o con reflejos que tapen el objeto.
- Varios objetos distintos en la misma foto.

Usa el teléfono en la resolución por defecto (JPEG), sin filtros.

## 3. Carpetas

```
data/raw/<categoria>/<objeto>/<foto>.jpg
```

- `<objeto>`: un nombre único por objeto **físico**, por ejemplo `reloj-seiko-6139-diego`. Todas las fotos de ese objeto van ahí.
- **El mismo objeto nunca va en dos categorías**, ni en `data/raw` y `data/golden` a la vez.
- Las fotos **no se suben al repositorio** (`data/` está en `.gitignore`). Se guardan en el almacenamiento privado del equipo.

Antes de entregar las fotos, revisa la carpeta y quita los metadatos (GPS, modelo del teléfono, fecha):

```bash
python check_capture.py --data data/raw --strip-exif --out reporte-semana.md
```

El reporte muestra, por categoría, cuántas fotos y objetos hay frente al **mínimo** (30 fotos de 5 objetos) y la **meta** (100 fotos de 20 objetos). El comando termina con error si hay carpetas que no son categorías de la taxonomía o fotos fuera de la carpeta de un objeto.

## 4. Golden set (evaluación, nunca entrenamiento)

- 15 objetos por categoría, 4 fotos cada uno (unas 480 fotos). Deben ser **objetos distintos** de los del entrenamiento.
- Incluye fotos difíciles a propósito: borrosas, con reflejos, réplicas y objetos que no son coleccionables (estos van en una carpeta aparte, fuera del golden etiquetado, para medir abstenciones).
- Se congela una sola vez y no se vuelve a editar:

```bash
python check_capture.py --data data/golden --strip-exif
python freeze_golden.py --data data/golden --out data/golden-v1
python prepare_dataset.py --data data/raw --out data/prepared --exclude data/golden-v1/manifest.csv
```

Si hay que cambiarlo, se crea `golden-v2`; nunca se edita `golden-v1`.

## 5. Cesión de fotos de terceros

Cualquier foto que no sea tuya, o de un objeto que no es tuyo, necesita una cesión firmada **antes** de usarla. Modelo:

> Yo, ______________________ (DNI ____________), autorizo a Collectioneer a usar las
> fotografías que entrego el ___/___/______ (___ fotos, objetos: _______________________)
> para entrenar y evaluar su sistema de reconocimiento de objetos coleccionables.
> Las fotos no se publicarán ni se venderán, se guardarán en almacenamiento privado y solo
> las verá el equipo que revisa las etiquetas. Puedo pedir que se borren en cualquier momento
> escribiendo a ______________________; se borrarán del dataset y no se usarán en modelos
> entrenados después de mi pedido.
>
> Firma: ______________________   Fecha: ___/___/______

Guarda las cesiones firmadas fuera del repositorio, junto a la lista de objetos que cubren.

## 6. Fotos de la app

Los usuarios que activan "Ayudar a mejorar el reconocimiento" aportan fotos desde la app.
Esas fotos entran al dataset **solo después de que un administrador las revisa** en la cola de
curación (`/api/v1/admin/recognition/review`).
`export_training_data.py` exporta por defecto únicamente las fotos que un curador aceptó o corrigió.
