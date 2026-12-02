# Tathya Studio 2.0

A native Android application built with Kotlin and Jetpack Compose.

## Project direction

- Native Android app, not a web app
- Kotlin + Jetpack Compose + Material 3
- Dark graphite interface with electric-blue accents
- Motion designed to feel fluid while remaining Android-native
- Modular architecture as features are introduced

## Build

The GitHub Actions workflow builds a debug APK on pushes to `main`, pull requests, or manual dispatch.

The first build is an early UI foundation. Authentication, project persistence, media upload, and rendering integration will be added in separate stages after their contracts are reviewed.

## Safety

No GitHub personal access token or private credential belongs in the Android application.
