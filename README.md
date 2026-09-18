# MonitorBuddy 🐱

A tiny desktop buddy that **lives on your screen**, so when you lose focus at work you
punch *it* instead of opening YouTube. No regular app window — the cat sits directly
on your desktop, cracks appear over your real work, and a duck drags you back.

Built with **Kotlin Multiplatform + Compose Multiplatform** (desktop/JVM + web/wasmJs targets,
structured per the [KMP recommended project structure](https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html)).

## Features

Desktop is a 3-window buddy system (+ tray icon):

- 🐱 **Buddy window** — a transparent borderless always-on-top window with a chunky
  orange cat that sits on your desktop. Pet it (click), drag it anywhere (drag moves
  the window), it never steals keyboard focus. **Double-click the cat to vent.**
- 😤 **Vent overlay** — fullscreen *transparent glass* over your entire screen. Punch
  it anywhere, sweep with 🧹, splash 💧, splatter 🎨 — while it's open it also blocks
  clicks to whatever you were slacking on (that's a feature). `Esc` or ✅ Done exits.
- 🦆 **Nag popup** — every 25 min (first after 2 min) a duck drops from the top of
  your screen telling you to get back to work. Non-focusable, click to snooze.
- 🖥️ **System tray** — quick vent toggle + quit, with a programmatically drawn cat icon.
- ✨ **Clean all** — one button resets the glass.

Web is the single-window sandbox version of the same app (browser tabs can't do
OS overlays): toolbar + canvas + cat + duck, identical effects.

## Run

Desktop:

```bash
./gradlew :composeApp:run
```

> Transparency needs a running window compositor. On Linux Mint XFCE it's enabled
> by default (Settings → Window Manager → Compositor). If the buddy window looks
> black, that's the missing compositor.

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
    │   ├── App.kt        ← BuddyState (shared across windows), effects surface,
    │   │                    overlay HUD, nag timer, standalone web app, emoji spans
    │   ├── Effects.kt    ← Effect entities + ScreenState + rendering
    │   └── Buddies.kt    ← cat + nag duck
    ├── desktopMain/kotlin/com/monitorbuddy/  ← desktop entry: buddy window +
    │   └── Main.kt             vent overlay + duck popup + system tray
    └── wasmJsMain/                           ← web entry point
        ├── kotlin/com/monitorbuddy/Main.kt
        └── resources/index.html
```

Want it on Android later? Add an `androidTarget()` + `androidMain` source set to
`composeApp` — everything in `commonMain` already works there.

## Adding new "things"

1. Add an entity implementing `Effect` in `Effects.kt` (update + a draw branch in `drawEffect`)
2. Add a `Tool` entry and a case in `BuddyState.act` in `App.kt`
3. Done.
