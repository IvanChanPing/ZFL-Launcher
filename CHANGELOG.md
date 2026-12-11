# Changelog

- 2026-12-11 18:30 — New option "Close: app's last screen" (Animation tuning → Close, off by default). With the new optional accessibility service "ZFL app close snapshot" turned on, ZFL takes a picture of the app you opened from an icon every half second while it is in front (kept only in memory), stops as soon as the home screen or recents comes in front, and the closing card then starts as that picture and shrinks into the icon, fading into the icon between the close colour points. Without the service, or when a capture fails (secure apps), the close is unchanged. Separate service from Island, so Island still cannot read the screen. Preview builds send one status line per close (counts only, never the picture) to the box log. Labels in all 15 languages; tuning test updated. Not tried on a phone yet.

- 2026-12-08 19:45 — Preview CI: the new APK signer check stopped the d8ac61c build even though the runner restored the right key. The check now prints what the signing tool reports and accepts the APK only if every reported signer is the fixed key (it still fails on an empty or different signer).

- 2026-12-08 19:10 — Dock on open is back to the earlier look (it starts sliding down right away and is gone at about 300 ms), as preferred on the phone; the 18:17 "forward wait" dock change is undone. The Dock delay slider works as it did before. The other review fixes stay: all icons fly in when the original icon is not on screen at full size, and corner icons on tall grids move.

- 2026-12-08 12:30 — Close has its own colour points: the card keeps the app colour until it has shrunk to 51% and is fully the icon again by 22% (measured from the 07:04 phone recording; before, the close used the open's 85%..50%, so with Icon at splash size the card was already the icon's blue while still large and the icon looked smaller-bigger-smaller). Two new sliders under Close, "Close: colour until" and "Close: icon by", translated in all app languages. Host test added.

- 2026-12-08 11:30 — Close starts as the closing app's background colour again: the card begins fully opaque in the app colour (the same colour the open ends on) and turns back into the icon as it shrinks, instead of starting as the plain icon (undoes the 10:55 change). Nothing on the card fades in. With Icon at splash size on, the close starts at the app colour and turns back into the icon's own colour.

- 2026-12-08 11:10 — "Icon at splash size" reworked: the card is now the icon's own background colour (sampled from the icon's edge) that blends into the app's splash colour as it grows, with the icon drawn on top at its own size, capped at the splash icon size. The blown-up icon and the fading copy are gone in this mode; on close the card stays the icon colour with the icon at its size. Description updated in all languages.

- 2026-12-08 10:55 — Close starts at zero colour alpha: the closing card is the plain app icon from the first frame and shrinks into place, with no app-colour layer, no splash-size icon and nothing fading in (the earlier close faded from the app colour back to the icon). Open is unchanged.

- 2026-12-08 06:45 — New close defaults from the phone tuning: Close time 512 ms (was 525) and close easing cubic-bezier(0.13, 0.15, 0.02, 1) (was 0.4, 0, 0.2, 1); Per-ring close stays off. Reset to defaults now gives these values. Host tests updated.

- 2026-12-08 04:50 — New "Icon at splash size" switch (Animation tuning → Colour and corners) with a "Splash icon size" slider (default 216 dp): as the card turns into the app colour, a centred copy of the icon at splash size fades in on top, so icon artwork such as the text "77" ends at the size the app's own splash screen shows instead of blown up to full screen. Off by default; translated in all app languages.

- 2026-12-08 04:30 — Animation tuning page translated: all 41 labels and descriptions now exist in every app language (be, de, es, fr, it, ja, kk, pl, pt, ru, sr, tr, uk, zh-Hans) like the rest of the settings; the page ships in the same PR as the animation.

- 2026-12-08 04:10 — Every slider on the Animation tuning page now has a one-line description under its title (labels kept in strings.xml, English only for this developer page). Review fixes: splash colours are read from the app as installed for the icon's own user (work-profile apps no longer fall back to white); the colour cache is bounded, keyed by the whole configuration, and no longer keeps transient failures; the card outline reuses one path instead of allocating every frame; the open/close timing defaults now live in Tokens (values unchanged); LauncherActions.launchFromIcon declares its Unit return type.

- 2026-12-08 03:30 — New "Per-ring close" switch in Settings → Animation tuning → Close. When on, each app card closes with its own ring of icons like the earlier builds: the middle icon lands at the Close time, edge and dock icons later together with the icons around them (the close easing sliders are not used). Off (default) keeps the same eased close for every icon. Host tests cover both.

