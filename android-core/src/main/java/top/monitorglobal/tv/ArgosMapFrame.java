package top.monitorglobal.tv;

import android.graphics.Bitmap;

/**
 * Pure map/satellite frame model consumed by the promoted broadcast strip
 * (TvBroadcastInfoView) in the shared core. The Argos TV app converts its
 * WeatherSatelliteClient.Frame into this model (see ArgosMapFrames in the
 * TV app); hosts without a map image (Mosaico today) pass null and the
 * strip draws without the inset, exactly as the overlay does without a
 * frame. Bitmap ownership stays with the producer: the strip never
 * recycles these images.
 */
final class ArgosMapFrame {
 enum Source { NASA, REALEARTH, RADAR, RAINVIEWER, STORM }
 /** Fase protagonista do frame na sequencia animada (variante B
  *  Moji: nuvem -> chuva -> raios, um protagonista por vez).
  *  NONE = frame composto cronologico, sem chip. O produtor declara;
  *  o core so rotula (chip discreto) e ordena o desempate de at. */
 enum Phase { NONE, CLOUD, RAIN, LIGHTNING }

 /** Nao-final: a sequencia animada reduz o bitmap para 512 px na
  *  entrada (ArgosMapSequence.MAX_EDGE_PX) e troca a referencia. */
 Bitmap image;
 final Bitmap legend;
 final long at;
 final InfraredPlan.Scope scope;
 final Source source;
 final String radarCredit;
 final boolean partialRadarCoverage;
 /** Pre-computed cloud-motion text (null = no reliable estimate). */
 final String motionText;
 final long motionNewerAt, motionOlderAt;
 /** Observed-core facts, pre-computed by the producer (peak dBZ,
  *  movement/projection text, hail signal); NaN peak = no storm. */
 double stormPeakDbz = Double.NaN;
 long stormPreviousAt;
 String stormMovementText = "";
 boolean stormHailSignal;
 String stormPlace = "";
 /** Sequence neighbour chosen by the producer; see displayFrame. */
 ArgosMapFrame alternate;
 /** Composto satelite+radar: base GOES sob o eco translucido.
  *  satelliteAt e o horario da base; at continua sendo o do radar.
  *  O credito (radarCredit) nomeia as duas fontes e os horarios. */
 boolean satelliteBase;
 long satelliteAt;
 /** Fase protagonista na sequencia (ver Phase); NONE fora dela. */
 Phase phase=Phase.NONE;

 ArgosMapFrame(Bitmap image, Bitmap legend, long at, InfraredPlan.Scope scope,
               Source source, String radarCredit, boolean partialRadarCoverage,
               String motionText, long motionNewerAt, long motionOlderAt) {
  this.image = image; this.legend = legend; this.at = at; this.scope = scope;
  this.source = source == null ? Source.NASA : source;
  this.radarCredit = radarCredit == null ? "" : radarCredit;
  this.partialRadarCoverage = partialRadarCoverage;
  this.motionText = motionText; this.motionNewerAt = motionNewerAt;
  this.motionOlderAt = motionOlderAt;
 }

 boolean isStorm() { return Double.isFinite(stormPeakDbz); }
 boolean hasHailSignal() { return source == Source.STORM && stormHailSignal; }
 boolean isRadar() { return source == Source.RADAR || source == Source.RAINVIEWER || isStorm(); }
 boolean isRainViewer() { return source == Source.RAINVIEWER; }
 String radarSource() { return isRainViewer() ? "RAINVIEWER" : isStorm() ? "INPE / CAPPI" : "INPE / DECEA"; }
 String radarUnits() {
  return isRainViewer() ? "Refletividade · escala RainViewer · cobertura variável"
                        : "Refletividade dBZ, não mm/h";
 }
 boolean validAt(long now) {
  if (isStorm()) return at <= now && now - at <= 45 * 60000L
   && stormPreviousAt > 0 && at - stormPreviousAt >= 3 * 60000L
   && at - stormPreviousAt <= 20 * 60000L;
  if (satelliteBase && (satelliteAt <= 0 || satelliteAt > now
      || now - satelliteAt > InfraredPlan.MAX_AGE)) return false;
  return at > 0 && at <= now && now - at <= (isRadar() ? 60 * 60000L : InfraredPlan.MAX_AGE);
 }
 /** Radar first, then the latest infrared observation (same rule the
  *  Argos TV sequence applied before the promotion). */
 static ArgosMapFrame displayFrame(ArgosMapFrame root, long elapsed, long now) {
  if (root == null) return null;
  // Composto satelite+radar ja e o mapa inteiro: nao alterna com
  // um satelite puro depois de 5 s (era o pisca cinza/satelite).
  if (root.satelliteBase && root.validAt(now)) return root;
  ArgosMapFrame satellite = root.isRadar() ? root.alternate : root;
  boolean radarValid = root.isRadar() && root.validAt(now);
  boolean satValid = satellite != null && satellite.validAt(now);
  if (radarValid && (!satValid || elapsed < 5000)) return root;
  if (!satValid) return radarValid ? root : null;
  return satellite;
 }
 /** Rotulo do chip de fase; vazio = sem chip (frame composto). */
 String phaseLabel() {
  if (phase == null) return "";
  switch (phase) {
   case CLOUD: return "NUVEM";
   case RAIN: return "CHUVA";
   case LIGHTNING: return "RAIOS";
   default: return "";
  }
 }
 String credit() {
  if (isRadar()) return radarCredit;
  return source == Source.REALEARTH ? "GOES-East · SSEC RealEarth / NOAA"
                                    : "GOES-East · NASA GIBS / NOAA";
 }
}
