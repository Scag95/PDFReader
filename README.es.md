<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-full-dark.svg">
    <img src="docs/assets/logo-full.svg" width="360" alt="PDFReader">
  </picture>
</h1>

<p align="center">
  <b>Lee, edita y organiza tus PDF. Sin anuncios, sin cuentas, nada sale de tu teléfono.</b><br>
  Lector y editor de PDF gratuito para Android.
</p>

<p align="center">
  <a href="https://github.com/Scag95/PDFReader/releases/latest"><img src="https://img.shields.io/github/v/release/Scag95/PDFReader?label=descargar&color=black" alt="Última versión"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-black" alt="Android 8.0+">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-Apache--2.0-black" alt="Licencia Apache-2.0"></a>
</p>

<p align="center">
  <a href="README.md">English</a> · Español
</p>

<p align="center">
  <img src="docs/screenshots/home.png" width="22%" alt="Inicio">
  <img src="docs/screenshots/reader.png" width="22%" alt="Lector">
  <img src="docs/screenshots/tools.png" width="22%" alt="Herramientas">
  <img src="docs/screenshots/settings-dark.png" width="22%" alt="Ajustes en modo oscuro">
</p>

## Por qué PDFReader

- **Privado por diseño.** La app no tiene permiso de internet. Tus documentos se procesan en el teléfono y nunca se suben.
- **Sin anuncios, sin suscripciones, sin registro.** Todas las herramientas son gratis.
- **Motor nativo rápido.** El procesamiento usa el motor [pdfcraft](https://github.com/storytold/pdfcraft), compilado desde Rust.

## Funciones

### Lector
- Desplazamiento continuo o página a página, zoom con dos dedos.
- Modos de lectura: **Normal**, **Noche** y **Sepia**.
- Índice, marcadores y miniaturas de páginas.
- Buscar, copiar texto, ir a una página.
- Abre PDF directamente desde Archivos, WhatsApp, el correo o cualquier app; compártelos o ábrelos con otra app.
- PDF protegidos con contraseña.

### 23 herramientas PDF
| Organizar | Convertir | Editar | Seguridad |
|---|---|---|---|
| Unir PDF | Comprimir | Editar texto | Proteger con contraseña |
| Dividir | Imagen a PDF | Marca de agua | Desbloquear |
| Rotar páginas | PDF a imagen (JPG/PNG) | Numerar páginas | Censurar (borrado permanente) |
| Eliminar páginas | Extraer imágenes | Recortar | Editar metadatos |
| Reordenar páginas | Escala de grises | Redimensionar | |
| Extraer páginas | | Aplanar | |
| Organizar páginas | | Firmar (dibujar o subir una imagen) | |
| | | Anotar | |

Abre cualquier herramienta desde el lector con el botón **Editar** y el documento actual ya viene cargado. Los resultados se guardan en `Download/PDFReader`.

### A tu gusto
- Tema claro y oscuro, según el sistema o tu elección.
- 7 paletas de color, incluido el color dinámico de Material You.
- Disponible en español, inglés, portugués (Brasil) y francés.

## Descarga

- **GitHub:** descarga el APK de la [última versión](https://github.com/Scag95/PDFReader/releases/latest) y ábrelo en tu teléfono (permite instalar desde el navegador o el gestor de archivos cuando Android lo pida).
- **Google Play:** próximamente.

Requiere Android 8.0 o superior.

## Privacidad

PDFReader no recopila, guarda ni comparte datos personales. No tiene acceso a internet, analíticas ni anuncios. Lee la [política de privacidad](docs/PRIVACY.md) completa.

## Apoyo

PDFReader es gratis y no tiene anuncios. Si te resulta útil, puedes [invitarme un café en Ko-fi](https://ko-fi.com/scag95). Es totalmente opcional y no desbloquea nada: todos tienen la misma app.

## Comentarios

¿Encontraste un error o tienes una idea? [Abre un issue](https://github.com/Scag95/PDFReader/issues).

## Para desarrolladores

Compilación, firma y estructura del proyecto: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) (en inglés).

## Licencia

PDFReader se publica bajo la [Licencia Apache 2.0](LICENSE). Incluye el motor [pdfcraft](https://github.com/storytold/pdfcraft) (MIT OR Apache-2.0); consulta [NOTICE](NOTICE).

Hecho por Scag95.
