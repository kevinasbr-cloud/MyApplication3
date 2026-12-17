# Meteo Map

An Android weather map application for Lithuania that lets authenticated users explore locations on an interactive OpenStreetMap view, filter places by name or administrative division, and inspect live weather forecasts from the Meteo.lt API.

## Features

- **Firebase Authentication:** Email and password sign-in, registration, and sign-out backed by Firebase Auth.
- **Meteo.lt API & JSON Parsing:** Fetches places and location forecasts from the Meteo.lt API using Retrofit and Gson, displaying condition, temperature, feels-like temperature, wind speed, humidity, and UTC forecast time.
- **Interactive Map & Filtering:** Renders places on an OpenStreetMap (`osmdroid`) map with real-time search by place or division and an administrative division filter.
- **Localization (`strings.xml`):** Centralizes all UI copy, error messages, and Meteo.lt weather condition codes in `app/src/main/res/values/strings.xml` for straightforward translation.

## Tech Stack

- **Language:** Kotlin
- **UI:** Android Views, ViewBinding, Material Components, ConstraintLayout
- **Authentication:** Firebase Authentication (Email/Password)
- **Networking & JSON:** Retrofit, Gson Converter, Kotlin Coroutines, Lifecycle Runtime KTX
- **Maps:** OpenStreetMap (`osmdroid-android`)
- **SDK:** `minSdk 24`, `targetSdk 37`, Java 11

## Setup

1. **Clone the repository** and open the project in Android Studio.
2. **Add Firebase configuration:**
   - Create a project in the [Firebase Console](https://console.firebase.google.com/) and register an Android app with application ID `com.example.myapplication` (or update `applicationId` in `app/build.gradle.kts` to match yours).
   - Download `google-services.json` and place it in `app/google-services.json`.
3. **Enable Email/Password Authentication:**
   - In the Firebase Console, go to **Authentication → Sign-in method**.
   - Enable **Email/Password** and save.
4. **Build and run** the `app` configuration on an emulator or physical device (Android 7.0 / API 24 or higher).

## Attribution

Weather and location data is provided by the **Lithuanian Hydrometeorological Service (LHMT)** via the **[Meteo.lt](https://www.meteo.lt/)** API. Map tiles are provided by **OpenStreetMap** via `osmdroid`.
