# M7 data exchange implementation plan

**Goal** Give readers explicit Open Library edition matching, portable scoped exports and recoverable local backups in release 0.7.0.

Use subagent-driven development, with regression tests for each contract. Follow spec §12, the confirmed M7 decisions and the device-reviewed design system.

- [x] Implement data/matching and its Compose destination. Test exact ISBN acceptance, ambiguous/conflicting results, consent, cache, explicit resume and failure handling. Persist identifiers separately and apply chosen metadata or cover only on request. Benchmark public examples before enabling large queues.
- [x] Implement data/exchange scoped profile and CSV writers and their Compose destination. Test exact output against golden files, privacy switches, scoped totals, streaks, category eligibility, missing books and unsupported formats. Publish versioned schema and sample. Check importer documentation.
- [x] Implement local archive, validation, restore, deferred folder grants and weekly retention, with a settings destination. Exercise rollback, unsupported versions, private assets, SAF and scheduled backups. Include a restorable fixture.
- [x] Wire destinations from Settings, Books selection and book detail. Update build-time network isolation, manifest checks, release documentation and device checklist. Run check and assembleRelease, verify signature and hand over a signed APK on the milestone branch.

## Verification · 2 December 2026

The combined offline `check assembleRelease` passed. Debug and release each reported 642 passing tests, two skipped and zero failures. The release verifier confirmed the pinned Deft signing certificate, application ID, version and R8 mapping. Archive and migration fixture tests ran in the local suite. Six public Open Library lookups are recorded in the [matching benchmark](m7-open-library-benchmark.md).

The [device checklist](m7-test-checklist.md) remains open for author review, including a real upgrade, Android folder grants, scheduled backup and importer previews.
