# MonitorBuddy 🐱

A tiny desktop buddy that **is painted directly onto your screen**, so when you lose
focus at work you punch *the screen* instead of opening YouTube. No regular app window,
no separate canvas, no modes — the cat sits on your desktop, cracks appear over your
real work and *stay there* until you sweep them away, and a duck drags you back.

Built with **Kotlin Multiplatform + Compose Multiplatform** (desktop/JVM + web/wasmJs targets,
structured per the [KMP recommended project structure](https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html)).

## Features

### Desktop: one shaped overlay window (+ tray icon)

Everything runs in a single fullscreen **transparent, always-on-top, non-focusable**
window whose input is *shaped* (AWT `Window.setShape` → XShape on X11) to exactly the
rectangles where interactive things live. Clicks anywhere else fall straight through
to your desktop apps. The app literally lives inside your screen:

- 🐱 **The cat** — bottom-right. Tap it and it smashes the glass around itself,
  drag it anywhere, it never steals keyboard focus. It sleeps (zero CPU) until touched.
- 🧰 **Toolbox dock** — docked next to the cat: 👊 punch, 🧹 sapu, 💧 water, 🎨 paint,
  ✨ clean all, 😤 rage, ✕ quit. Tools work instantly in any state — no mode to enter.
- 🕸️ **Persistent cracks** — every punch leaves real cracks that block the clicks of
  whatever is underneath (damage is damage). Click a crack to spread it across the
  screen, sweep it with 🧹 or rinse it with 💧 to repair the region.
- 😤 **Rage mode** — the whole screen catches punches at once (input is captured, the
  desktop below doesn't react — also a feature). Exit via the ✅ chip, the dock, or the
  tray. A faint red flash marks the first second of rage.
- 🖱️ **Custom cursors** — the selected tool's emoji is your actual pointer
  (rendered from the bundled Noto Color Emoji through skia → AWT `PointerIcon`).
- 🦆 **Nag duck** — every 25 min (first after 2 min) it drops from the top of the
  screen for 20 s, rendered in the same overlay; click it to snooze.
- 🖥️ **System tray** — punch anywhere / done / clean everything / quit, with a
  programmatically drawn cat icon.

> Escalation hatch: if your desktop doesn't support shaped windows, the app
> automatically degrades to a compact corner window instead of blocking the screen.
> `MB_COMPACT=1 ./gradlew :composeApp:run` forces that mode.

### Web: the same scene in the browser

Browser tabs can't do OS overlays, so the web build runs the identical scene inside
the tab: same cat, same dock, same effects, with the tool emoji carried beside the
system cursor.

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
    │   ├── App.kt        ← BuddyState (one state, one scene), shape rects, dock,
    │   │                    rage mode, nag timer, standalone web app, emoji spans
    │   ├── Effects.kt    ← Effect entities (cracks/splats join the input shape),
    │   │                    ScreenState physics + rendering
    │   └── Buddies.kt    ← cat (self-sleeping animation) + nag duck
    ├── desktopMain/kotlin/com/monitorbuddy/  ← desktop entry: the shaped overlay
    │   └── Main.kt           window, XShape applier + fallback, emoji cursors, tray
    └── wasmJsMain/                           ← web entry point
        ├── kotlin/com/monitorbuddy/Main.kt
        └── resources/index.html
```

Want it on Android later? Add an `androidTarget()` + `androidMain` source set to
`composeApp` — everything in `commonMain` already works there.

## Adding new "things"

1. Add an entity implementing `Effect` in `Effects.kt` (update + a draw branch in
   `drawEffect`); make it `Interactive` if it should stay clickable and join the
   input shape.
2. Add a `Tool` entry and a case in `BuddyState.act` in `App.kt`
3. Done.
