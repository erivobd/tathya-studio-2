# Tathya Studio 2.0 Gateway

Private API gateway for the native Android app. The GitHub credential stays on the server and is never embedded in the APK.

## Required environment variables
- GITHUB_OWNER=erivobd
- GITHUB_REPO=tathya-studio-2
- GITHUB_APP_TOKEN: server-side fine-grained GitHub token or GitHub App installation token. Grant this repository Contents read/write, Actions read/write, and Releases read/write.
- STUDIO_ACCESS_CODE: long random access code used by the Android client as the gateway credential.
- RENDER_WORKFLOW=render.yml
- UPLOAD_DIR=/tmp/tathya-studio-uploads

## Deploy
Deploy this folder as a separate Node 20 service. Do not point it at the old Remotion service. Set the variables above in the hosting provider's secret/environment settings. Use persistent storage for UPLOAD_DIR if the host can restart during uploads.

## API
- GET /health
- POST /api/jobs
- PUT /api/jobs/:id/chunks/:index with raw application/octet-stream body, max 20 MiB
- POST /api/jobs/:id/finalize with JSON {"compositionId":"Main","crf":"20"}
- GET /api/jobs/:id
- GET /api/jobs/:id/video
- DELETE /api/jobs/:id

All API calls except health require X-Studio-Access-Code.

## Security
The gateway access code is not a GitHub token. Keep it private and store it in Android encrypted preferences. Never commit either secret. Upload parts are temporary; configure host disk limits and cleanup policy before accepting public traffic.
