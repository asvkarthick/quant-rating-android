# Quant Ratings for Android, v1.0.0

Shows the nightly ratings from
[quant-rating-engine](https://github.com/asvkarthick/quant-rating-engine) on an Android phone
(Android 8.0 or newer). It checks GitHub each time the app is opened and works offline afterwards.

**Full steps, test checklist and troubleshooting: open `BUILD_AND_RUN_GUIDE.html` in a browser.**

## Quick start (Pixel 8)

1. On the phone: Settings > About phone > tap Build number 7 times. Then Settings > System >
   Developer options > turn on USB debugging. Connect the cable and allow debugging.
2. In Android Studio (Otter 3 Feature Drop 2025.2.3 or newer): File > Open > this folder.
   Wait for the sync and install SDK Platform 36 if asked.
3. Choose Pixel 8 and press Run.

Command line, with `ANDROID_HOME` and `JAVA_HOME` set:

    ./gradlew testDebugUnitTest     # 11 tests, no phone needed
    ./gradlew installDebug          # Windows: .\gradlew.bat installDebug

To try the app without building: `adb install prebuilt/quant-ratings-prebuilt-v1.0.0.apk`

The repo address is in `app/src/main/java/com/asvkarthick/quantratings/Config.kt`.

Educational project, not investment advice.