- 2026-12-08 03:05 — Preview APK is about 1 MB bigger (new assets/build-size-marker.bin, 1 MB of random bytes that do not compress) so this build is easy to tell apart from the last one by its file size. It is not used by the app and stays out of the upstream PR.

- 2026-12-08 02:30 — Eased close and a new Animation tuning page. The app card now closes on a smooth ease (cubic-bezier 0.4, 0, 0.2, 1 over 525 ms) instead of starting at full speed. New Settings row "Animation tuning" (under App Animations) opens a page of sliders for every part of the motion: press time and size, grow time, open easing (x1, y1, x2, y2), close time and easing, where the splash colour starts and ends, the full-screen corner (0 = the phone's own), the other icons' timing and spread, and the dock delay, plus Reset to defaults. Values are saved like the other settings and used on the next open/close. Host tests updated.

- 2026-12-08 01:50 — Closing from an icon at the edge of the screen (or the dock) is as quick as from the middle: every app card now shrinks back on the centre icon's timing (about 525 ms) instead of its outer ring's slower one (about 1 s). The icons flying back around it keep their timing. The now-unused per-ring card plumbing is removed. Host tests updated.

- 2026-12-08 01:20 — Open and close are slower and the card corners are never sharp. Open: press and grow are 225 ms each (were 150). Close: a grid icon's card runs its own ring's curve stretched 1.5x (a centre icon now lands at about 525 ms instead of 350); the icons around it keep their timing. Corners ease from the icon's rounding to the phone screen's own corner radius (read from the display, 24 dp if it reports none) and back on close, never sharper than the enlarged icon's own corner. The icon-to-splash-colour look of the previous build is unchanged (the icon-stays version, 81ddfa7, is undone). Host tests updated.

- 2026-12-08 00:30 — App card is now the icon itself: on open the tapped icon grows (one even scale, cropped, never stretched) and from halfway changes into the app's splash colour while it keeps growing, fully coloured at 85%; closing is the exact reverse. No separate colour card grows out from behind the icon any more. Corners follow the enlarged icon's own corner, so they flatten early instead of staying round until the card is nearly full. The 240 dp icon-size cap is removed (the icon no longer sits on the card). New host tests for the colour change and corner curve.

- 2026-12-07 23:40 — Removed the temporary splash-colour logging (no more uploads to the box). The card icon size limit (240 dp) now lives in Tokens as AppCardIconMax, per the project rule that sizes come from Tokens.

- 2026-12-07 23:05 — Back to the per-icon close (each card lands with its own ring of icons): the "land with the first ring" close felt too fast on the phone, so it and its live close-time tuning are undone. The icon on the app card now grows only to the size of the app's own splash icon (240 dp) instead of the full screen width, so it no longer jumps smaller when the app appears (phone recordings: card icon was about 1.9x the splash icon).

- 2026-12-07 23:40 — Faster close: the app card now shrinks on its own icon's ring curve and lands together with the icons around it, instead of following the outermost ring and waiting for the whole grid (a centre icon's card now lands at 350 ms, ring 1 at 780 ms; previously 855 ms on a 3-ring page). The other icons' fly-in timing is unchanged; dock icons keep the old card timing. Host test added.

- 2026-12-07 21:40 — TEMPORARY diagnostics: SplashColors logs each app's theme, splash and window background values plus the resolved card colour (tag ZFLSPLASH) and uploads them to the box (imelog/zfl-splash), to find why the app card stays white. To be removed once the cause is fixed.

- 2026-12-07 18:30 — Fixed preview signer, take two: d8eee9c's APK was still signed with a different key (938a09d0...), because writing ~/.android/debug.keystore did not reach the debug build. CI now passes the keystore path as ZFL_DEBUG_KEYSTORE_FILE and the debug signingConfig reads it explicitly (expected signer 2e32612d...d834).

- 2026-12-07 17:55 — App card keeps the icon at its own shape: one uniform scale, centred on the card, instead of stretching the artwork to the whole card (the open and return showed a full-screen stretched icon in the 13:43 and 13:47 recordings; the demo shows a square, centred icon). Preview CI now restores a fixed debug keystore from the ZFL_DEBUG_KEYSTORE_BASE64 secret (signer SHA-256 2E:32:61:2D...D8:34), so each preview installs over the last one. Device look pending.

- 2026-12-07 14:52 — Original Compose launch/return overlay replaces rejected integration on a clean upstream base; generation and readiness regression tests pass. No Android build/UI/performance verification; no publication.

- 2026-12-07 15:03 — Configure fork CI preview package com.zfl.launcher.preview and named APK artifact; syntax checks passed; no hosted build yet.

