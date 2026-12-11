# UI preview

`preview/index.html` is a dependency-free, interactive sketch of Typhoon's
interface. It exists so the design can be reviewed in a browser — on a phone, a
laptop, or in a design discussion — without building the APK.

## Running it

```bash
python3 -m http.server 8080 --directory preview
# open http://localhost:8080
```

Or just open `preview/index.html` directly in any browser.

## What it reproduces

* The full palette and typography scale from `docs/DESIGN.md`
* The animated orb (same spiral-arm and specular math as `TyphoonOrb.kt`)
* The voice waveform with mic-level reactivity
* Chat with the offline skill router's behaviour: timers, conversions, weather,
  device status, reminders and notes all produce the same replies the app does
* Voice state machine (listening → thinking → speaking → auto-listen)
* Vision, Memory and Settings screens, including working toggles

## Screenshot

`docs/preview.jpg` is a static render of the Voice screen used by the README. It
is a design reference, not a capture of a running build — regenerate or replace it
if the palette, orb, or dock layout changes.

## What it does not do

* It is not the app. There is no real speech, camera, or network access.
* Navigation is tab-based rather than the Compose `NavHost` graph.
* Animations are CSS/Canvas approximations, not Compose `Animatable`.

When the design changes, change the Compose implementation first, then mirror it
here.
