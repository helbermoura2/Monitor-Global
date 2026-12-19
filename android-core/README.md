# Argos Orbis Android Core

This Android library is the shared source of truth for protocol, forecast, date, flag and broadcast-visual components consumed by both Android TV and Android mobile builds.

## Consumers

- `android-tv`: includes this directory as Gradle project `:core`.
- `android-mobile`: includes the same project `:core`; the former `preparePhoneModels` source-copy task is retired.
- Mosaico TV (separate repo): includes this directory as `:argos-core` from a pinned checkout of this repository at `external/Monitor-Global` (no submodule/gitlink; the pinned commit lives in `argos-core.pin` in the Mosaico repo and its CI checks this repo out at that ref before Gradle).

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

The civil/rain/storm content view (`TvBroadcastInfoView`) also lives here,
promoted whole with its pure dependencies (`RainBannerContent`,
`CivilSourceContext`, `WeatherTicker`, `InfraredPlan`, market quotes,
`BroadcastIcons`, the pure `ArgosMapFrame` model): Argos TV overlay and
Mosaico TV draw the exact same strip, host decisions injected through
`ArgosBannerConfig`, map frames converted by the app (`ArgosMapFrames`).
Public factories: `ArgosTarja.civil/rain/storm` over pure
`CivilData`/`RainData`/`StormData`. Country flags stay in the
TV/mobile assets; without them the strip simply draws no flag.

## Brazil strip

The Brazil national strip also lives here, promoted whole with its
drawing unchanged: `BrazilNationalBannerView` (SISMO NO BRASIL:
magnitude plate, state map with epicenter, headline/place/depth/time,
seismic ticker, detail map) + `BrazilGeoStates` and the library asset
`maps/br-states-broadcast.json` (27 state outlines), which merges into
every consuming app and is no longer duplicated in the TV assets.
Public factory: `ArgosTarja.brazil` (+ `ArgosTarja.isBrazilAlert`).
Host decisions are injected through `ArgosBannerConfig` (effects mode,
map area/below/right edge, map drawer, frame diagnostics and
`brazilBackupModel`, the Argos TV "brazilBannerModel" preference;
default is the approved model). Argos TV consumes it through
`TvBannerHost`, so its overlay is identical; Mosaico TV draws the same
strip for `brazil_earthquake` events.

## Official map (Fase 3, rodada 1)

The rich seismic/tsunami map also lives here now, promoted whole from the
Argos TV app with its drawing unchanged: `MapInset` (the
`ArgosBannerMapHost` behind `ArgosBannerConfig.defaultMapHostFactory()`),
`SatelliteImage`, `SatellitePlan`, `ShakeMapGrid` (USGS ShakeMap) and the
library assets `maps/land.json` + `maps/demo-vanuatu.json`, which merge
into every consuming app and are no longer duplicated in the TV assets.
Argos TV consumes the default factory, so its overlay map is identical;
Mosaico TV uses the same factory for the L side column. The map frame's
right edge is a host parameter (`ArgosBannerConfig.mapRightEdge`, default
925 = the strip's right edge; `BannerMapPlacement` takes it per call), so
the column host anchors the frame to its own right edge. Passing
`ArgosBannerConfig.mapLeftEdge` as well (default 0 = historical
200x250 portrait frame) stretches the frame from that left edge to
`mapRightEdge`, `mapSpace-4` tall, drawn 1:1 in virtual units with
header 23, footer 46 and image area frameWidth-4 x frameHeight-70
(Mosaico L column: 739..948 x 352). Host detail text for the column
goes to the strip's existing scrolling footer ticker via
`ArgosBannerConfig.footerTickerDetails` (default "" = ticker
unchanged), appended with " • " on every route; the ready strip
body/tabs/logo/clock/site are never redrawn.

minSdk is 24 (Mosaico TV). `java.time` use in this module is covered by core
library desugaring, which consuming apps must also enable.
`ValueAnimator.areAnimatorsEnabled()` (API 26) is isolated behind
`BannerAnimators` with a version guard.

## Consuming from another repository

The host build must declare the Android library plugin version in its
root `build.gradle` (`id 'com.android.library' version '8.7.3' apply
false`, as `android-tv/build.gradle` does): this module declares the
plugin without a version. The host app must also enable core library
desugaring (`desugar_jdk_libs:2.1.5`). minSdk here is 24, so hosts at
minSdk 24 need no manifest override. Bump the consumer by pinning a
new full commit SHA of this repository, never a branch name.
