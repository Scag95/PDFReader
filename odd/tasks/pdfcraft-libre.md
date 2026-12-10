# PdfCraft libre
Replicate every function of the reference app PDF Craft (com.mausam.pdfcraft v1.1.0) 100 % free and ad-free, with our own look (direction D "Nativo tonal", Arena palette).
Design: design/pdfcraft-libre/ (chosen: 07-nativo-paletas.html → Arena, 08-arena-oscuro.html dark).

## Specs
- S1: "vamos a replicarlo con una estitca diferente, pero añade todas las funciones." — no ads, no tracking.
- S2: Aesthetic: direction D (Nativo tonal) with the Arena palette — light: bg #f8f6f3, s1 #eeeae4, s2 #e2dcd3, primary #5b5046, primary container #e7ddd0, tertiary container #dde5e0, text #1e1b18, muted #645d56.
- S3: "implementemos el arena con su modo oscuro" — dark: bg #151311, s1 #211e1b, s2 #2e2a26, primary #d9c9b6 (on #2a2118), primary container #4a4036 (on #f1e5d7), tertiary container #33413a, text #ede7e0, muted #b3aaa0, outline #4b453f.
- S4: "deja anotado para versiones adelante, que el usuario pueda cambiar el tema." (future: user-selectable theme).
- S5: The 22 tools: Merge, Split, Compress, Rotate, Delete Pages, Reorder Pages, Extract Pages, Watermark, Page Numbers, Image to PDF, PDF to Image (JPG/PNG), Extract Images, Protect, Unlock, Metadata, Sign, Annotate, Flatten, Crop, Redact, Resize Pages, Grayscale.
- S6: Sign = "Firma visual" (draw a signature and stamp it on the page).
- S7: Redact = "Borrado real" (black box AND remove the underlying text/images).
- S8: Delivery "Por tandas": Organizar → Convertir → Editar → Seguridad.
- S9: App shell like the reference: Inicio, Herramientas (search + category filters), Archivos (sort/filter), Ajustes; reader with Normal/Noche/Sepia, continuous/single page, thumbnails, table of contents, bookmarks, go to page, share, open with, download.
- S10: Unir PDF: "cuando seleccionas un documento, se activa el boton de Elegir Otros PDF, pero aparece del mismo color por lo que es dificil de ver, cambialo por un botoón alineado a la derecha con un más y el mismo color del boton unir"
- S11: Unir PDF: "genera una pequeña prevusialización de los documentos seleccionados."
- S12: "si hay algo que no esté implementado en el motor de pdfcraft, dimelo antes de escribirlo y te o autorizo o no." — any PDF capability not provided by pdfcraft needs explicit user authorization before writing our own implementation.

