# Tathya Studio 2.0 Beta

Native Android app built with Kotlin and Jetpack Compose. This repository is independent from the original `tathya-studio` repository.

## Current capabilities
- First-run PIN setup and PIN unlock.
- Encrypted local credential storage.
- GitHub App Device Flow sign-in. No Personal Access Token or Client Secret is entered into the app.
- GitHub user access token is restricted to this repository and stored in Android encrypted preferences.
- ZIP project selection and streaming split into 20 MiB chunks.
- Direct chunk upload to a private GitHub Release.
- GitHub Actions workflow dispatch, progress polling and MP4 download.
- App updates distributed through GitHub Releases.

## Rendering architecture
1. Android selects a Remotion ZIP and prepares 20 MiB chunks.
2. The user authorizes the GitHub App once through Device Flow.
3. Android creates a private source Release and uploads each ZIP chunk as a Release asset.
4. Android dispatches `.github/workflows/render.yml` with the source Release tag.
5. GitHub Actions downloads and combines the chunks, installs the Remotion project's dependencies, renders H.264 MP4 and uploads the result to a `render-<job-id>` Release.
6. Android polls the source Release metadata for progress and downloads the MP4 directly from GitHub.

No Render service, external Gateway server, hard-coded Personal Access Token, or server-side GitHub credential is required. The GitHub App must be installed only on `erivobd/tathya-studio-2` with Contents read/write and Actions read/write permissions.

## Build
GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on each push to `main` and publishes it as a prerelease. Debug APKs are for testing and are not a Play Store production release.
