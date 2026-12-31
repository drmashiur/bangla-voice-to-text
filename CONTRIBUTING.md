# Contributing

Thank you for helping. Bug reports, accuracy examples and pull requests are welcome, in Bangla or English.

## Reporting a problem
Open an issue with your phone model, Android version, app version (shown under পরিচিতি) and steps to reproduce. Do not
attach recordings or text that contain private information: issues are public.

## Pull requests
1. Open an issue first for anything larger than a small fix.
2. Build as described in the README.
3. Run `./gradlew testDebugUnitTest lintDebug`, and the device tests if you touched audio, JNI or sharing.
4. Keep the change focused, and add a test for new logic.

## Rules that keep the app what it is
- No `INTERNET` permission, analytics or cloud services.
- User-facing text is Bangla, in `app/src/main/res/values/strings.xml`.
- All tinyasr calls run on the single inference thread.
- Add only test data whose licence allows redistribution, and record it in `NOTICE`.

By contributing you agree that your contribution is licensed under the Apache License 2.0.