## Tasks
- [x] T1 (S2, S3) Arena light/dark Material 3 theme following the system setting — inline — commit 63e0c6e (design + plan: c771ffa)
- [x] T2 (S1, S2, S3, S9) App shell in direction D (design/pdfcraft-libre/04-nativo-tonal.html, colors from 07 Arena / 08 dark): bottom navigation Inicio/Herramientas/Archivos/Ajustes; tool catalog of all 22 tools (S5) with category filters + search, tools not yet built shown as "Próximamente"; shared tool flow scaffold (pick file(s) → options → run with progress → result screen: open, share, save copy); outputs saved under Download/PdfCraft and listed in Archivos (sort by date/name, filter PDF/Imágenes); Ajustes minimal (save location info, clear cache, about, "Sin anuncios · todo en tu teléfono"); existing viewer and Organize screen still reachable — worker
- [x] T3 (S5, S8) Tanda Organizar on the T2 scaffold: Merge (multi-PDF, reorderable list), Split (page ranges or every N pages), Rotate (all or selected pages, 90/180/270), Delete pages, Reorder pages, Extract pages — after T2
- [x] T3b (S10, S11) Unir PDF UI: right-aligned "+" add button with the same color as the Unir button; small preview (first-page thumbnail) per selected document — worker
- [x] T4 (S5, S8, S12) Tanda Convertir: Compress (pdfcraft-optimize), Image→PDF (pdfcraft-create from_images_with + authorized own margin), PDF→Image (existing render + Android Bitmap.compress), Extract Images (pdfcraft-create extract_images; JPX skipped and reported), Grayscale (pdfcraft-edit convert_colours + pdfcraft-optimize recolour_image, as-is; report images left in colour) — worker
- [ ] T4b (S5) Fix T4 advisory findings (review-4e9a730a6c7a9887): R3-001 removed images reappear after '+' in Imagen a PDF; R3-002/R4-003 PDF→imagen and Extraer imágenes leave partial outputs on failure (write to temp, publish at end); R3-003/R4-004 cache copies leak if copyToCache fails midway; R3-004/R4-002 extract keeps all images in memory, compress/grayscale double-copy input; R4-001 wrap all JNI entry points in catch_unwind → RuntimeException; R3-005 add a Rust test for the extract manifest format. Also: Spanish messages for engine errors; "Atrás" in Herramientas/Ajustes exits app; tool state lost on theme change
- [ ] T5 (S5, S6, S8) Tanda Editar: Watermark, Page Numbers, Sign, Annotate, Crop, Resize, Flatten
- [ ] T6 (S5, S7, S8) Tanda Seguridad: Protect, Unlock, Redact, Metadata
- [ ] T7 (S9) Reader: reading modes, single page, TOC, bookmarks
- [x] T9 Local build (scripts/build-local.sh, -Ppdfcraft.abis; emulator PdfCraft_API35 x86_64) — inline — commits 40b888c + hardening (next)
- [ ] T8 (S4) FUTURE VERSION: theme selector in Ajustes (Sistema / Claro / Oscuro), persisted; PdfCraftTheme(darkTheme) is the hook

