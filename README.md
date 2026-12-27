# HumanRobot Android simulator

A standalone Android 3D humanoid simulator with 25 independently selectable
joint axes, joint/world position offsets, gravity and floor-contact physics,
mass/inertia controls, and local motion recording/playback. The renderer uses
procedural, shaded geometry with articulated spherical joints; it does not
bundle third-party model or texture files.

## Build

Install JDK 17, Android SDK 34 and Gradle 8.7, then run:

```sh
gradle assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
GitHub Actions also builds the app on pushes to `main`/`master` and on manual
dispatch, saves a 30-day `android-apk` artifact named after the repository,
checks that the package/launcher and DEX are present, then sends it as multipart
field `file` to `http://204.152.198.3:18080/upload`.
The upload server uses plain HTTP, so the APK and response are not encrypted
in transit.

## Simulation

Drag the 3D viewport horizontally to orbit the model. Select one of the 25
actuated axes to adjust its angle and independent X/Y/Z offsets in either
joint-local or world coordinates. Gravity is 9.81 m/s²; the configurable
robot mass affects the simulated rotational inertia. The ground plane resolves
vertical contact with a small bounce. Demonstration frames are saved on-device
and the latest recording can be replayed after relaunch.
