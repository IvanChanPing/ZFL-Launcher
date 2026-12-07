# Changelog

- 2026-12-07 14:52 — Original Compose launch/return overlay replaces rejected integration on a clean upstream base; generation and readiness regression tests pass. No Android build/UI/performance verification; no publication.

- 2026-12-07 15:03 — Configure fork CI preview package com.zfl.launcher.preview and named APK artifact; syntax checks passed; no hosted build yet.

- 2026-12-07 15:13 — Add Open launcher to the main settings Home section, opening Home without selecting a default launcher; all15 labels and two translation tests checked.

- 2026-12-07 15:23 — Delivered zfl-compose-transitions-review-debug.apk from5738985/run47851845605: com.zfl.launcher.preview,66576951bytes,SHA256403c69047f0c0b44b1e871af8fdb46126196a466ed4ee428691f5feba68e011d; CI and HTTPS checks passed; awaiting user test before PR.

- 2026-12-07 16:10 — Remove duplicate dark launch/return overlay and obsolete state tests; dispatch app taps immediately through existing platform animation. Five Kotlin owners parse with zero parser errors;444 style findings match baseline. Source restoration/reference checks and git diff --check pass; device visual test pending. No new APK or Android compilation.
