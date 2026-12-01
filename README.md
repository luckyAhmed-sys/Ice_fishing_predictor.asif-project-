# Ice Fishing Predictor — Android project

This is a complete Android Studio project source package. It includes:
- MediaProjection screen capture (user-approved screen sharing)
- movable floating overlay
- wheel geometry search and a top-pointer colour sampler
- local result history, a historical-frequency next-round signal, and a rolling historical backtest hit rate
- round guard: does not record the initial static screen and blocks duplicate records until fresh wheel movement
- throttled frame analysis and safe bitmap ownership for asynchronous OCR
- ML Kit text recognition dependency for game-state text recognition hooks
- GitHub Actions workflow for building a debug APK

## Important accuracy note
This is a starter implementation, not a validated replica of the reference game's detector. The game wheel's exact layout, pointer artwork, screen scaling, segment colours and capture orientation must be calibrated against real device captures. The category is inferred from pixels under the 12-o'clock pointer; if the wheel geometry is wrong, the result can be wrong. The app labels the next-round display as a historical leader, not a guaranteed prediction. The backtest is a rolling frequency baseline over already-recorded outcomes, not proof of future predictive power.

The current analyzer normalizes the captured screen to a 180x400 RGB grid, searches the upper portrait-game region for a circular rim, and samples multiple points just inside the top pointer. White/gray leaf separation and segment boundaries still need tuning against actual captured frames. It does not claim predictive advantage.

## Build
1. Open this folder in Android Studio (Giraffe or newer).
2. Install Android SDK Platform 35 and Build Tools 35.0.0.
3. Use JDK 17 or the JDK version supported by your installed Android Gradle Plugin.
4. Sync Gradle and build `app` > `assembleDebug`.
5. Install `app/build/outputs/apk/debug/app-debug.apk`.

## Run
1. Launch the app.
2. Grant "Display over other apps".
3. Press Start Auto Detection and approve Android's screen-capture prompt.
4. Keep the game visible. Android shows an ongoing screen-capture notification.
5. Drag the floating panel to move it. Use Stop Detection in the app to stop capture.

## Known engineering limitations to address before relying on results
- The wheel locator searches the expected upper portrait-game region on a normalized 180x400 frame and checks circular rim contrast. It has passed a synthetic geometry/classification smoke test, but it is not yet calibrated against a real device capture from the game.
- The OCR recognizer detects the two visible game-state phrases as a hint, but the current result gate is based on visual wheel movement and settling rather than relying on OCR text.
- A result is emitted only after stable frames and repeated same-category votes, but the debounce values need testing against the real game's spin duration.
- Android may restrict background screen capture and overlay behaviour depending on device manufacturer.
- No prediction can guarantee the next random outcome.

## Build verification status
The source package has had a project-structure and basic source consistency check. It has **not** been compiled with Android SDK in this environment and has **not** been installed or tested on the target phone. Treat this as an engineering build candidate, not a finished validated release.
