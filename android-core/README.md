# Argos Orbis Android Core

This Android library is the shared source of truth for protocol, forecast, date, flag and broadcast-visual components consumed by both Android TV and Android mobile builds.

## Consumers

- `android-tv`: includes this directory as Gradle project `:core`.
- `android-mobile`: includes the same project `:core`; the former `preparePhoneModels` source-copy task is retired.

## Compatibility boundary

The extracted Java sources temporarily retain the legacy Java package `top.monitorglobal.tv` so existing TV/mobile call sites and tests remain source-compatible during the structural extraction. The Android library namespace is `br.com.argosorbis.core`. Package migration is a separate, follow-up stage and must update both consumers together.

The TV install identity is deliberately independent of this module: `applicationId top.monitorglobal.tv.preview`, signing certificate, version code and official updater endpoints remain unchanged.

## Extracted components

Alert protocol and pairing, map frame, Brazilian date formatting, country flags, minute/hourly rain and weather models, weather briefing parsing/client, daily weather brief, São Paulo civil-defence feed, and the shared radar/logo/OLED broadcast rendering primitives.

## Official tarja (Fase 1 Argos no Mosaico)

The official lower-third now lives here: `NewsBannerView` (seismic/tsunami/
regional/summary strip, virtual canvas 960x126), `BannerOpening` (per-event
entrances from 1.0.214, effect only inside the strip, centered; ALERTA
EXTREMO much stronger than SEVERO; Breaking News opening unchanged),
`BannerRevealLayout` (opening/wipe host), `TvEffectsController`,
`BannerTimeline`, `GlobalM6Intro`, `HeadlineMotion`, `SeismicFooter`,
`SeismicInsetModel` and `DailySeismicTotals`. Public facade for other apps:
`ArgosTarja` + `ArgosBannerConfig` (all host decisions injected by
parameter; the core never reads host prefs) + `ArgosBannerMapHost`.
The official golden logo artwork ships as library assets
(`argos-official-logo.b64`, `argos-official-logo-base.b64`) and merges into
every consuming app; it is no longer duplicated in the TV/mobile assets.

Still in the Argos TV app, for the next phase: the civil/rain/weather/market
content view (`TvBroadcastInfoView`), the Brazil strip
(`BrazilNationalBannerView`) and the rich map drawing (`MapInset`, injected
into the core strip through `ArgosBannerMapHost`). Country flags also stay
in the TV/mobile assets; without them the strip simply draws no flag.

minSdk is 24 (Mosaico TV). `java.time` use in this module is covered by core
library desugaring, which consuming apps must also enable.
`ValueAnimator.areAnimatorsEnabled()` (API 26) is isolated behind
`BannerAnimators` with a version guard.
