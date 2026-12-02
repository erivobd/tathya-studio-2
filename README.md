# Tathya Studio 2.0 Beta

Native Android app built with Kotlin and Jetpack Compose. This repository is independent from the original `tathya-studio` repository.

## Current capabilities
- First-run PIN setup and PIN unlock.
- Encrypted local settings.
- ZIP project selection on Android.
- ZIP split into 20 MiB chunks without loading the whole archive into memory.
- Gateway-based upload, render dispatch, live progress polling and MP4 download.
- Remotion render workflow runs in GitHub Actions and stores output in a GitHub Release.
- No GitHub Personal Access Token is stored in or entered into the Android app.

## Architecture
1. Android app selects a Remotion project ZIP and prepares 20 MiB chunks.
2. Android uploads chunks to the separately deployed Gateway over HTTPS.
3. Gateway stores its GitHub credential only in server environment variables, assembles a temporary Git branch and dispatches `.github/workflows/render.yml`.
4. GitHub Actions installs the Remotion project dependencies, renders H.264 MP4 and uploads it to a `render-<job-id>` Release.
5. Android polls progress and downloads the MP4 through the Gateway.

The old repository and its old Render service are not runtime dependencies.

## Gateway deployment required before cloud rendering
The app's render screen requires a separately deployed service from the `gateway/` directory. The source and Dockerfile are included here, but the service is not automatically deployed by building the APK.

Deploy as a Node 20 Docker service and configure:
- `GITHUB_OWNER=erivobd`
- `GITHUB_REPO=tathya-studio-2`
- `GITHUB_APP_TOKEN`: server-side fine-grained token or GitHub App installation token. Grant this repository Contents read/write, Actions read/write and Releases read/write.
- `STUDIO_ACCESS_CODE`: a long random private code. Enter this code in the app's Gateway settings.
- `RENDER_WORKFLOW=render.yml`
- `UPLOAD_DIR`: writable persistent directory recommended for the service.

Do not put GitHub tokens in the APK, source files, or chat. Do not deploy the Gateway against the old Remotion repository or old service. The Gateway must use HTTPS.

See [gateway/README.md](gateway/README.md) for deployment and API details.

## Build
GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on each push to `main`. Debug APKs are for testing and are not a Play Store production release.