- 2026-12-07 15:13 — Add Open launcher to the main settings Home section, opening Home without selecting a default launcher; all15 labels and two translation tests checked.

- 2026-12-07 15:23 — Delivered zfl-compose-transitions-review-debug.apk from5738985/run47851845605: com.zfl.launcher.preview,66576951bytes,SHA256403c69047f0c0b44b1e871af8fdb46126196a466ed4ee428691f5feba68e011d; CI and HTTPS checks passed; awaiting user test before PR.

- 2026-12-07 16:10 — Remove duplicate dark launch/return overlay and obsolete state tests; dispatch app taps immediately through existing platform animation. Five Kotlin owners parse with zero parser errors;444 style findings match baseline. Source restoration/reference checks and git diff --check pass; device visual test pending. No new APK or Android compilation.

- 2026-12-07 16:40 — Restore the app card open/return animation and make it match the approved demo: white card presses to 0.84 then fills the screen (150+150 ms), the tapped icon hides, sibling icons fly out/in by ring and the dock drops/rises; the card stays full until Home is paused, the app opens with a clip-reveal from the full card plus its icon splash, and on return the card waits for Home focus (35 ms min, 48 ms stable) then shrinks into the icon (300 ms). Fixes the Home flash, the second app zoom, the overlap with the closing app, the visible duplicate icon and the dark border. ZFL's resume zoom is skipped only when the card return plays. Host tests updated; Android build and on-device look pending.

- 2026-12-07 16:31 — Restores the white app card open/return animation (press to 0.84, fill screen, clip-reveal launch with icon splash, focus-gated 300 ms shrink back into the icon), and skips ZFL's resume zoom only when the card return plays.

- 2026-12-07 17:15 — App card return now shares the sibling-icon clock (card lands on the grid's final frame, no separate 300 ms animator); card colour moved to Tokens.AppCardColor; comments no longer cite outside sources. Addresses the upstream closing review (Compose-only, no bitmaps/AndroidView, no hardcoded colour, no draw blocking, settle check, resume zoom kept as fallback). Host tests extended; Android build/device test pending.

- 2026-12-07 16:37 — App card return now runs on the same clock as the sibling icons and lands on the grid's final frame; the card colour comes from Tokens.AppCardColor.

- 2026-12-07 16:38 — Updates AppLaunchSequenceTest so the scene-2 remaining-time check expects completion at 1115ms (45 + 1070).

- 2026-12-07 17:40 — App card now uses each app's own splash background colour (activity theme windowSplashScreenBackground, else a plain windowBackground; white token fallback), resolved off the main thread per visible icon and cached by component/user/app version/night mode, so the card blends straight into the app's splash. New SplashColors.kt. Device check pending.

- 2026-12-07 16:44 — App launch card now uses the app's own splash background colour (windowSplashScreenBackground, else a plain windowBackground, else white), resolved off the main thread and cached per component/user/version/night mode.

- 2026-12-07 17:03 — Fixes the lint failure in SplashColors by reading the window and splash background colours through named @StyleableRes indices instead of plain numbers.

- 2026-12-07 17:11 — Resolves each app's splash/window background colour via Theme.resolveAttribute per attribute, dropping the TypedArray index constants.

- 2026-12-07 17:50 — App card keeps the icon at its own shape with one uniform scale, centred on the card, instead of stretching it across the whole card; preview CI signs with a fixed debug keystore so each preview installs over the last one.

- 2026-12-07 17:51 — CI restores a fixed debug keystore from a repo secret so every preview APK has the same signature and installs over the previous one.

- 2026-12-07 18:22 — Preview CI passes the fixed debug keystore path as ZFL_DEBUG_KEYSTORE_FILE and the debug signingConfig uses it explicitly, so preview APKs carry the same signer (2e32612d...d834) and install over the previous one.

- 2026-12-08 14:28 — Preview CI now requires and verifies the fixed signer before build/upload. Added tuning persistence/default/invalid-value coverage and isolated non-default motion tests. 14 shell cases and syntax checks passed; no app UI, motion or dependency changes. No Android build or Gradle test run.

- 2026-12-08 18:17 — Correct dock-delay direction and long-delay return cleanup; restore grid-only all-icons return when the original full-size icon is absent; include tall-grid corner icons in flight. Add motion/geometry regression coverage, fix splash KDoc/public return type and add nine missing historical timestamps from git provenance.26host JUnit tests,6regression checks and11Kotlin parser checks pass; no APK built or device test.
