# Changelog

User-facing release notes for StreamFlow. Every tagged release (`vX.Y.Z`) must include a matching section below before publishing.

## v0.17.4

- Fixed TV Back navigation from movie/show details so focus returns to the exact poster you opened instead of jumping back.
- Improved Movie & TV Details layout so the full backdrop poster, synopsis, and Play button fit cleanly on TV screens, with smoother stepping down to Episodes and You May Also Like.
- Smoother D-pad focus animations and faster scrolling across Discover, Hero, and Details on both TV and mobile.
- Optimized the Hero banner (isolated page updates, merged fades, paused auto-rotation when off-screen, right-sized artwork, and cleaner mobile Continue Watching layout).
- Refreshed the Native Video Player with crisp vector seek/play HUD icons, accumulated rapid seek indicators (`+20s`, `+30s`), compact single-screen controls (no sideways scrolling), and top-right Aspect / External / Lock buttons.
- Added a **Next Ep** button for series episodes and a **Better Server** highlight that jumps straight to the highest-ranked available backup server.
- Fixed Continue Watching resume failures and stuck error popups by verifying native-compatible streams before playback, attaching live fallback servers on resume, and auto-focusing error dialog actions for D-pad navigation.
- Fixed multi-audio detection false positives and added readable audio track labels in the Audio picker.
- Eliminated the brief black-to-charcoal flash on app launch.
