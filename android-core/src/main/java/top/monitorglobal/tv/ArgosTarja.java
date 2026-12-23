package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import java.util.List;

/**
 * Public facade of the official Argos Orbis lower-third ("tarja") promoted
 * to the shared android-core: virtual canvas 960x126, two red gradient tabs
 * (#ed1231 to #850008), black OLED body, dark-red clock plate, ticker and
 * the official golden eye-radar logo (asset shipped in this library).
 *
 * Per-event entrances are the approved 1.0.214 ones, unchanged: the effect
 * lives only inside the strip, centered in it; ALERTA EXTREMO is much
 * stronger than ALERTA SEVERO; Breaking News keeps its own opening.
 * Timing grammar (FULL): sweep 0-700ms, title 700-1060ms, hold to 2600ms,
 * seam 2600-3350ms; SOFT 750ms; OFF none. The host drives the wipe with
 * {@link Handle#setReveal(float)} over {@link Handle#entranceMs()}.
 *
 * What is here now: the seismic/tsunami/regional/summary strip content,
 * the Brazil national strip (BrazilNationalBannerView + BrazilGeoStates,
 * promoted whole with the state-outline asset), the civil/rain/storm
 * content view (TvBroadcastInfoView, promoted whole so Mosaico draws the
 * same information as the Argos overlay), the rich official map
 * (MapInset, Fase 3) and the entrance host for every category.
 *
 * Fase 3 rodada 2 (radar civil na lateral do L + inset storm, sem
 * ducking) + pendencia chuva: civil/rain/storm aceitam um
 * MapFrameData placeholder (image
 * null) que reserva o mapSpace e desenha o inset oficial 200x250 com
 * os rotulos honestos da fonte e o timing(at); quando a imagem chega,
 * Handle.setMapFrame troca so a imagem, sem re-entrada. Nada e
 * redesenhado: e o mesmo inset da tarja do Argos.
 *
 * Cotacao/chuva/temperatura no L (Helber, 2026-12-16):
 * marketHeadline e a variante minima da tarja oficial de mercado
 * (mesmo chrome, corpo so "COTAÇÕES"; o painel de valores vai na
 * lateral do host) e weather promove o boletim de temperatura
 * inteiro, com o mesmo inset de frame da chuva. Nenhum efeito de
 * tela toda nasce aqui: a animacao fica contida na tarja/lateral.
 */
public final class ArgosTarja {
 public static final float VIRTUAL_WIDTH=960f;
 public static final float STRIP_HEIGHT=126f;

 /** Event categories with their official entrance variant. */
 public enum Category {
  BREAKING_NEWS, BRAZIL_EARTHQUAKE, REGIONAL_EARTHQUAKE, TSUNAMI,
  CIVIL_SEVERE, CIVIL_EXTREME, RAIN, WEATHER, MARKET, SUMMARY,
  SATELLITE, VOICE, CGE
 }

 private ArgosTarja(){}

 static TvEffectsController.EffectsCategory effectsCategory(Category category){
  switch(category){
   case BRAZIL_EARTHQUAKE:return TvEffectsController.EffectsCategory.BRAZIL;
   case REGIONAL_EARTHQUAKE:return TvEffectsController.EffectsCategory.REGIONAL;
   case TSUNAMI:return TvEffectsController.EffectsCategory.TSUNAMI;
   case CIVIL_SEVERE:case CIVIL_EXTREME:return TvEffectsController.EffectsCategory.CIVIL;
   case RAIN:return TvEffectsController.EffectsCategory.RAIN;
   case WEATHER:return TvEffectsController.EffectsCategory.WEATHER;
   case MARKET:return TvEffectsController.EffectsCategory.MARKET;
   case SUMMARY:return TvEffectsController.EffectsCategory.SUMMARY;
   case SATELLITE:return TvEffectsController.EffectsCategory.SATELLITE;
   case VOICE:return TvEffectsController.EffectsCategory.VOICE;
   case CGE:return TvEffectsController.EffectsCategory.CGE;
   default:return TvEffectsController.EffectsCategory.GLOBAL_M6;
  }
 }

 /** Default opening headline per category; civil splits severe/extreme. */
 public static String headline(Category category){
  switch(category){
   case CIVIL_SEVERE:return "ALERTA SEVERO";
   case CIVIL_EXTREME:return "ALERTA EXTREMO";
   case CGE:return "CGE · SÃO PAULO";
   default:return BannerOpening.title(effectsCategory(category));
  }
 }

