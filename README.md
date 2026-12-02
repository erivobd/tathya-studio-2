# Tathya Studio 2.0 Beta

Native Android app built with Kotlin and Jetpack Compose. This repository is independent from the original `tathya-studio` repository.

## Current capabilities
- First-run PIN setup and PIN unlock.
- GitHub Personal Access Token (PAT) entry in Settings.
- PAT is validated against the private `erivobd/tathya-studio-2` repository before saving.
- PAT is stored locally using Android EncryptedSharedPreferences.
- ZIP project selection and streaming split into 20 MiB chunks.
- Direct chunk upload to a private GitHub Release.
- GitHub Actions workflow dispatch, progress polling and MP4 download.
- App updates distributed through GitHub Releases.

## GitHub PAT setup
Create a Fine-grained Personal Access Token restricted to this repository:
- Repository access: Only select repositories → `tathya-studio-2`
- Contents: Read and write
- Actions: Read and write
- Metadata: Read-only (GitHub required)

Enter the PAT in the app under Settings → GitHub Access Token (PAT). The token is encrypted on the Android device and is not embedded in the APK or committed to source control.

For the render workflow, optionally add the same token as a repository Actions secret named `GH_ACCESS_TOKEN` under Settings → Secrets and variables → Actions. The workflow falls back to the repository's built-in `GITHUB_TOKEN` if this secret is not configured. Never put the PAT in workflow YAML or source code.

## Rendering architecture
1. Android validates and stores the PAT locally in encrypted preferences.
2. Android selects a Remotion ZIP and splits it into 20 MiB chunks.
3. Android creates a private source Release and uploads each ZIP chunk as a Release asset using the PAT.
4. Android dispatches `.github/workflows/render.yml` with the source Release tag.
5. GitHub Actions downloads and combines the chunks, installs the Remotion project's dependencies, renders H.264 MP4 and uploads the result to a `render-<job-id>` Release.
6. Android polls the source Release metadata for progress and downloads the MP4 directly from GitHub.

No Render service, external Gateway server, GitHub App Device Flow, or hard-coded token is required.

## Build
GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on each push to `main` and publishes it as a prerelease. Debug APKs are for testing and are not a Play Store production release.
