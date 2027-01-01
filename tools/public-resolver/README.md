# PublicResolver

A standalone Java command-line tool for resolving one public YouTube video. It uses [NewPipeExtractor 0.27.3](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.3). Input is one canonical HTTPS watch URL on standard input. Output is one JSON object with the video ID, title and public media formats, or a fixed error code. Successful output can contain short-lived media links. Keep it out of logs and bug reports.

The tool has no account store. It rejects arbitrary hosts, does not follow redirects, and only accepts direct HTTPS media from the video CDN. It stops on login, human verification, payment or age restrictions. It downloads no media itself. The Android host uses a separate process, checks the read-only CLI against the signed APK, limits response size and time, and hands validated format descriptions to the existing local download worker.

## Build and test

Use JDK 17 on PATH, Android SDK 37.0 in ANDROID_HOME, Python 3.11, curl, FFmpeg and ffprobe. From the repository root run

```sh
python3.11 -IBS tools/public-resolver/build.py --verify
```

This fetches pinned build inputs and verifies their SHA-256 hashes. It compiles the JVM tool, tests the extractor with synthetic data, validates the audio/video merge and rebuilds the Android archive with D8 9.6.3. Use `--offline` with a populated cache. Omit `--verify` to update the bundled archive after editing the code. The JVM entry point is `xyz.kinsonstudio.resolver.PublicResolver`. The Android build excludes the test fixture.

## Source and licensing

PublicResolver and ResolverTest are distributed under [GPL-3.0-or-later](../../app/src/main/assets/licenses/NewPipeExtractor-GPL-3.0.txt). The independent tool uses the unmodified NewPipeExtractor library. Its exact published source archive, including the time patterns and generated protocol classes, is included in [sources](sources/) alongside the other library sources. [dependencies.json](dependencies.json) lists artifact URLs and SHA-256 values. See [third-party notices](../../app/src/main/assets/licenses/PublicResolver.txt) for the bundled libraries. D8 is a build tool only.