 /** Seismic/tsunami strip (Breaking News M6+ included) with its entrance. */
 public static Handle seismic(Context context,Alert alert,boolean demo,boolean replay,
                              long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alert,demo,replay,cfg);
  configureSeismicFromDuration(row,alert,durationMs);
  return wrap(context,row,row.effects,durationMs,cfg,false);
 }
 /**
  * durationMs do contrato sismico e slot + tail inteiros
  * (tempo do overlay, tambem em L): o core deriva strip/tail
  * sozinho para o mapa revelar/respirar no tempo certo mesmo
  * se o host nao chamar Handle.configureSeismicTail (que
  * continua valendo como override explicito).
  */
 private static void configureSeismicFromDuration(View row,Alert alert,
                                                  long durationMs){
  long tail=SeismicInsetModel.tail(alert);
  long strip=durationMs>tail?durationMs-tail:Math.max(0,durationMs);
  if(row instanceof NewsBannerView)
   ((NewsBannerView)row).configureSeismic(strip,tail);
  else if(row instanceof BrazilNationalBannerView)
   ((BrazilNationalBannerView)row).configureSeismic(strip,tail);
 }
 /** Tail do overlay do sismo (M6 +25s, M7 +35s, M8 +45s,
  *  demais +15s; pareado/tsunami 0). */
 public static long seismicTailMs(Alert alert){
  return SeismicInsetModel.tail(alert);
 }
 /** Tempo de tela inteiro do sismo: slot + tail, sem encurtar
  *  em L nem em overlay. */
 public static long seismicRedirectDurationMs(long slotMs,Alert alert){
  return Math.max(0,slotMs)+SeismicInsetModel.tail(alert);
 }

 /**
  * Brazil national strip (SISMO NO BRASIL) with its entrance: the exact
  * Argos strip — magnitude plate, state map with epicenter, headline/
  * place/depth/time, clock, seismic ticker and the official animated
  * logo — plus the detail map in the reserved map area when the host
  * supplies mapSpace + a MapHostFactory (defaultMapHostFactory() is the
  * same MapInset the overlay draws). Nothing redrawn by the host.
  */
 public static Handle brazil(Context context,Alert alert,boolean demo,boolean replay,
                             long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  BrazilNationalBannerView row=new BrazilNationalBannerView(context,alert,demo,replay,cfg);
  configureSeismicFromDuration(row,alert,durationMs);
  return wrap(context,row,row.effects,durationMs,cfg,false);
 }

 /** True when the alert takes the Brazil strip, as in the Argos overlay:
  * Brazilian earthquake (country/catalog/title, or coordinates inside a
  * real state polygon from the bundled outlines), never compact/regional. */
 public static boolean isBrazilAlert(Context context,Alert alert){
  return BrazilNationalBannerView.isBrazilAlert(context,alert);
 }

 /** Regional M5.x strip with its entrance. */
 public static Handle regional(Context context,Alert alert,boolean demo,boolean replay,
                               long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alert,demo,replay,true,cfg);
  configureSeismicFromDuration(row,alert,durationMs);
  return wrap(context,row,row.effects,durationMs,cfg,false);
 }

 /** Daily seismic summary strip with its entrance. */
 public static Handle summary(Context context,List<Alert> alerts,String day,boolean replay,
                              boolean complete,long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alerts,day,replay,complete,cfg);
  return wrap(context,row,row.effects,durationMs,cfg,true);
 }


 /** Pure civil-defense notice data for {@link #civil}. Absent values stay
  *  absent: sent/expires 0 = not informed, never invented. */
 public static final class CivilData {
  public final String issuer,message,severity,area;
  public final long sentEpochMs,expiresEpochMs;
  public CivilData(String issuer,String message,String severity,String area,
                   long sentEpochMs,long expiresEpochMs){
   this.issuer=issuer==null?"":issuer;this.message=message==null?"":message;
   this.severity=severity==null?"":severity;this.area=area==null?"":area;
   this.sentEpochMs=sentEpochMs;this.expiresEpochMs=expiresEpochMs;
  }
 }

 /** Pure rain-forecast data for {@link #rain}, mirroring the facts the
  *  Argos rain strip draws (topic/headline/metrics derive in the core
  *  from these, exactly as in the overlay). NaN/-1 = unknown. */
 public static final class RainData {
  public final String state,level,title,stopText,durationText;
  public final double rateMmH,amountMm,forecastRateMmH;
  public final long atEpochMs,expiresEpochMs;
  public final int arrivalMinutes,endMinutes,durationMinutes;
  public final boolean rain;
  /** Boletim horario real do mesmo cartao (temperatura/sensacao/
   *  idade do modelo que o ticker da chuva desenha) e a analise
   *  IA da chuva (cache "rain" do Argos): no host nao ha esse
   *  cache, entao atravessam no evento, como o briefing da
   *  temperatura. null/vazio = ausencia, nunca inventado. */
  public final WeatherData weather;
  public final String briefing;
  // Alarme de chuva da Liberdade (eco de radar): fatos rainAlarm*
  // do fio; alarm=false = chuva por previsao, como sempre.
  public final boolean alarm,alarmRainNow,alarmPartial;
  public final double alarmDistanceKm,alarmSpeedKmh,alarmPeakRateMmH;
  public final int alarmIntensityScore,alarmAreaScore,alarmEtaMinutes;
  public final String alarmDirection,alarmMotionDirection;
  public final long alarmFrameAtEpochMs;
  public RainData(String state,String level,String title,String stopText,
                  String durationText,double rateMmH,double amountMm,
                  double forecastRateMmH,long atEpochMs,long expiresEpochMs,
                  int arrivalMinutes,int endMinutes,int durationMinutes,boolean rain){
   this.state=state==null?"":state;this.level=level==null?"":level;
   this.title=title==null?"":title;this.stopText=stopText==null?"":stopText;
   this.durationText=durationText==null?"Duração ainda indefinida":durationText;
   this.rateMmH=rateMmH;this.amountMm=amountMm;this.forecastRateMmH=forecastRateMmH;
   this.atEpochMs=atEpochMs;this.expiresEpochMs=expiresEpochMs;
   this.arrivalMinutes=arrivalMinutes;this.endMinutes=endMinutes;
   this.durationMinutes=durationMinutes;this.rain=rain;
   this.weather=null;this.briefing="";
   this.alarm=false;this.alarmRainNow=false;this.alarmPartial=false;
   this.alarmDistanceKm=Double.NaN;this.alarmSpeedKmh=Double.NaN;
   this.alarmPeakRateMmH=Double.NaN;this.alarmIntensityScore=-1;
   this.alarmAreaScore=-1;this.alarmEtaMinutes=-1;
   this.alarmDirection="";this.alarmMotionDirection="";
   this.alarmFrameAtEpochMs=0;
  }
  private RainData(RainData base,WeatherData weather,String briefing){
   this.state=base.state;this.level=base.level;this.title=base.title;
   this.stopText=base.stopText;this.durationText=base.durationText;
   this.rateMmH=base.rateMmH;this.amountMm=base.amountMm;
   this.forecastRateMmH=base.forecastRateMmH;
   this.atEpochMs=base.atEpochMs;this.expiresEpochMs=base.expiresEpochMs;
   this.arrivalMinutes=base.arrivalMinutes;this.endMinutes=base.endMinutes;
   this.durationMinutes=base.durationMinutes;this.rain=base.rain;
   this.weather=weather;this.briefing=briefing==null?"":briefing;
   this.alarm=base.alarm;this.alarmRainNow=base.alarmRainNow;
   this.alarmPartial=base.alarmPartial;
   this.alarmDistanceKm=base.alarmDistanceKm;
   this.alarmSpeedKmh=base.alarmSpeedKmh;
   this.alarmPeakRateMmH=base.alarmPeakRateMmH;
   this.alarmIntensityScore=base.alarmIntensityScore;
   this.alarmAreaScore=base.alarmAreaScore;
   this.alarmEtaMinutes=base.alarmEtaMinutes;
   this.alarmDirection=base.alarmDirection;
   this.alarmMotionDirection=base.alarmMotionDirection;
   this.alarmFrameAtEpochMs=base.alarmFrameAtEpochMs;
  }
  private RainData(RainData base,boolean rainNow,boolean partial,
                   double distanceKm,String direction,int intensityScore,
                   int areaScore,double peakRateMmH,String motionDirection,
                   double speedKmh,int etaMinutes,long frameAtEpochMs){
   this.state=base.state;this.level=base.level;this.title=base.title;
   this.stopText=base.stopText;this.durationText=base.durationText;
   this.rateMmH=base.rateMmH;this.amountMm=base.amountMm;
   this.forecastRateMmH=base.forecastRateMmH;
   this.atEpochMs=base.atEpochMs;this.expiresEpochMs=base.expiresEpochMs;
   this.arrivalMinutes=base.arrivalMinutes;this.endMinutes=base.endMinutes;
   this.durationMinutes=base.durationMinutes;this.rain=base.rain;
   this.weather=base.weather;this.briefing=base.briefing;
   this.alarm=true;this.alarmRainNow=rainNow;this.alarmPartial=partial;
   this.alarmDistanceKm=distanceKm;this.alarmSpeedKmh=speedKmh;
   this.alarmPeakRateMmH=peakRateMmH;
   this.alarmIntensityScore=intensityScore;this.alarmAreaScore=areaScore;
   this.alarmEtaMinutes=etaMinutes;
   this.alarmDirection=direction==null?"":direction;
   this.alarmMotionDirection=motionDirection==null?"":motionDirection;
   this.alarmFrameAtEpochMs=frameAtEpochMs;
  }
  /** Mesmos dados mais os fatos do alarme de chuva da Liberdade
   *  (rainAlarm* do fio): a tarja do host desenha distancia,
   *  intensidade/area e chegada estimada, igual ao overlay. */
  public RainData withAlarm(boolean rainNow,boolean partial,
                            double distanceKm,String direction,
                            int intensityScore,int areaScore,
                            double peakRateMmH,String motionDirection,
                            double speedKmh,int etaMinutes,
                            long frameAtEpochMs){
   return new RainData(this,rainNow,partial,distanceKm,direction,
    intensityScore,areaScore,peakRateMmH,motionDirection,speedKmh,
    etaMinutes,frameAtEpochMs);
  }
  /** Same data plus the real hourly weather and rain AI briefing
   *  the normal rain ticker draws (temperature/feels/source age
   *  and the complementary analysis). */
  public RainData withWeather(WeatherData weather,String briefing){
   return new RainData(this,weather,briefing);
  }
 }

 /** Pure storm data for {@link #storm}: observed core, localized
  *  hail/severe-potential forecast, or METAR/lightning observation —
  *  the three storm shapes the Argos strip draws. */
 public static final class StormData {
  public enum Mode { OBSERVED, FORECAST, OBSERVATION }
  public final Mode mode;
  /** FORECAST: "POSSIBILIDADE DE GRANIZO"/"POTENCIAL SEVERO" (or the
   *  forecast title); OBSERVATION: phenomenon title; OBSERVED: unused. */
  public final String title;
  public final String stateUf,station,models,severePotentialLabel;
  public final double latitude,longitude,peakDbz;
  public final long atEpochMs,previousAtEpochMs,startEpochMs,endEpochMs;
  public final int count;
  public final boolean lightning,hailSignal,radarPresent;
  public final String place,movementText,radarSource;
  private StormData(Mode mode,String title,String stateUf,String station,String models,
                    String severePotentialLabel,double latitude,double longitude,double peakDbz,
                    long at,long previousAt,long start,long end,int count,
                    boolean lightning,boolean hailSignal,boolean radarPresent,
                    String place,String movementText,String radarSource){
   this.mode=mode;this.title=title==null?"":title;this.stateUf=stateUf==null?"":stateUf;
   this.station=station==null?"":station;this.models=models==null?"":models;
   this.severePotentialLabel=severePotentialLabel==null?"":severePotentialLabel;
   this.latitude=latitude;this.longitude=longitude;this.peakDbz=peakDbz;
   this.atEpochMs=at;this.previousAtEpochMs=previousAt;this.startEpochMs=start;
   this.endEpochMs=end;this.count=count;this.lightning=lightning;
   this.hailSignal=hailSignal;this.radarPresent=radarPresent;
   this.place=place==null?"":place;this.movementText=movementText==null?"":movementText;
   this.radarSource=radarSource==null?"":radarSource;
  }
  public static StormData observed(String place,double peakDbz,String movementText,
                                   boolean hailSignal,long previousAtEpochMs,long atEpochMs,
                                   String radarSource,String severePotentialLabel){
   return new StormData(Mode.OBSERVED,"","","","",severePotentialLabel,
    Double.NaN,Double.NaN,peakDbz,atEpochMs,previousAtEpochMs,0,0,0,
    false,hailSignal,true,place,movementText,radarSource);
  }
  public static StormData forecast(String title,double latitude,double longitude,
                                   String models,long atEpochMs,boolean radarPresent){
   return new StormData(Mode.FORECAST,title,"","",models,"",
    latitude,longitude,Double.NaN,atEpochMs,0,0,0,0,
    false,false,radarPresent,"","","");
  }
  public static StormData observation(boolean lightning,String title,String stateUf,
                                      String station,long startEpochMs,long endEpochMs,int count){
   return new StormData(Mode.OBSERVATION,title,stateUf,station,"","",
    Double.NaN,Double.NaN,Double.NaN,endEpochMs,0,startEpochMs,endEpochMs,count,
    lightning,false,false,"","","");
  }
 }

 /**
  * Pure map/radar frame data for the civil/rain/storm inset (Fase 3 r2).
  * image may be null: that is the placeholder that reserves mapSpace
  * while the real image is in flight; the inset still draws its honest
  * source labels and timing(atEpochMs). source is the wire whitelist
  * RADAR|RAINVIEWER|STORM|NASA|REALEARTH; west/south/east/north are
  * the real scope of the frame, never invented. Invalid data (source
  * outside the whitelist, at<=0, unordered/out-of-globe scope) is
  * treated as no frame at all: no inset, no reserved space.
  * Bitmap ownership stays with the host for the single frame
  * (setMapFrame): the core never recycles it. Sequence frames
  * (Handle.setMapSequence) transfer ownership to the core -- see
  * ArgosMapSequence.
  */
 public static final class MapFrameData {
  public final Bitmap image;
  public final long atEpochMs;
  public final String source,scopeName,credit;
  public final double west,south,east,north;
  public final boolean partialCoverage;
  /** Movimento das nuvens pre-computado pelo produtor (texto +
   *  quadros comparados), o segmento que o ticker de chuva/
   *  temperatura anexa ao frame de satelite no overlay. Vazio/
   *  0 = sem estimativa confiavel, como no overlay. */
  public final String motionText;
  public final long motionNewerAtEpochMs,motionOlderAtEpochMs;
  /** Composto satelite+radar: base GOES sob o eco translucido.
   *  satelliteAtEpochMs e o horario da base; atEpochMs continua o
   *  do radar. Antes nao atravessava o fio e o inset rotulava
   *  "RADAR" em vez de "SATELITE + RADAR", sem validar a
   *  idade da base no host. false/0 = frame sem base. */
  public final boolean satelliteBase;
  public final long satelliteAtEpochMs;
  /** Fase protagonista na sequencia animada (variante B):
   *  "CLOUD"|"RAIN"|"LIGHTNING"; "" = composto cronologico. */
  public final String phase;
  public MapFrameData(Bitmap image,long atEpochMs,String source,String scopeName,
                      double west,double south,double east,double north,
                      String credit,boolean partialCoverage){
   this.image=image;this.atEpochMs=atEpochMs;
   this.source=source==null?"":source;
   this.scopeName=scopeName==null?"":scopeName;
   this.west=west;this.south=south;this.east=east;this.north=north;
   this.credit=credit==null?"":credit;
   this.partialCoverage=partialCoverage;
   this.motionText="";this.motionNewerAtEpochMs=0;this.motionOlderAtEpochMs=0;
   this.satelliteBase=false;this.satelliteAtEpochMs=0;this.phase="";
  }
  private MapFrameData(MapFrameData base,String motionText,
                       long motionNewerAtEpochMs,long motionOlderAtEpochMs,
                       boolean satelliteBase,long satelliteAtEpochMs,
                       String phase){
   this.image=base.image;this.atEpochMs=base.atEpochMs;
   this.source=base.source;this.scopeName=base.scopeName;
   this.west=base.west;this.south=base.south;
   this.east=base.east;this.north=base.north;
   this.credit=base.credit;this.partialCoverage=base.partialCoverage;
   this.motionText=motionText==null?"":motionText;
   this.motionNewerAtEpochMs=motionNewerAtEpochMs;
   this.motionOlderAtEpochMs=motionOlderAtEpochMs;
   this.satelliteBase=satelliteBase;
   this.satelliteAtEpochMs=satelliteAtEpochMs;
   this.phase=phase==null?"":phase;
  }
  /** Same frame plus the real cloud-motion estimate, when the
   *  producer computed one. */
  public MapFrameData withMotion(String motionText,
                                 long motionNewerAtEpochMs,
                                 long motionOlderAtEpochMs){
   return new MapFrameData(this,motionText,
    motionNewerAtEpochMs,motionOlderAtEpochMs,
    satelliteBase,satelliteAtEpochMs,phase);
  }
  /** Same frame as a satellite+radar composite: GOES base under
   *  the translucent echo, base time satelliteAtEpochMs. */
  public MapFrameData withSatelliteBase(long satelliteAtEpochMs){
   return new MapFrameData(this,motionText,
    motionNewerAtEpochMs,motionOlderAtEpochMs,
    true,satelliteAtEpochMs,phase);
  }
  /** Same frame declaring its protagonist phase in the animated
   *  sequence: "CLOUD", "RAIN" or "LIGHTNING" (anything else is
   *  treated as no phase, the chronological composite). For
   *  LIGHTNING the credit should carry the real window, e.g.
   *  "raios · janela de 15 min até 11:03". */
  public MapFrameData withPhase(String phase){
   return new MapFrameData(this,motionText,
    motionNewerAtEpochMs,motionOlderAtEpochMs,
    satelliteBase,satelliteAtEpochMs,phase);
  }
  boolean valid(){
   return atEpochMs>0
    &&("RADAR".equals(source)||"RAINVIEWER".equals(source)
      ||"STORM".equals(source)||"NASA".equals(source)
      ||"REALEARTH".equals(source))
    &&Double.isFinite(west)&&Double.isFinite(south)
    &&Double.isFinite(east)&&Double.isFinite(north)
    &&west>=-180&&east<=180&&west<east
    &&south>=-90&&north<=90&&south<north;
  }
 }

 /** Converts valid MapFrameData to the inset model; null when invalid. */
 static ArgosMapFrame toMapFrame(MapFrameData data){
  if(data==null||!data.valid())return null;
  boolean motion=!data.motionText.isEmpty()
   &&data.motionOlderAtEpochMs>0
   &&data.motionNewerAtEpochMs>data.motionOlderAtEpochMs;
  ArgosMapFrame frame=new ArgosMapFrame(data.image,null,data.atEpochMs,
   new InfraredPlan.Scope(data.scopeName,data.west,data.south,data.east,data.north),
   ArgosMapFrame.Source.valueOf(data.source),data.credit,data.partialCoverage,
   motion?data.motionText:null,
   motion?data.motionNewerAtEpochMs:0,
   motion?data.motionOlderAtEpochMs:0);
  frame.satelliteBase=data.satelliteBase;
  frame.satelliteAt=data.satelliteAtEpochMs;
  frame.phase=phaseOf(data.phase);
  return frame;
 }

 /** Wire phase name to the model; unknown/empty = composite. */
 static ArgosMapFrame.Phase phaseOf(String phase){
  if("CLOUD".equals(phase))return ArgosMapFrame.Phase.CLOUD;
  if("RAIN".equals(phase))return ArgosMapFrame.Phase.RAIN;
  if("LIGHTNING".equals(phase))return ArgosMapFrame.Phase.LIGHTNING;
  return ArgosMapFrame.Phase.NONE;
 }

 /** Last-good rule for setMapFrame: only at >= the frame on screen. */
 static boolean mapFrameAccepts(long currentAtEpochMs,long newAtEpochMs){
  return newAtEpochMs>0&&(currentAtEpochMs<=0||newAtEpochMs>=currentAtEpochMs);
 }

 /** Civil-defense strip: the exact Argos content (source plate, location,
  *  two-line/scrolling message, provenance ticker), no host redraw. */
 public static Handle civil(Context context,CivilData data,boolean demo,boolean replay,
                            boolean fromPhone,long durationMs,ArgosBannerConfig config){
  return civil(context,data,demo,replay,fromPhone,durationMs,config,null);
 }

 /**
  * Civil strip with the real radar frame (or its placeholder, image
  * null) reserving the inset space in the L side column. Phone relay
  * has no radar: the frame is ignored there, never invented.
  */
 public static Handle civil(Context context,CivilData data,boolean demo,boolean replay,
                            boolean fromPhone,long durationMs,ArgosBannerConfig config,
                            MapFrameData frame){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("",data.issuer,data.message,
   data.severity,data.sentEpochMs,data.expiresEpochMs,data.area);
  TvBroadcastInfoView row=fromPhone
   ?(replay?TvBroadcastInfoView.civilPhoneReplay(context,notice,cfg)
           :TvBroadcastInfoView.civilPhone(context,notice,demo,cfg))
   :TvBroadcastInfoView.civilAlert(context,notice,demo,replay,toMapFrame(frame),cfg);
  return wrapInfo(context,row,durationMs,cfg);
 }

 /** Heavy-rain strip: the exact Argos content (topic, headline, amount/
  *  intensity/duration metrics and the whole briefing ticker —
  *  temperature/feels from the real hourly weather and the rain
  *  AI analysis carried in the event via RainData.withWeather,
  *  exactly as the normal strip reads them from the Argos cache;
  *  absent analysis stays absent, never invented). */
 public static Handle rain(Context context,RainData data,long durationMs,
                           ArgosBannerConfig config){
  return rain(context,data,false,durationMs,config,null);
 }
 /** Rain strip with the demo flag: a fictitious test keeps its
  *  TESTE FICTÍCIO status and simulation ticker in the L too,
  *  never looking like a real alert. */
 public static Handle rain(Context context,RainData data,boolean demo,
                           long durationMs,ArgosBannerConfig config,
                           MapFrameData frame){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  TvBroadcastInfoView row=TvBroadcastInfoView.rain(context,
   toRainSummary(data),toWeatherSummary(data.weather),demo,cfg,
   toMapFrame(frame));
  row.rainBriefing(data.briefing);
  return wrapInfo(context,row,durationMs,cfg);
 }
 private static RainForecast.Summary toRainSummary(RainData data){
  if(data!=null&&data.alarm)return RainForecast.Summary.alarmFacts(
   data.alarmRainNow,data.alarmPartial,data.alarmDistanceKm,
   data.alarmDirection,data.alarmIntensityScore,data.alarmAreaScore,
   data.alarmPeakRateMmH,data.alarmMotionDirection,data.alarmSpeedKmh,
   data.alarmEtaMinutes,data.alarmFrameAtEpochMs,data.expiresEpochMs);
  return data==null?null:new RainForecast.Summary(data.state,data.level,
   data.title,data.rateMmH,data.amountMm,data.stopText,data.atEpochMs,
   data.expiresEpochMs,data.rain,data.arrivalMinutes,data.endMinutes,
   data.durationMinutes,data.forecastRateMmH,data.durationText);
 }
 private static WeatherForecast.Summary toWeatherSummary(WeatherData data){
  if(data==null)return null;
  WeatherForecast.Summary summary=new WeatherForecast.Summary(
   data.temperature,data.condition,data.wind,data.humidity,data.timing,
   data.expiresEpochMs,data.stormForecast,data.temperatureValue,
   data.feelsValue,data.humidityValue,data.windValue,data.gustValue,
   data.conditionKey,data.generatedAtEpochMs,data.referenceAtEpochMs);
  summary.windDirection=data.windDirection;
  return summary;
 }

 /**
  * Rain strip with the real radar/satellite frame (or its placeholder,
  * image null) reserving the same inset the Argos overlay draws from
  * the live supplier. Null frame keeps the previous behaviour: the
  * inset space follows config.weatherMapEnabled()/mapSpace() and the
  * strip draws its honest reserve text until setMapFrame delivers a
  * real frame (rain frame arrives late, after the SHOW_EVENT).
  *
  * Ambient rain behind the strip content is the host's per-route
  * choice: pass config.toBuilder().rainAmbient(true) for the rain
  * event only. The core draws it behind tabs/text/logo, contained
  * in the strip, and never with effects OFF.
  */
 public static Handle rain(Context context,RainData data,long durationMs,
                           ArgosBannerConfig config,MapFrameData frame){
  return rain(context,data,false,durationMs,config,frame);
 }

 /**
  * Market strip for the L: the official market chrome with only
  * "COTAÇÕES" in the body. The dollar/Brent panel (value, change,
  * real-series mini chart) belongs to the host side column; no
  * value is repeated in the lower-third.
  *
  * Host contract (Mosaico L): pass
  * {@code config.toBuilder().marketOpeningHold(true).build()} on this
  * route to hold the real centered "COTAÇÕES" opening scene for the
  * whole slot -- visible until the slot ends, no seam into the strip
  * body, exit without a body flash. Without the flag the opening
  * seams into the static body as today; no other category changes.
  */
 public static Handle marketHeadline(Context context,boolean demo,
                                     long durationMs,ArgosBannerConfig config){
  return marketHeadline(context,demo,durationMs,config,null);
 }

 /**
  * Pure market data for the L side cards (Dolar/Brent) and for the
  * live area chart behind the COTAÇÕES title. Every field is the
  * real quote the Argos already holds: formatted value, signed
  * percent text ("" = unavailable) and the real 1-minute close
  * series (at most 48 points, empty when the source delivered no
  * series -- never synthesized from the price, never interpolated).
  * The host draws each card from label+value+change+series; an
  * absent quote is an absent card, not a zero.
  */
 public static final class MarketData {
  public final String dollarValue,dollarChange,brentValue,brentChange;
  public final double[] dollarSeries,brentSeries;
  public final long asOfEpochMs;
  public final String source;
  /** Contexto de sessao que o ticker da tarja normal de mercado
   *  rola (contexto do dolar no Brasil + base das sessoes Brent/
   *  dolar, calculados no Argos): atravessa no evento para o
   *  ticker do L nao perder esse segmento. Vazio = ausencia. */
  public final String context;
  public MarketData(String dollarValue,String dollarChange,
                    double[] dollarSeries,String brentValue,
                    String brentChange,double[] brentSeries,
                    long asOfEpochMs,String source){
   this.dollarValue=dollarValue==null?"":dollarValue;
   this.dollarChange=dollarChange==null?"":dollarChange;
   this.dollarSeries=DollarQuote.cleanSeries(dollarSeries);
   this.brentValue=brentValue==null?"":brentValue;
   this.brentChange=brentChange==null?"":brentChange;
   this.brentSeries=BrentQuote.cleanSeries(brentSeries);
   this.asOfEpochMs=asOfEpochMs;
   this.source=source==null?"":source;
   this.context="";
  }
  private MarketData(MarketData base,String context){
   this.dollarValue=base.dollarValue;this.dollarChange=base.dollarChange;
   this.dollarSeries=base.dollarSeries;
   this.brentValue=base.brentValue;this.brentChange=base.brentChange;
   this.brentSeries=base.brentSeries;
   this.asOfEpochMs=base.asOfEpochMs;this.source=base.source;
   this.context=context==null?"":context;
  }
  /** Same data plus the real session-context ticker segment. */
  public MarketData withContext(String context){
   return new MarketData(this,context);
  }
  /** Sinal real do Brent (-1/0/1) a partir do percentual formatado. */
  int brentDirection(){
   String change=brentChange.trim();
   if(change.startsWith("+"))return 1;
   if(change.startsWith("-")||change.startsWith("−"))return -1;
   return 0;
  }
 }

 /**
  * Same COTAÇÕES strip with the real dollar series drawing the
  * live area chart behind the title (opening scene and body) and
  * the real Brent sign on the icon arrow. Values are NOT repeated
  * in the strip: they belong to the host side cards, fed by the
  * same {@link MarketData}. Null data = previous behaviour.
  */
 public static Handle marketHeadline(Context context,boolean demo,
                                     long durationMs,
                                     ArgosBannerConfig config,
                                     MarketData data){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  TvBroadcastInfoView row=TvBroadcastInfoView.marketHeadline(context,demo,
   cfg,data==null?null:data.dollarSeries,
   data==null?0:data.brentDirection());
  if(data!=null)row.marketContext(data.context);
  return wrapInfo(context,row,durationMs,cfg);
 }

 /** Pure hourly-weather data for {@link #weather}, mirroring the
  *  facts the Argos temperature strip draws. Empty string/0 =
  *  absent, never invented. rain may be null. */
 public static final class WeatherData {
  public final String temperature,condition,humidity,wind,timing;
  public final String temperatureValue,feelsValue,humidityValue;
  public final String windValue,gustValue,windDirection,conditionKey;
  public final long expiresEpochMs,generatedAtEpochMs,referenceAtEpochMs;
  public final boolean stormForecast;
  public final RainData rain;
  /** Ticker content the overlay reads from the Argos briefing
   *  cache / previous bulletin: AI briefing, outlook and trend.
   *  The host passes the real texts from the event so the ready
   *  strip is reproduced whole, never trimmed. Empty = absent. */
  public final String briefing,outlook,trend;
  public WeatherData(String temperature,String condition,String humidity,
                     String wind,String timing,String temperatureValue,
                     String feelsValue,String humidityValue,String windValue,
                     String gustValue,String windDirection,String conditionKey,
                     long expiresEpochMs,long generatedAtEpochMs,
                     long referenceAtEpochMs,boolean stormForecast,RainData rain){
   this.temperature=temperature==null?"":temperature;
   this.condition=condition==null?"":condition;
   this.humidity=humidity==null?"":humidity;
   this.wind=wind==null?"":wind;
   this.timing=timing==null?"":timing;
   this.temperatureValue=temperatureValue==null?"—":temperatureValue;
   this.feelsValue=feelsValue==null?"—":feelsValue;
   this.humidityValue=humidityValue==null?"—":humidityValue;
   this.windValue=windValue==null?"—":windValue;
   this.gustValue=gustValue==null?"—":gustValue;
   this.windDirection=windDirection==null?"N/D":windDirection;
   this.conditionKey=conditionKey==null?"":conditionKey;
   this.expiresEpochMs=expiresEpochMs;
   this.generatedAtEpochMs=generatedAtEpochMs;
   this.referenceAtEpochMs=referenceAtEpochMs;
   this.stormForecast=stormForecast;
   this.rain=rain;
   this.briefing="";this.outlook="";this.trend="";
  }
  private WeatherData(WeatherData base,String briefing,String outlook,String trend){
   this.temperature=base.temperature;this.condition=base.condition;
   this.humidity=base.humidity;this.wind=base.wind;this.timing=base.timing;
   this.temperatureValue=base.temperatureValue;this.feelsValue=base.feelsValue;
   this.humidityValue=base.humidityValue;this.windValue=base.windValue;
   this.gustValue=base.gustValue;this.windDirection=base.windDirection;
   this.conditionKey=base.conditionKey;this.expiresEpochMs=base.expiresEpochMs;
   this.generatedAtEpochMs=base.generatedAtEpochMs;
   this.referenceAtEpochMs=base.referenceAtEpochMs;
   this.stormForecast=base.stormForecast;this.rain=base.rain;
   this.briefing=briefing==null?"":briefing;
   this.outlook=outlook==null?"":outlook;
   this.trend=trend==null?"":trend;
  }
  /** Same data plus the real ticker texts (briefing/outlook/trend). */
  public WeatherData withBriefing(String briefing,String outlook,String trend){
   return new WeatherData(this,briefing,outlook,trend);
  }
 }

 /** Temperature strip: the exact Argos hourly-weather content. */
 public static Handle weather(Context context,WeatherData data,boolean demo,
                              long durationMs,ArgosBannerConfig config){
  return weather(context,data,demo,durationMs,config,null);
 }

 /**
  * Temperature strip with the real radar/satellite frame (or its
  * placeholder, image null) reserving the same inset as rain; the
  * animation stays contained in the strip/side column, never
  * full-screen. Null frame keeps the config weather-map behaviour.
  */
 public static Handle weather(Context context,WeatherData data,boolean demo,
                              long durationMs,ArgosBannerConfig config,
                              MapFrameData frame){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  WeatherForecast.Summary summary=toWeatherSummary(data);
  RainForecast.Summary rain=toRainSummary(data.rain);
  TvBroadcastInfoView row=TvBroadcastInfoView.weather(
   context,rain,summary,demo,cfg,toMapFrame(frame));
  row.weatherBriefing(data.briefing,data.outlook,data.trend);
  return wrapInfo(context,row,durationMs,cfg);
 }

 /** Premium daily forecast strip from the structured forecastJson
  *  wire field; invalid/absent JSON falls back to the plain text. */
 public static Handle forecast(Context context,String title,String detail,
   String forecastJson,long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  DailyWeatherBrief.Forecast forecast=DailyWeatherBrief.fromJson(forecastJson);
  TvBroadcastInfoView row=forecast==null
   ?TvBroadcastInfoView.dailyWeather(context,title,detail,cfg)
   :TvBroadcastInfoView.dailyWeather(context,title,forecast,cfg);
  return wrapInfo(context,row,durationMs,cfg);
 }


 /**
  * Tarja CGE premium (estados de criticidade de São Paulo): a
  * mesma peça oficial do overlay do Argos TV, inteira no host —
  * placa CGE/SÃO PAULO, ícone animado pelo fenômeno/nível, aba
  * com o estado + AO VIVO, chips das áreas por nível sem "...",
  * ticker rolante inteiro e inset satélite+IR de São Paulo.
  * cgeJson é o campo estruturado do fio (estados kind/area/
  * level/since); sem ele, o detalhe agrupado antigo é relido —
  * nunca reserva genérica. frame é o frame real satélite+IR (ou
  * placeholder image null com meta, reservando o inset);
  * expectFrame sem frame reserva o inset com placeholder
  * honesto e o frame tardio entra por Handle.setMapFrame, sem
  * re-entrada. Sem frame nem expectativa, nenhum inset vazio.
  * Validade: o CGE não publica expiração do estado — nada aqui
  * finge validade a partir do slot de exibição.
  */
 public static Handle cge(Context context,String title,String detail,
   String cgeJson,long durationMs,ArgosBannerConfig config){
  return cge(context,title,detail,cgeJson,durationMs,config,null,false);
 }
 public static Handle cge(Context context,String title,String detail,
   String cgeJson,long durationMs,ArgosBannerConfig config,
   MapFrameData frame,boolean expectFrame){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  TvBroadcastInfoView row=TvBroadcastInfoView.cgeState(context,title,
   detail,cgeJson,toMapFrame(frame),expectFrame||frame!=null,cfg);
  return wrapInfo(context,row,durationMs,cfg);
 }

 /** Storm strip (observed core / hail & severe-potential forecast /
  *  METAR & lightning observation): the exact Argos content. Without a
  *  map frame the inset stays empty, as in the overlay without radar. */
 public static Handle storm(Context context,StormData data,long durationMs,
                            ArgosBannerConfig config){
  return storm(context,data,durationMs,config,null);
 }

 /**
  * Storm strip with the real frame (or its placeholder, image null)
  * reserving the inset. Observed core: the existing storm facts ride
  * on the frame and the scope is the frame's real scope (no fixed
  * SOUTHEAST when a frame is present). Forecast/observation: the real
  * scope becomes the forecastScope of the inset point.
  */
 public static Handle storm(Context context,StormData data,long durationMs,
                            ArgosBannerConfig config,MapFrameData mapFrame){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  ArgosMapFrame frame=toMapFrame(mapFrame);
  TvBroadcastInfoView row;
  switch(data.mode){
   case OBSERVED:{
    if(frame==null)frame=new ArgosMapFrame(null,null,data.atEpochMs,
     InfraredPlan.SOUTHEAST,ArgosMapFrame.Source.STORM,"",false,null,0,0);
    frame.stormPeakDbz=data.peakDbz;frame.stormPreviousAt=data.previousAtEpochMs;
    frame.stormMovementText=data.movementText;frame.stormHailSignal=data.hailSignal;
    frame.stormPlace=data.place;
    row=TvBroadcastInfoView.satellite(context,frame,"",cfg);
    break;
   }
   case FORECAST:
    row=frame==null
     ?TvBroadcastInfoView.localizedForecastPublic(context,data.title,data.latitude,
       data.longitude,data.models,data.atEpochMs,data.radarPresent,cfg)
     :TvBroadcastInfoView.localizedForecast(context,data.title,data.latitude,
       data.longitude,data.models,data.atEpochMs,frame.scope,frame,cfg);
    break;
   default:
    row=TvBroadcastInfoView.weatherObservation(context,data.lightning,data.title,
     data.stateUf,data.station,data.startEpochMs,data.endEpochMs,data.count,
     frame==null?null:frame.scope,frame,cfg);
    break;
  }
  if(!data.severePotentialLabel.isEmpty())row.showPotential(data.severePotentialLabel);
  return wrapInfo(context,row,durationMs,cfg);
 }

 private static Handle wrapInfo(Context context,TvBroadcastInfoView row,long durationMs,
                                ArgosBannerConfig cfg){
  BannerRevealLayout host=new BannerRevealLayout(context,cfg);
  host.addView(row,new FrameLayout.LayoutParams(-1,-1));
  host.reveal(row.effects.animated()?0:1);
  host.configure(row.effects,durationMs);
  return new Handle(host,row,row.effects,cfg,true);
 }

 /**
  * Official entrance for any category over host content sized to the strip
  * (126 virtual units tall, plus config.mapSpace() when a map area is
  * reserved). This is how a host plays e.g. the ALERTA EXTREMO entrance
  * today while the civil content view is still being promoted.
  * A null content view plays the entrance over an empty strip.
  */
 public static Handle entrance(Context context,Category category,String headline,String status,
                               View content,long durationMs,boolean replay,boolean demo,
                               ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  TvEffectsController policy=new TvEffectsController(effectsCategory(category),replay,demo,
   TvEffectsController.fromConfig(cfg.effectsMode()),cfg.frameListener());
  View row=content!=null?content:new View(context);
  BannerRevealLayout host=new BannerRevealLayout(context,cfg);
  host.addView(row,new FrameLayout.LayoutParams(-1,-1));
  host.reveal(policy.animated()?0:1);
  String title=headline==null||headline.isEmpty()?headline(category):headline;
  String badge=status==null||status.isEmpty()?(demo?"TESTE FICTÍCIO":replay?"REPLAY":"AO VIVO"):status;
  host.configure(policy,durationMs,title,badge);
  return new Handle(host,null,policy,cfg,false);
 }

 private static Handle wrap(Context context,View row,TvEffectsController policy,
                            long durationMs,ArgosBannerConfig cfg,boolean summary){
  BannerRevealLayout host=new BannerRevealLayout(context,cfg);
  host.addView(row,new FrameLayout.LayoutParams(-1,-1));
  host.reveal(policy.animated()?0:1);
  host.configure(policy,durationMs);
  return new Handle(host,row,policy,cfg,summary);
 }

 /** Official seismic slot duration for the host queue, in milliseconds. */
 public static long seismicDurationMs(Alert alert,int seconds){
  return BannerTimeline.durationMillis(alert,seconds);
 }

 /** Loads the official golden logo artwork shipped in this library. */
 public static void prepareLogo(Context context){OfficialArgosLogo.prepare(context);}
 public static boolean logoAvailable(){return OfficialArgosLogo.available();}

 /**
  * Draws the OFFICIAL animated Argos Orbis brand — the same
  * {@link OfficialArgosLogo} the overlay strip draws: stationary frame
  * and four symbols, eye blinking every 11 s, radar pointer sweeping
  * in 7.2 s — at its official place on the strip (right end,
  * x=830..925, y=31..93 of the 960x126 virtual canvas).
  *
  * For hosts whose strip content is still their own (civil/rain/storm
  * entrance over host content): scale the canvas to virtual strip
  * coordinates, call this, and keep invalidating the content view
  * (~30 fps is plenty for the sweep/blink) while it is shown. Never
  * redraw an invented approximation of the mark.
  *
  * @param elapsedMs presentation elapsed time driving blink/sweep
  * @param animate false freezes the eye open and the pointer
  * @param alpha 0..255, for hosts fading the strip in/out
  * @return false when the official artwork is unavailable (call
  *         {@link #prepareLogo(Context)} first); nothing is drawn
  */
 public static boolean drawOfficialBrand(Canvas canvas,long elapsedMs,
                                         boolean animate,int alpha){
  return drawOfficialBrand(canvas,elapsedMs,animate,alpha,
   ArgosBannerConfig.DEFAULT_STRIP_RIGHT_EDGE);
 }
 /** Same official brand, translated so its right edge meets
  * stripRightEdge (see ArgosBannerConfig.stripRightEdge): the mark
  * keeps size and animation, only the block moves right. */
 public static boolean drawOfficialBrand(Canvas canvas,long elapsedMs,
                                         boolean animate,int alpha,
                                         float stripRightEdge){
  if(canvas==null||!OfficialArgosLogo.available())return false;
  OfficialArgosLogo.draw(canvas,elapsedMs,animate,
   Math.max(0,Math.min(255,alpha)),
   StripGeometry.of(stripRightEdge).dx);
  return true;
 }

 /** One presented strip: add {@link #view()}, then start it on first frame. */
 public static final class Handle {
  private final BannerRevealLayout host;
  private final View row;
  private final TvEffectsController policy;
  private final ArgosBannerConfig config;
  private final boolean summary;

  private Handle(BannerRevealLayout host,View row,TvEffectsController policy,
                 ArgosBannerConfig config,boolean summary){
   this.host=host;this.row=row;this.policy=policy;this.config=config;this.summary=summary;
  }

  public View view(){return host;}
  /** Virtual height to size the host window: strip plus reserved map area. */
  public float totalVirtualHeight(){return STRIP_HEIGHT+mapSpace();}
  public int mapSpace(){
   return row instanceof BannerScene?((BannerScene)row).mapSpace():config.mapSpace();
  }
  public boolean mapBelow(){return config.mapBelow();}
  public boolean animated(){return policy.animated();}
  /** Wipe-in duration the host should animate setReveal(0..1) over. */
  public long entranceMs(){return policy.entranceMs();}
  /** How long the opening holds before the content seam starts. */
  public long openingLeadMs(){return host.openingLead();}

  /**
   * Anchors drawing to the first visible frame, exactly as Argos TV does:
   * the opening starts at {@code whenUptimeMs}; summary content starts
   * after the opening lead, seismic content at the same instant.
   */
  public void startPresentation(long whenUptimeMs,boolean animated){
   host.startPresentation(whenUptimeMs);
   if(row instanceof NewsBannerView)
    ((NewsBannerView)row).startPresentation(whenUptimeMs+(summary?host.openingLead():0),animated);
   else if(row instanceof BrazilNationalBannerView)
    ((BrazilNationalBannerView)row).startPresentation(whenUptimeMs,animated);
   else if(row instanceof TvBroadcastInfoView)
    ((TvBroadcastInfoView)row).startPresentation(whenUptimeMs+host.openingLead(),animated);
  }

  /**
   * Swaps the inset image when the real frame arrives (Fase 3 r2),
   * without re-running the entrance: same view, same strip, only the
   * map frame changes and the view invalidates. Last-good: a frame
   * older than the one on screen (at < current) is refused, so a late
   * or out-of-order delivery never regresses the inset. Returns false
   * when there is no inset to fill (no placeholder reserved) or the
   * data is invalid/older; the strip is untouched either way.
   */
  public boolean setMapFrame(MapFrameData data){
   if(!(row instanceof TvBroadcastInfoView))return false;
   ArgosMapFrame frame=toMapFrame(data);
   return frame!=null&&((TvBroadcastInfoView)row).setMapFrame(frame);
  }

  /**
   * Mapa animado (item 3, variante B): entrega a sequencia de
   * frames compostos do inset, cronologicos (ou agrupados por
   * fase CLOUD/RAIN/LIGHTNING via MapFrameData.withPhase), cada um
   * com atEpochMs e satelliteAtEpochMs proprios. O core ordena,
   * deduplica e mantem os 6 mais novos, reduz cada bitmap para no
   * maximo 512 px de aresta e anima: crossfade real ~250 ms entre
   * vizinhos, hold de 2 s no mais novo, loop ~6 s em FULL, uma
   * passada em SOFT, parado no mais novo em OFF/reduced-motion.
   * O horario do footer do inset avanca frame a frame, com ticks
   * discretos no footer preto; sem Ken Burns, sem interpolar
   * eco/raio. A tarja nao espera a sequencia: ela chega tarde e
   * opcional, depois do frame unico, sem re-entrada.
   *
   * Posse: os bitmaps da sequencia passam ao core (nao reusar nem
   * cachear no host/produtor; decodificar copias dedicadas). A
   * sequencia substituida e reciclada pelo core; clearMapSequence
   * libera a atual. Last-good: sequencia cujo frame mais novo e
   * mais velho que o frame na tela e recusada inteira. Lista com
   * 1 frame valido equivale a setMapFrame. Retorna false sem
   * inset reservado ou sem nenhum frame valido; a tarja e o frame
   * atual ficam intactos.
   */
  public boolean setMapSequence(java.util.List<MapFrameData> data){
   if(!(row instanceof TvBroadcastInfoView)||data==null)return false;
   java.util.List<ArgosMapFrame> frames=new java.util.ArrayList<>();
   for(MapFrameData item:data){
    ArgosMapFrame frame=toMapFrame(item);
    if(frame!=null)frames.add(frame);
   }
   return ((TvBroadcastInfoView)row).setMapSequence(frames);
  }

  /** Libera a sequencia atual (recicla os bitmaps dela, menos o
   *  mais novo) e volta ao frame unico mais novo, parado. */
  public void clearMapSequence(){
   if(row instanceof TvBroadcastInfoView)
    ((TvBroadcastInfoView)row).clearMapSequence();
  }

  /** Wipe progress: 0 hidden, 1 fully revealed. */
  public void setReveal(float progress){host.reveal(progress);}
  /** Marks the exit wipe (map retracts first). Pair with setReveal(1..0). */
  public void setExiting(){host.exiting();}
  public void stop(){policy.stop();}

  /** Seismic map-only tail, as in Argos TV; no-op without a map host. */
  public void configureSeismicTail(long stripMs,long tailMs){
   if(row instanceof NewsBannerView)((NewsBannerView)row).configureSeismic(stripMs,tailMs);
   else if(row instanceof BrazilNationalBannerView)
    ((BrazilNationalBannerView)row).configureSeismic(stripMs,tailMs);
  }
  public boolean enterSeismicMapOnly(){
   return row instanceof NewsBannerView&&((NewsBannerView)row).enterSeismicMapOnly()
    ||row instanceof BrazilNationalBannerView
     &&((BrazilNationalBannerView)row).enterSeismicMapOnly();
  }
 }
}
