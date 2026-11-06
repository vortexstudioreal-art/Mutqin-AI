# Development loop

The expensive mistake is rebuilding an APK to check whether code compiles.
You do not need that. Gradle only re-does what changed, so use the cheapest
command that answers the question you actually have.

## Set JAVA_HOME once per shell

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```

`gradlew` will otherwise pick up the Java 8 on `PATH` and fail — Android needs
JDK 17+, and only Android Studio's bundled JDK 21 is new enough.

## The four commands, cheapest first

| Command | Takes | Use it when |
|---|---|---|
| `.\gradlew :core:test` | ~7s | You changed domain logic. Runs 62 tests. |
| `.\gradlew :app:compileDebugKotlin` | ~40s | You changed UI. Catches type errors, no packaging. |
| `.\gradlew :app:installDebug` | ~1-3min | You want it on a connected phone. **Main loop.** |
| `.\gradlew :app:assembleDebug` | ~6min | Only when you want an APK file to pass around. |

`installDebug` builds the APK *and* installs it. Do not run `assembleDebug` and
then `adb install` separately — that is the same work with an extra step.

## The usual loop

```powershell
.\gradlew :app:installDebug
```

Then tap the app on the phone. Repeat. Incremental builds mean only the files
you edited get recompiled.

## Faster still

```powershell
.\gradlew :app:installDebug --continuous
```

No, that flag does not exist. If you want a truly tight loop, enable Gradle's
build cache and configuration cache (both are already on in
`gradle.properties`) and just accept the ~1 minute.

## Testing without a phone

`.\gradlew :core:test` needs no device and no emulator. All the logic that
decides whether a recitation was correct lives there, so most changes can be
verified without touching a phone at all.

## Checking what the code decided

`.\gradlew :core:test --tests "*TajweedAnalyzerTest*"` to run one suite.

`.\gradlew :app:assembleDebug` output lands in
`app\build\outputs\apk\debug\app-debug.apk`.

## When the build is mysteriously slow

```powershell
.\gradlew --status          # see what daemons are running
.\gradlew --stop            # kill them all
```

Multiple stale daemons contending for the same lock is the usual cause after a
cancelled or interrupted build. Stopping them and re-running usually fixes it.
