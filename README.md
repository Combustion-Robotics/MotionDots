# MotionDots

Apple's Vehicle Motion Cues, for Android 8 and newer. Dots at the screen edges flow against the car's
movement, so your eyes see the motion that your body feels. For passengers only.

## What it does

- **On / Automatic / Off**, in the app or from a Quick Settings button. Automatic shows the dots only while
  you ride in a vehicle, and needs Google Play services.
- **Pattern** (Regular or Dynamic), **Color**, **Larger Dots** and **More Dots**, like iOS 26.
- Dots sit on top of every app and never block touches.

| The car | The dots |
| --- | --- |
| Speeds up | Flow down |
| Brakes | Flow up |
| Turns right | Flow left |
| Turns left | Flow right |
| Steady speed | Rest, four per side |

Apple has not published its algorithm. The filter and speed values in `MotionEngine.kt`, and the dot sizes and
spacing in `DotField.kt`, are our own estimates.

## Different from the iPhone

Android does not let an app see the colors behind its overlay. Dots follow light or dark mode and have a
thin ring instead of adapting to the content behind each one.

## Code

- `MotionEngine.kt`: sensors in, dot speed out
- `DotField.kt`: dot positions and fading
- `DotsView.kt`: drawing
- `OverlayService.kt`: the overlay window, sensors and vehicle detection
- `MainActivity.kt`, `ModeTile.kt`: settings screen and Quick Settings button

## Build

`./gradlew assembleDebug`. Every pull request also builds an APK, under **Artifacts** on its Actions run.
`app/debug.keystore` is a public test key. Use a private one for a real release.
