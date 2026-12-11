# Design language

Typhoon's interface should feel like the eye of a storm: still, deep and quietly
powerful. That single idea drives the palette, motion and spacing.

---

## 1. Palette

| Token | Hex | Role |
|---|---|---|
| `Storm950` | `#03070F` | Deepest background, dialogs |
| `Storm900` | `#050A14` | App background |
| `Storm850` | `#070E1B` | Surface |
| `Storm800` | `#0A1322` | Elevated surface |
| `Storm700` | `#101C31` | Input field, chips |
| `Cyclone300` | `#6FE0FF` | Primary text-accent, selected states |
| `Cyclone400` | `#3BD9FF` | The orb core, waveform |
| `Cyclone500` | `#12B5E5` | Primary container, glow |
| `Amber400` | `#FFC46B` | The "eye", secondary accent, warmth |
| `Aurora400` | `#B9A2FF` | Tertiary — gradients, send button |
| `Mist100` | `#E8F4FF` | Primary text |
| `Mist300` | `#A9BED6` | Secondary text |
| `Mist500` | `#6E8399` | Tertiary text, metadata |
| `Success` | `#5BE3B0` | Confirmation |
| `Warning` | `#FFB454` | Caution |
| `Error` | `#FF7A85` | Errors, destructive actions |

Amber is rationed on purpose. It appears only as the orb's eye, in status pills
that need warmth, and in the secondary accent of the waveform. If everything
glows, nothing does.

Light mode keeps the same hues but raises contrast and drops the glow, because
glass on light backgrounds needs edges rather than luminosity.

**Material You** is supported on Android 12+: when enabled, the palette is
derived from the user's wallpaper, and Typhoon's identity survives through the
orb geometry and motion rather than colour alone.

---

## 2. Typography

System sans, no bundled fonts — the APK stays small and the user's font-size,
weight and (if set) dyslexia-friendly font settings are respected.

| Style | Size / line | Weight | Use |
|---|---|---|---|
| `displayLarge` | 52 / 60 | Light | Hero numbers, timers |
| `headlineLarge` | 30 / 38 | SemiBold | Screen titles |
| `headlineSmall` | 20 / 28 | SemiBold | Empty-state headline |
| `titleMedium` | 16 / 24 | Medium | Card titles |
| `bodyLarge` | 16 / 25 | Normal | Message bubbles, composer |
| `bodyMedium` | 14 / 22 | Normal | Card body |
| `bodySmall` | 12 / 18 | Normal | Supporting copy |
| `labelMedium` | 12 / 16 | Medium, +0.5 tracking | Pills, chips |
| `labelSmall` | 11 / 16 | Medium, +0.6 tracking | Metadata |

Reading text (`bodyLarge`) uses a generous 25 sp line height: voice replies are
read at a glance while walking.

---

## 3. The orb

The orb is the product's face. It is drawn entirely on a Compose `Canvas` — no
bitmaps, so it is crisp at every density and costs nothing to ship.

**Composition, back to front**

1. **Halo** — radial gradient, breathing 0.35→0.72 alpha over ~2 s.
2. **Orbit ring** — a 300° arc with a comet gap, rotating 18 s at idle.
3. **Glass sphere** — radial gradient lit from upper-left, deep shadow lower-right.
4. **Swirl** — three spiral arms, radius `0.16R→0.78R`, alpha falling outward.
5. **Specular highlight** — small white radial at 36 %/44 % offset.
6. **Amber eye** — soft glow, 11.5 % core, tiny white catchlight.
7. **Rim light** — 1.8 % stroke, cyan at 28 % alpha.

**State → motion**

| State | Rotation | Halo | Extra |
|---|---|---|---|
| Idle | 18 s | 2 s breath | — |
| Listening | 7 s | 0.9 s pulse | reacts to mic RMS; outer echo ring |
| Thinking | 3.2 s | 2 s | two counter-rotating arcs |
| Speaking | 9 s | 2 s | amplitude pulses from TTS level |

Motion is the primary state signal — not colour — so the orb remains legible to
users with colour-vision differences.

---

## 4. Waveform

A 44-bar ring buffer mirrored around a centre line, so it reads as sound rather
than a bar chart. Bars taper toward the edges (×0.55 at the extremes) which makes
the centre — where the speech is — the brightest part. Idle falls back to a slow
sine shimmer so the screen is never dead.

---

## 5. Glass cards

```
fill:   white @ 7%  (linear 120°, fading to 3%)
sheen:  radial white @ 6%, radius 900 px, top area
stroke: 1 dp, white @ 15%
radius: 18–26 dp
press:  scale 0.985 over 120 ms, no ripple
```

Deliberately no `Modifier.blur` (expensive below API 31 and inconsistent across
devices) — the effect comes from layered translucency, not a real backdrop blur.
That keeps 60 fps on mid-range hardware.

---

## 6. Layout & spacing

* 4 dp base grid; common steps 8, 10, 12, 14, 16, 20, 24, 28.
* Screen gutter: 20 dp. Cards: 16–20 dp inner padding.
* Message bubbles: max 320 dp, 22 dp corners on three sides and 6 dp on the
  side nearest the speaker — the "tail" without drawing one.
* Bottom nav floats: 12 dp inset, 26 dp radius, translucent surface.
* Composer is IME-aware (`imePadding`) and grows to 5 lines.

---

## 7. Motion

| Interaction | Spec |
|---|---|
| Tab switch | 240 ms slide-up + fade; 160 ms fade out |
| Message arrival | fade + 8 dp rise |
| Typing indicator | 3 dots, 800 ms reverse alpha |
| Card press | 0.985 scale, 120 ms |
| Chip select | 200 ms background + border |
| Orb | see §3 |

Nothing bounces. Nothing overshoots. The assistant should feel composed.

---

## 8. Accessibility

* All interactive targets ≥ 48 dp.
* Icon-only buttons carry `contentDescription`.
* Text scales with system font size; no fixed-height text containers.
* Status is never colour-only: pills pair a dot with a label, and the orb changes
  *motion*.
* Contrast: primary text on background exceeds 7:1; secondary text exceeds 4.5:1
  in both themes.
* The transcript is a `SelectionContainer`, so replies can be copied by long-press.
* Reduced-motion: infinite transitions are the only animated elements and all
  carry finite state meaning; a future setting can freeze them without losing
  information.

---

## 9. Voice & copy

Typhoon speaks like a calm, competent colleague.

| Do | Don't |
|---|---|
| "Timer set for 10 minutes." | "Okay! I've started your timer!! 🎉" |
| "I couldn't find an app called X." | "Sorry, an error occurred." |
| "That needs your permission first." | "Access denied." |
| "I'm not sure — I'd need to check." | (confident invention) |

Rules encoded in `PromptBuilder` and the tool outcomes:

1. 1–3 sentences by default; expand only when asked.
2. Spoken text carries no markdown, because it is read aloud.
3. Never claim an action that a tool did not confirm.
4. Admit uncertainty in one clause and offer the next step.
5. Humour only when the moment is relaxed — never about errors or the user's data.

---

## 10. The preview

`preview/index.html` reproduces this design system in plain HTML/CSS/Canvas so the
UI can be evaluated in a browser. It is a faithful sketch, not a second
implementation: the Compose code in `app/` is authoritative, and changes to the
design should be made there first, then mirrored in the preview.
