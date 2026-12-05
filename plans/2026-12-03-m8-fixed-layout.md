# M8 fixed-layout reader implementation plan

Build one Android reader for PDF, CBZ and DjVu using read-only sources. Follow specification sections 5.3, 6.5 and 10.2, the design system and the confirmed M8 decisions. Use subagent-driven development and exercise each engine through the shared viewer.

- [x] Implement a closeable page source in format/fixed with page dimensions, bounded bitmap rendering, outline, physical page labels and optional comic reading direction. Build pinned PDFium and DjVuLibre sources for all supported ABIs, document licenses and verify native packaging. Cover password and damaged-file handling.
- [x] Implement ordered CBZ pages and ComicInfo metadata. Connect all three engines to scanner metadata, retaining missing/protected history and separating scan errors from individual page failures.
- [x] Build the Compose viewer in feature/reader. Match EPUB chrome, provide Fit page and View, per-book controls, continuous and paged navigation, reading edge aware gestures, inversion, crop and accessible equivalent actions. Test the center-line transition when the lower page top crosses the viewport midpoint.
- [x] Integrate persistent physical page, zoom and normalized center, read tracking, bookmarks, whole-page and point notes. Update Room migrations when needed. Check backups, profile export, old M7 restore and Notes navigation.
- [ ] Exercise release fixtures including 500+ page PDF, scanned DjVu, damaged page and RTL CBZ. Run check and assembleRelease, inspect signed universal and ABI packaging, hand over the signed build and a device checklist. M8 stays on its feature branch pending review.
