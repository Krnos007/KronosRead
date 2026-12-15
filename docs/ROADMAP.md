# KronosRead roadmap

- **0.1.0** Base Android app, TXT import and offline library, KMP core, Actions build.
- **0.2.0** Room database, durable reading progress, bookmarks and annotations.
- **0.3.0** PDF and EPUB reading engines.
- **0.4.0** Offline translation provider abstraction, ML Kit language models downloaded on demand, and reader translation panel.
- **0.5.0** Android TTS, then optional offline neural voice engine after license/ABI review.
- **0.6.0** Web source profiles and respectful batch downloads.
- **0.7.0** Cleaning, substitutions, contextual filters and reversible processing variants.
- **0.17.0** Reset reader/TTS state between books and restore scroll position safely.
- **0.18.0** DOCX text extraction from Word Open XML packages.
- **0.18.1** DOCX MIME registration for Android Open with/Share intents.
- **0.18.2** Background-style external import: Add to library and return to caller without opening the reader.
- **0.19.0** EPUB chapter list and in-reader chapter jump navigation.
- **0.20.0** Offline TTS sleep timer presets (15/30/45/60 minutes) and cancellation.
- **1.0.0** Accessibility, backup/restore, performance and security review.

Each release must be built and tested in CI before being described as installable.
