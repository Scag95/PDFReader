# Editar texto — paragraph text editing
Branch: feat/edit-text (from main a5396e6). Previous feature: odd/tasks/release-1.0.1.md.
Edit the existing text of a PDF by paragraph, on the phone, with the pdfcraft engine (pdfcraft-edit TextSession / rewrite_block). OCR deferred.

## Specs
- S1: "se puede implementar la función de editar pdf, para editar el texto de los documentos como hace pdfcraft?" + "Si. vamos a hacerlo." Engine only (S12 of odd/tasks/pdfcraft-libre.md): pdfcraft-edit text_blocks / block_overlapping / TextSession (open, layout, commit); no own PDF text code.
- S2: Mode: "Por párrafos (recomendado)" — tap a paragraph on the page, edit its text, see how it looks, lines reflow inside the paragraph width keeping its font, size and colour. When the font cannot show a character the engine sets it in Helvetica and the app says so. A draft that does not fit (layout overflow) is reported before saving.
- S3: OCR: "también integremos el OCR, es posible?" → "Dejar el OCR para más adelante". Notes for that future version: pdfcraft ocrs reads only unaccented Latin (English); models (~12 MB, CC-BY-SA-4.0, to be measured) — user: "si vienen cargados en la app son muy pesados? si pesan mucho es mejor que los descargue la primera vez con un mensaje de confirmación de que se va a conectar a internet."
- S4: Entry point: new tool «Editar texto» in the Editar category of Herramientas, so it also appears in the reader's «Editar» sheet with the open document loaded; strings in es, en, pt-BR, fr; README feature list updated.
- S5: Password-protected PDFs behave like the other Editar tools (password asked, output saved under Download/PdfCraft like the other tools).

## Tasks
- [x] T1 (S1, S2, S5) Rust bridge (rust/pdfcraft-bridge/src/text_edit.rs + JNI): list a page's paragraphs (text, rect as fractions of the displayed page, top-left origin, invisible flag), check a draft (overflow), apply one paragraph edit to a file (reports substituted font); Rust tests — inline — 10 Rust tests; one-line paragraphs grow toward the page margin (engine behaviour, as in pdfcraft desktop); multi-row paragraphs rewrap to their width
- [ ] T2 (S2, S4, S5) Android «Editar texto» screen: page view with tappable paragraph boxes, edit sheet, apply → re-render, undo last, save via the tool flow; catalog entry; strings ×4; README — inline
- [ ] T3 (S1-S5) Build, unit tests, E2E on emulator; commit — inline

## Log
- L1: "se puede implementar la función de editar pdf, para editar el texto de los documentos como hace pdfcraft?"
- L2: "Si. vamos a hacerlo. también integremos el OCR, es posible?"
- L3: Decisions (ask_user_question): edit mode "Por párrafos (recomendado)"; OCR "Dejar el OCR para más adelante"; models "si vienen cargados en la app son muy pesados? si pesan mucho es mejor que los descargue la primera vez con un mensaje de confirmación de que se va a conectar a internet."
- L4: Exploration (gentle-ai-explore): pdfcraft-edit exports text_blocks, block_overlapping, TextSession, rewrite_block, BlockStyle (width/offset reflow), LineEdit.substituted; OCR crate ocrs is English-only alphabet, models not in repo, Tesseract path is an external program (unusable on Android).
