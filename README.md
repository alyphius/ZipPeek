# ZipPeek

Offline Android archive manager. **Open File** opens ZIP, RAR, 7Z, TAR, GZ (and .tar.gz/.tgz), BZ2, XZ and ISO. Find archives in folders you grant, browse them, preview files inside, extract, and create ZIPs.
Kotlin, Jetpack Compose (Material 3), MVVM, Hilt, Room, Coroutines/Flow. minSdk 26, compileSdk 35. No INTERNET permission.

## Build
1. Open this folder in Android Studio (Koala or newer, JDK 17). Studio creates the Gradle wrapper and syncs.
2. Run the `app` configuration on a phone, or: `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`.
3. Release: create a keystore, add a `signingConfigs` block, then `./gradlew assembleRelease`.
4. Unit tests: `./gradlew test`.

## How it works
- Storage: Storage Access Framework only (OPEN_DOCUMENT, OPEN_DOCUMENT_TREE, CREATE_DOCUMENT) with persisted permissions, plus a MediaStore query. Restricted folders are never scanned and the UI says so.
- ZIP reading: commons-compress `ZipFile` over a seekable channel, so entries are streamed and the archive is never loaded into memory.
- Safety: `PathGuard` blocks `..`, absolute and drive paths (ZIP Slip); duplicates get "(1)"; overwrite is confirmed; archive contents are never executed and `apk/exe/sh/...` are refused for Open with.
- Preview: text/code, JSON, CSV table, HTML (JavaScript and network off), DOCX text, images, PDF (PdfRenderer), audio/video (Media3), hex view for unknown types. PDF/media/images use a cache copy in `cacheDir/preview`, cleared at app start and from Settings.

## Archive formats
Format is detected from file contents first, then the extension. ZIP/7Z/TAR/GZ/BZ2/XZ use commons-compress (+xz), RAR uses junrar, ISO uses a small built-in ISO 9660 reader (Joliet names supported).
Limits: RAR5 is not supported by junrar (RAR4 and older work); RAR is copied to a temp cache file first; encrypted 7Z/RAR are refused with a message; UDF-only ISOs (some Blu-rays) are not readable; large solid 7Z files can be slow to open single files; GZ/BZ2/XZ without TAR contain one file. Creation is still ZIP only. Non-archive files are rejected with a clear message.

## Known gaps (not done yet)
- Password-protected entries are detected and skipped with a message; decryption is not implemented.
- Extraction and creation run in the ViewModel scope, so they stop if the app is killed. Move them to a foreground service or WorkManager for true background runs, and add completion notifications.
- PDF text search is not available (PdfRenderer does not support it).
- Instrumented tests for storage, playback, large archives and permissions are listed in your spec but only unit tests exist here.
- This code was written without an Android toolchain in the environment, so it has NOT been compiled or run. Expect to fix some compile errors on first sync.