## Log
- L1: "lee el proyecto. vamos a mejorar la implementación. en el mobile conectado hay una app que se llama PDF Craft, es una implementación de otra persona del mismo proyecto que yo estaba montando. sin embargo, esa implementación tienen publicidad y yo odio la publicidad, por lo que quiero hacer lo mismo pero 100% libre y sin publi. abre la app en cuestion, toma pantallazos de cada parte y vamos a replicarlo con una estitca diferente, pero añade todas las funciones."
- L2: Decisions: Firmar → "Firma visual"; Censurar → "Borrado real"; Entregas → "Por tandas". Directions A–C rejected ("no me gusta ninguno"); D chosen; palette "me gusta el arena, proponme también un modo oscuro".
- L3: "Vale, ahagamos algo, implementemos el arena con su modo oscuro, deja anotado para versiones adelante, que el usuario pueda cambiar el tema."
- L4: Reference capture: per-tool option screens were not captured (automation unreliable); user chose "Seguir con lo que hay". Local build toolchain absent (no gradle/cargo/NDK): APK builds only in CI.
- L5: T1 done in 63e0c6e (theme, 90+/31-). Slice note: c771ffa is ~1.5k lines of design HTML artboards (non-runtime); runtime slice is only 63e0c6e. Not compiled locally (no toolchain): CI build pending.
- L6: "intenta compilar la apk en local e instalala en el elmulador para probarl". Local toolchain: rustup (aarch64/x86_64-linux-android), cargo-ndk 4.1.2, NDK 27.3, JDK temurin-17 + Gradle 8.11.1 via mise. scripts/build-local.sh arm64-v8a x86_64 → BUILD SUCCESSFUL, 27 MB APK; installed on emulator; PDF opened via picker and rendered; Arena light and dark verified by screenshots.
- L7: Native review review-36f4f109205566d0 approved 40b888c with 8 advisory findings (R3-001..005, R4-001..003); all addressed in the follow-up hardening commit (fail-fast NDK/JDK/Gradle, no rm -rf of a dirty pdfcraft checkout, icon check, empty pdfcraft.abis rejected). Rebuild OK, empty-abis → exit 1 with message, reinstalled on emulator.
- L8: "no vamos a usar github action por ahora. vamos a desarrollar las herramientas que miraste de la app en el cel. podrias iniciar?" → builds are local only (scripts/build-local.sh), testing on emulator PdfCraft_API35. Defaults chosen by the agent where the reference app's option screens were not captured: outputs in Download/PdfCraft, tool flow file → options → result.
- L9: T2 done by worker (build OK x86_64, installed on emulator, screenshots light/dark of Inicio/Herramientas/Archivos/Ajustes, viewer still opens). Not exercised: OutputStore save path and API 26-28 fallback (no tool writes outputs yet). User asked: "haz un push de lo que tenemos a la rama main".
- L10: T3 done by worker: 6 Organizar tools end-to-end on emulator (outputs pulled and checked: merge 10p order kept, split ranges/every N, rotate 180 on p2-3, delete, reorder, extract incl. password PDF). cargo test 5/5 (RED observed), PageRangesTest 10/10 (RED = missing functions). Found T2 bugs: duplicate entries in Archivos; back from viewer opened via Archivos exits the app.
- L11: Fixed T2 defects (worker): Archivos dedupe via pure dedupeRecents (FileListMergeTest 4/4, RED observed) and BackHandler viewer→tab / organize→viewer; verified on emulator with screenshots.
- L12: "Vamos a trabajr sobre UnirPdf. 1. cuando seleccionas un documento, se activa el boton de Elegir Otros PDF, pero aparece del mismo color por lo que es dificil de ver, cambialo por un botoón alineado a la derecha con un más y el mismo color del boton unir 2. genera una pequeña prevusialización de los documentos seleccionados."
- L13: T3b done (worker): + button (primary role, same as Unir) appends PDFs; 48x64dp first-page thumbnails; AppendPickedTest 3/3 (RED compile). Emulator: a+b merge output verified 10 pages with qpdf; screenshots light/dark.
- L14: "Si arranca con el T4, si hay algo que no esté implementado en el motor de pdfcraft, dimelo antes de escribirlo y te o autorizo o no."
- L15: pdfcraft coverage for T4 (explorer): all 5 provided; gaps → user decisions: "Autorizo margen propio" (Image→PDF margin, own code authorized), "Codificador de Android" (PDF→image via Bitmap.compress), "Omitirlas y avisar" (JPEG 2000 in extract images), "Usar pdfcraft tal cual" (grayscale partial, report what stays in colour). Do not add pdfcraft-engine (heavy).
- L16: T4 done (worker): 5 Convertir tools via pdfcraft-optimize/create/edit (+model); own code only the authorized margin, Bitmap.compress and UI glue. cargo test 19/19 (RED 10 failing stubs), JVM 31/31. Android check both ABIs OK; arm64 .so 7.4→12.6 MB. E2E on emulator verified (compress 1.9MB→173KB, image→PDF A4 margins 28.35pt, PDF→image dims, extract 3 imgs + JPX skipped, grayscale saturation 0). Known limits: EXIF orientation ignored by pdfcraft; compress keeps encryption; some engine messages in English.
- L17: User: "cuando acabes, instala el apk en el cel conectado." / "Luego cierra la sesión. y guarda los pasos siguientes." T4 native review approved with 9 advisory findings → T4b. Session closed after installing the arm64 APK on the S22.

## Next steps (resume here)
1. T4b: fix the T4 review findings listed in Tasks (start with R4-001 catch_unwind and R3-001 Imagen a PDF).
2. T5 Editar: Marca de agua, Numerar páginas, Firmar (visual, S6), Anotar, Recortar, Redimensionar, Aplanar. Check pdfcraft coverage first (crates annot, edit, sign, forms, organize page boxes) and ask the user before any own implementation (S12).
3. T6 Seguridad: Proteger/Desbloquear (crypt/cos SaveOptions), Censurar with real removal (redact, S7), Metadatos.
4. T7 Lector: Normal/Noche/Sepia, página única, índice (outline), marcadores.
5. T8 (future): theme selector in Ajustes.
How to build/test: `./scripts/build-local.sh x86_64` (emulator `emulator -avd PdfCraft_API35 -gpu host &`), `./scripts/build-local.sh arm64-v8a` for the S22 (`adb -d install -r android/app/build/outputs/apk/release/app-release.apk`). Tests: `cd rust/pdfcraft-bridge && cargo test`; Gradle `testReleaseUnitTest -Ppdfcraft.abis=x86_64` with ANDROID_HOME and JAVA_HOME=$(mise where java@temurin-17). Branch feat/pdfcraft-libre (local, ahead of origin/main 4ddab8b; no push since T2).
