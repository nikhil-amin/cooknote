# ADR-0015: Photo processing with webp-imageio (libwebp)

- **Status:** Accepted
- **Date:** 2026-12-13
- **Deciders:** Project owner

## Context

Feature 008 (recipe photos) resolves open decision OD-08: every uploaded photo is re-encoded to
WebP, as a thumbnail of at most 400 px and a display version of at most 1600 px. Uploads arrive as
JPEG, PNG or WebP. The JDK's ImageIO reads JPEG and PNG but neither reads nor writes WebP. The
backend must be Java (Constitution I) and must run locally without extra installs (Constitution VII).

## Decision

- Add `com.github.usefulness:webp-imageio` (version 0.11.0, Apache-2.0) as the only image
  dependency. It registers an ImageIO reader and writer for WebP and wraps Google's libwebp 1.6.0
  through native libraries bundled in the jar for Windows, Linux and macOS.
- JPEG and PNG are read with the JDK's built-in ImageIO readers.
- The backend's run and test configuration passes `--enable-native-access=ALL-UNNAMED`, as required
  for JNI libraries on Java 24 and later.
- All image handling stays in the `photo` capability. Untrusted files reach the native decoder only
  after size, type, signature and pixel-dimension checks done in Java
  (`specs/008-recipe-photos/research.md` R2, R3).

## Consequences

- WebP output and input work on every developer machine with no extra installation.
- The backend now loads native code. A libwebp security fix requires updating this dependency;
  the version is pinned in `pom.xml` and is reviewed whenever dependencies are updated.
- `kotlin-stdlib` arrives as a transitive dependency.
- The Linux x86_64 native library needs glibc 2.28 or later, relevant only if the backend is later
  run in a Linux container (deployment is out of scope, ADR-0010).

## Alternatives considered

- TwelveMonkeys `imageio-webp`: pure Java, but it only reads WebP.
- `org.sejda.imageio:webp-imageio`: the same approach with an older libwebp and less activity.
- Google's `cwebp` command-line program: every developer would have to install it.
- JDeli: a commercial license.
- JPEG output with the JDK alone: rejected by the owner when resolving OD-08.
