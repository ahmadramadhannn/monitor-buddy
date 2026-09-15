# MonitorBuddy 🐱

A tiny desktop buddy that lives on your screen, so when you lose focus at work you
punch *it* instead of opening YouTube.

Built with **Kotlin Multiplatform + Compose Multiplatform** (desktop/JVM target,
structured per the [KMP recommended project structure](https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html)).

## Features

- 👊 **Punch** — click the glass, it cracks radially and the whole screen shakes
- 🧹 **Sapu** — sweep away cracks, puddles and paint with the mop (sparkles included)
- 💧 **Water** — splash water; droplets fall with gravity, land, leave drying puddles
- 🎨 **Paint** — splatter paint on the glass, with the occasional dripping splat
- 🐱 **Cat** — a chunky orange cat sits in the corner. Pet it (click), drag it around
- 🦆 **Nag duck** — pops up after 2 min, then every 25 min, telling you to get back to
  work. Click it to snooze. (Timings: `FIRST_NAG_MS` / `NAG_INTERVAL_MS` in `App.kt`)
- 📌 **Always on top** — checkbox in the toolbar so the buddy can watch over you
- ✨ **Clean all** — one button to reset the glass

## Run

Desktop:

```bash
./gradlew :composeApp:run
```

Web (WebAssembly) — build the static bundle, then serve it with any static server:

```bash
./gradlew :composeApp:wasmJsBrowserDistribution
cd composeApp/build/dist/wasmJs/productionExecutable && python3 -m http.server 3000
```

or run the dev server with hot reload: `./gradlew :composeApp:wasmJsBrowserDevelopmentRun`

> Web needs a WasmGC-capable browser (Chrome 119+, Firefox 120+, Safari 18.2+).

## Package a native app (dmg / msi / deb)

```bash
./gradlew :composeApp:packageDistributionForCurrentOS
```

## Project layout (KMP recommended structure)

```
composeApp/
└── src/
    ├── commonMain/kotlin/com/monitorbuddy/   ← all app code (shared, Compose Multiplatform)
    │   ├── App.kt        ← shell, toolbar, pointer handling, nag timer, emoji spans
    │   ├── Effects.kt    ← Effect entities + ScreenState + rendering
    │   └── Buddies.kt    ← cat + nag duck
    ├── desktopMain/kotlin/com/monitorbuddy/  ← desktop entry point
    │   └── Main.kt
    └── wasmJsMain/                           ← web entry point
        ├── kotlin/com/monitorbuddy/Main.kt
        └── resources/index.html
```

Want it on Android later? Add an `androidTarget()` + `androidMain` source set to
`composeApp` — everything in `commonMain` already works there.

## Adding new "things"

1. Add an entity implementing `Effect` in `Effects.kt` (update + a draw branch in `drawEffect`)
2. Add a `Tool` entry and a case in the `act` handler in `App.kt`
3. Done.
