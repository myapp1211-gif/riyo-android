# Riyo Brand Guidelines

**Riyo — Less noise. More life.**

Riyo helps people see what deserves their attention and how they use it. The brand should feel
calm, private, intelligent, personal, human, premium, modern, warm and trustworthy. It should never
feel like Android Settings, Digital Wellbeing, a dashboard, an inbox or a chatbot.

## The logo: approved asset only

The approved source is `docs/branding/source/riyo_logo_approved_reference.webp` (the attachment
provided, 1536×1024). The UI reference board is `docs/branding/source/riyo_ui_reference_board.webp`.

Derived assets are in `docs/branding/derived/` and `res/drawable-nodpi/`. The pixels are unchanged;
only the background is removed.

| Asset | How it was prepared |
|---|---|
| `riyo_emblem.png` (521×556) | Flood-fill from the crop edges removes the white background and the wordmark's anti-aliasing; the edge alpha is recovered against white. The interior artwork keeps its original pixels. |
| `riyo_wordmark.png`, `riyo_tagline.png` | Neutral ink over white → exact alpha (identical to the original when placed on white). |
| `riyo_logo_stacked.png` | The three above, re-assembled at their original positions. |
| `mipmap-*/ic_launcher_foreground.png` | The emblem scaled into the adaptive-icon safe zone (56 % of 108 dp). |
| `riyo_splash_icon.png` | The emblem at 50 % of a 960 px canvas (Android 12 splash circle). |

### Rules

- The wordmark is **black**, always. It is never recoloured, given a gradient, shadowed, stretched,
  or set in type.
- **On a dark background, show the emblem only.** The black wordmark would disappear, and no
  approved light variant exists. `RiyoLogo` does this automatically.
- **Where the logo appears:**
  - **Full stacked logo:** onboarding (page 3) and About Riyo (Settings).
  - **Emblem + wordmark:** the Home brand bar only.
  - **Emblem alone:** launcher, splash, and dark surfaces.
- No logo inside generic containers, no glow, no heavy shadow.

### Still needed from the brand owner

The approved logo exists only as a 38 KB raster with compression artefacts. For perfect edges at
every size, please supply vector (SVG) or high-resolution transparent PNG files. Put them in
`docs/branding/source/`, and the derived assets will be regenerated from them:
- emblem;
- wordmark;
- stacked logo;
- horizontal logo;
- optionally, an approved light wordmark for dark backgrounds.

## Launcher icon and splash

- **Launcher icon:** the adaptive `ic_launcher` is the emblem only (no wordmark) on cream
  `#FDF6EB`, inside the safe zone.
- **Monochrome (themed icons):** omitted. A silhouette would have to be redrawn, which the brand
  rules don't allow without an approved asset.
- **Dark variant:** Android launcher icons have no dark variant, so the cream background stays in
  both themes.
- **Splash:** Android 12+ `SplashScreen` with the emblem, on cream in light mode and deep-teal
  night in dark mode. There is no animation.

## Voice

Calm, factual, never judging. Use:
- "Needs attention", never "Alert";
- "Something needs your attention", never "Warning";
- "Activity", never "notification count", where the meaning allows.

Srio's wording is checked by tests against a list of judging words.

## Illustration

The Riyo landscape (`RiyoLandscape`): layered waves in sand, aqua and teal under a warm sun, from
the logo's language. It is vector and drawn in code.

It is used only at key moments:
- the Home hero band;
- onboarding;
- empty states;
- the rhythm chart's landscape.

The reference board's painterly raster scenes aren't embedded. If the originals are supplied, they
can replace the vector landscape in onboarding.
