package top.monitorglobal.tv;
import android.content.*;import android.graphics.PixelFormat;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.FrameLayout;
final class Banner {
 private static final int TRAVEL_DP=12;
 private static final long EXIT_MS=250;
 private final Context context;private final Handler main=new Handler(Looper.getMainLooper());private View current;private CivilScreenEffect civilScreen;private android.animation.ValueAnimator wipe;private Runnable exitDeadline,onFinished;private TvEffectsController activeEffects;private boolean slotAnimated,mapOnly,cinemaAllowed;private long seismicTail;private String narration="";private java.util.List<String> narrationSummary=java.util.Collections.emptyList();private View awaiting;private ViewTreeObserver.OnPreDrawListener starter;private final Runnable dismiss=this::dismiss,clearCivilScreen=this::stopCivilScreen;
 Banner(Context c){context=c;}
 static int insetDp(Context c){return MapInset.insetDp(c);}
 private int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
 boolean show(Alert a,boolean demo,boolean replay){
  long duration=BannerTimeline.durationMillis(a,Prefs.get(context).getInt("seconds",20));
  // Real Brazil earthquakes (any magnitude) use the approved editorial strip.
  // Paired tsunami reports retain the existing multi-page seismic bulletin.
  View row=BrazilNationalBannerView.isBrazilAlert(context,a)&&!AlertPairing.isPair(a,a.companion)
   ?new BrazilNationalBannerView(context,a,demo,replay):new NewsBannerView(context,a,demo,replay);
  String phrase=TvNarration.seismic(a,demo,replay,false);
  return narrated(showSeismic(row,a,duration,!demo&&!replay&&CinemaMode.allowsEarthquake(a)),phrase,TvNarration.seismicSummary(context,a,demo,phrase));
 }
 /** Regionally monitored M5.0–5.9 uses the genuine seismic bulletin and epicenter
  * map, preserving the original 15s regional slot and seismic 700ms wipe. */
 boolean showRegional(Alert alert,boolean demo,boolean replay){
  String phrase=TvNarration.seismic(alert,demo,replay,true);
  return narrated(showSeismic(new NewsBannerView(context,alert,demo,replay,true),alert,CompactNotice.DURATION_MS,false),phrase,TvNarration.seismicSummary(context,alert,demo,phrase));
 }
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete){return showSummary(alerts,day,replay,complete,null);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,Runnable finished){return showSummary(alerts,day,replay,complete,null,finished);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,DailySeismicTotals totals,Runnable finished){String phrase=TvNarration.category("Resumo diário.",false,replay);return narrated(showView(new NewsBannerView(context,alerts,day,replay,complete,totals),0,alerts.size(),finished),phrase,TvNarration.dailySummary(alerts,totals,phrase));}
 boolean showWeather(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished){
  String phrase=TvNarration.category("Temperatura.",demo,false);return narrated(showView(TvBroadcastInfoView.weather(context,rain,weather,demo),duration,0,finished),phrase,TvNarration.weatherSummary(weather,demo,phrase));
 }
 boolean showRain(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished){String phrase=TvNarration.category("Chuva.",demo,false);return narrated(showView(TvBroadcastInfoView.rain(context,rain,weather,demo),duration,0,finished),phrase,TvNarration.rainSummary(rain,demo,phrase));}
 boolean showBrent(BrentQuote quote,DollarQuote dollar,boolean demo,long duration,Runnable finished){
  String phrase=TvNarration.category("Cotações.",demo,false);return narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,demo),duration,0,finished),phrase,TvNarration.marketSummary(quote,dollar,demo,phrase));
 }
 boolean showMarket(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo,long duration,Runnable finished){String phrase=quote!=null||dollar!=null?TvNarration.category("Cotações.",demo,false):"";return narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,bs,ds,demo),duration,0,finished),phrase,TvNarration.marketSummary(quote,dollar,demo,phrase));}
 /** On-demand Alexa Brent opens the SAME hourly strip immediately, never a second corner window. */
 boolean showMarketPending(long duration,Runnable finished){
  return showView(TvBroadcastInfoView.marketPending(context),duration,0,finished);
 }
 /** Generic voice responses also use the broadcast lower-third instead of VoiceStatusOverlay. */
 boolean showDailyWeather(String title,String detail,long duration,Runnable finished){
  return narrated(showView(TvBroadcastInfoView.dailyWeather(context,title,detail),duration,0,finished),"Previsão do tempo.",TvNarration.forecastSummary(title,detail,"Previsão do tempo."));
 }
 boolean showVoiceStatus(String title,String detail,long duration,Runnable finished){
  return showView(TvBroadcastInfoView.voiceStatus(context,title,detail),duration,0,finished);
 }
 private WeatherSatelliteClient.Frame ownedCivilRadar;
 boolean showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  boolean shown=showView(TvBroadcastInfoView.civilAlert(context,notice,false,false,radar),duration,0,finished);
  if(shown)ownedCivilRadar=radar;
  String phrase=TvNarration.civil(notice,false,false);return narrated(shown,phrase,TvNarration.civilSummary(notice,false,phrase));
 }
 private void releaseCivilRadar(){
  if(ownedCivilRadar!=null){ownedCivilRadar.close();ownedCivilRadar=null;}
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  return showCivilAlert(notice,duration,finished,false);
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean demo){
  String phrase=TvNarration.civil(notice,demo,false);return narrated(showView(TvBroadcastInfoView.civilAlert(context,notice,demo),duration,0,finished),phrase,TvNarration.civilSummary(notice,demo,phrase));
 }
 boolean showCivilPhone(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated,String sender){
  String phrase=TvNarration.civil(notice,simulated,false);return narrated(showView(TvBroadcastInfoView.civilPhone(context,notice,simulated,sender),duration,0,finished,!simulated),phrase,TvNarration.civilSummary(notice,simulated,phrase));
 }
 boolean showCivilPhone(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated){
  return showCivilPhone(notice,duration,finished,simulated,"Celular sem identificação");
 }
 boolean showCivilReplay(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  String phrase=TvNarration.civil(notice,false,true);return narrated(showView(TvBroadcastInfoView.civilAlert(context,notice,false,true),duration,0,finished),phrase,TvNarration.civilSummary(notice,false,phrase));
 }
 boolean showCivilPhoneReplay(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  String phrase=TvNarration.civil(notice,false,true);return narrated(showView(TvBroadcastInfoView.civilPhoneReplay(context,notice),duration,0,finished),phrase,TvNarration.civilSummary(notice,false,phrase));
 }
 boolean showSatellite(WeatherSatelliteClient.Frame frame,String status,long duration,Runnable finished){
  return showView(TvBroadcastInfoView.satellite(context,frame,status),duration,0,finished);
 }
 boolean showHailForecast(NationalStormClient.Risk risk,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  String phrase=TvNarration.category("Possibilidade de granizo.",false,false);return narrated(showView(TvBroadcastInfoView.hailForecast(context,risk,state,scope,radar),duration,0,finished),phrase,TvNarration.stormPointSummary(context,"frag_civil_granizo",state,risk.lat,risk.lon,phrase));
 }
 boolean showPotentialForecast(NationalStormClient.Potential point,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  String phrase=TvNarration.category("Storm Tracker.",false,false);return narrated(showView(TvBroadcastInfoView.potentialForecast(context,point,state,scope,radar),duration,0,finished),phrase,TvNarration.stormPointSummary(context,"frag_potencial_severo",state,point.lat,point.lon,phrase));
 }
 boolean showStormObservation(WeatherSatelliteClient.Frame frame,NationalStormClient.Potential potential,long duration,Runnable finished){
  TvBroadcastInfoView view=TvBroadcastInfoView.satellite(context,frame,"");
  view.showPotential(potential);
  String phrase=TvNarration.category("Storm Tracker.",false,false);return narrated(showView(view,duration,0,finished),phrase,frame!=null&&frame.storm!=null?TvNarration.stormTrackSummary(context,frame.storm,phrase):TvNarration.stormSummary("frag_nucleo_tempestade",null,phrase));
 }
 boolean showWeatherObservation(NationalStormClient.Observation point,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,NationalStormClient.Potential potential,long duration,Runnable finished){
  TvBroadcastInfoView view=TvBroadcastInfoView.weatherObservation(context,point,scope,radar);
  view.showPotential(potential);
  String phrase=TvNarration.category("Storm Tracker.",false,false);return narrated(showView(view,duration,0,finished),phrase,TvNarration.observationSummary(context,point,phrase));
 }
 boolean showEffectsDemo(TvEffectsController.EffectsCategory category){return showView(TvEffectsDemo.create(context,category),TvEffectsDemo.duration(category),category==TvEffectsController.EffectsCategory.SUMMARY?2:0,null);}
 boolean applyCinemaMode(){stopCivilScreen();if(current==null||cinemaAllowed)return false;hide();return true;}
 View activeView(){return current;}
 boolean mapOnly(){return mapOnly;}
 void clearMapOnly(){if(mapOnly)hide();}
 private boolean showSeismic(View row,Alert a,long duration,boolean allowedInCinema){
  long tail=!CinemaMode.enabled(context)&&android.animation.ValueAnimator.areAnimatorsEnabled()&&!Prefs.get(context).getBoolean("themeTop",false)&&insetDp(context)>0?SeismicInsetModel.tail(a):0;
  TvEffectsController policy=row instanceof NewsBannerView?((NewsBannerView)row).effects:((BrazilNationalBannerView)row).effects;
  if(!policy.animated())tail=0;
  if(row instanceof NewsBannerView)((NewsBannerView)row).configureSeismic(duration,tail);
  else ((BrazilNationalBannerView)row).configureSeismic(duration,tail);
  boolean shown=showView(row,duration,0,null,allowedInCinema);
  if(shown)seismicTail=tail;
  return shown;
 }
 private boolean narrated(boolean shown,String text){return narrated(shown,text,null);}
 private boolean narrated(boolean shown,String text,java.util.List<String> summary){if(shown){narration=text;narrationSummary=summary==null?java.util.Collections.emptyList():summary;}return shown;}
 private boolean showView(View row,long duration,int summaryCount,Runnable finished){
  return showView(row,duration,summaryCount,finished,false);
 }
 private boolean showView(View row,long duration,int summaryCount,Runnable finished,boolean allowedInCinema){
  if(CinemaMode.enabled(context)&&!allowedInCinema)return false;
  cinemaAllowed=allowedInCinema;
  narration="";narrationSummary=java.util.Collections.emptyList();
  stopCivilScreen();clearMapOnly();seismicTail=0;
  if(!Settings.canDrawOverlays(context))return false;main.removeCallbacks(dismiss);clearStarter();clearWipe();clearExit();onFinished=null;
  boolean animated=android.animation.ValueAnimator.areAnimatorsEnabled();
  slotAnimated=animated;
  activeEffects=row instanceof NewsBannerView?((NewsBannerView)row).effects:row instanceof BrazilNationalBannerView?((BrazilNationalBannerView)row).effects:((TvBroadcastInfoView)row).effects;
  if(row instanceof TvBroadcastInfoView&&current instanceof BannerRevealLayout){
   View previous=((BannerRevealLayout)current).getChildAt(0);
   if(previous instanceof TvBroadcastInfoView)((TvBroadcastInfoView)row).comparePrevious((TvBroadcastInfoView)previous);
  }
  // Upgrade the old saved 92% theme default to a 96% newsroom strip on existing installations.
  // Preserve explicitly configured non-default widths.
  int requestedWidth=Prefs.get(context).getInt("themeWidthPercent",96);
  int bannerWidthPercent=requestedWidth==92?96:requestedWidth;
  int contentHeight=row instanceof BrazilNationalBannerView?(int)BrazilNationalBannerView.HEIGHT+((BrazilNationalBannerView)row).mapSpace:126+(row instanceof TvBroadcastInfoView?((TvBroadcastInfoView)row).mapSpace:insetDp(context));
  WindowManager wm=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);WindowManager.LayoutParams p=new WindowManager.LayoutParams(context.getResources().getDisplayMetrics().widthPixels*bannerWidthPercent/100,dp(contentHeight)+2*dp(TRAVEL_DP),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);p.gravity=(Prefs.get(context).getBoolean("themeTop",false)?Gravity.TOP:Gravity.BOTTOM)|Gravity.CENTER_HORIZONTAL;p.y=dp(32)-dp(TRAVEL_DP);
  try{
   // The atmosphere is its own full-screen transparent window, added FIRST so
   // the alert strip paints ABOVE it. It is opt-in through existing effects mode.
   showCivilScreenBehind(row,wm);
   BannerRevealLayout host;if(current instanceof BannerRevealLayout){host=(BannerRevealLayout)current;host.reveal(activeEffects.animated()?0:1);host.removeAllViews();host.addView(row,new FrameLayout.LayoutParams(-1,-1));wm.updateViewLayout(host,p);}
   else{host=new BannerRevealLayout(context);host.setPadding(0,dp(TRAVEL_DP),0,dp(TRAVEL_DP));host.setClipToPadding(false);host.reveal(activeEffects.animated()?0:1);host.addView(row,new FrameLayout.LayoutParams(-1,-1));wm.addView(host,p);current=host;}
   releaseCivilRadar();
   host.configure(activeEffects,summaryCount>0?BannerTimeline.summaryContentDuration(summaryCount,animated):duration);onFinished=finished;awaiting=row;
   starter=new ViewTreeObserver.OnPreDrawListener(){public boolean onPreDraw(){
    clearStarter();if(current!=host||host.getChildAt(0)!=row)return true;
    // Anchor both drawing and dismissal to the first visible frame, not construction/font loading.
    long presentationStart=android.os.SystemClock.uptimeMillis();
    host.startPresentation(presentationStart);
    long summaryLead=summaryCount>0?host.openingLead():0;
    if(row instanceof NewsBannerView)((NewsBannerView)row).startPresentation(presentationStart+summaryLead,animated);
    else if(row instanceof TvBroadcastInfoView)((TvBroadcastInfoView)row).startPresentation(presentationStart,animated);
    else if(row instanceof BrazilNationalBannerView)((BrazilNationalBannerView)row).startPresentation(presentationStart,animated);
    if(activeEffects.animated())animateWipe(host,0,1);
    TvNarration.announce(context,Banner.this,narration,false,narrationSummary);narration="";narrationSummary=java.util.Collections.emptyList();
    long delay=summaryCount>0?summaryLead+BannerTimeline.summaryContentDuration(summaryCount,animated)+(animated?BannerTimeline.WIPE_MS:0):seismicTail>0?duration:Math.max(0,duration-(animated?(activeEffects.animated()?EXIT_MS:BannerTimeline.WIPE_MS):0));
    main.postDelayed(dismiss,delay);return true;
   }};row.getViewTreeObserver().addOnPreDrawListener(starter);return true;
  }catch(RuntimeException e){hide();Prefs.status(context,"Não foi possível exibir sobre outro aplicativo. Confira a permissão.");return false;}
 }
 private void animateWipe(BannerRevealLayout host,float from,float to){clearWipe();wipe=android.animation.ValueAnimator.ofFloat(from,to);wipe.setDuration(to==0?EXIT_MS:activeEffects.entranceMs());wipe.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());wipe.addUpdateListener(a->{if(current==host)host.reveal((float)a.getAnimatedValue());});wipe.start();}
 private void clearWipe(){if(wipe!=null){wipe.cancel();wipe.removeAllUpdateListeners();wipe=null;}}
 private void clearStarter(){if(awaiting!=null&&starter!=null&&awaiting.getViewTreeObserver().isAlive())awaiting.getViewTreeObserver().removeOnPreDrawListener(starter);awaiting=null;starter=null;}
 private void clearExit(){if(exitDeadline!=null)main.removeCallbacks(exitDeadline);exitDeadline=null;}
 private void finish(View host,View row){if(current!=host||((FrameLayout)host).getChildAt(0)!=row)return;Runnable callback=onFinished;hide();if(callback!=null)callback.run();}
 private void dismiss(){
  if(!(current instanceof BannerRevealLayout))return;BannerRevealLayout host=(BannerRevealLayout)current;View row=host.getChildAt(0);if(row==null){hide();return;}
  if(seismicTail>0&&!mapOnly){
   boolean entered=row instanceof NewsBannerView?((NewsBannerView)row).enterSeismicMapOnly():row instanceof BrazilNationalBannerView&&((BrazilNationalBannerView)row).enterSeismicMapOnly();
   if(entered){
    mapOnly=true;clearWipe();clearExit();host.reveal(1);
    exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,seismicTail);return;
   }
  }
  if(activeEffects==null||!activeEffects.animated()){
   if(slotAnimated){clearExit();exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,BannerTimeline.WIPE_MS);}else finish(host,row);return;
  }
  host.exiting();
  clearExit();exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,EXIT_MS);animateWipe(host,1,0);
 }
 /** Ambient layer stops independently of the alert's reading time. */
 private void showCivilScreenBehind(View row,WindowManager wm){
  if(CinemaMode.enabled(context)||!(row instanceof TvBroadcastInfoView)||!CivilScreenEffect.eligible(context))return;
  TvBroadcastInfoView civil=(TvBroadcastInfoView)row;
  if(civil.effects.category!=TvEffectsController.EffectsCategory.CIVIL||civil.civilIsReplay())return;
  CivilScreenEffect effect=new CivilScreenEffect(context,civil.civilIsExtreme(),civil.civilIsSimulation());
  WindowManager.LayoutParams full=new WindowManager.LayoutParams(
   -1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
   WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
  full.gravity=Gravity.TOP|Gravity.LEFT;
  try{
   wm.addView(effect,full);
   civilScreen=effect;
   main.postDelayed(clearCivilScreen,effect.duration()+130L);
  }catch(RuntimeException denied){
   // A decorative failure must never block the original official banner.
   effect.stop();
  }
 }
 private void stopCivilScreen(){
  main.removeCallbacks(clearCivilScreen);
  if(civilScreen==null)return;
  CivilScreenEffect effect=civilScreen;civilScreen=null;
  effect.stop();
  try{((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).removeView(effect);}
  catch(RuntimeException ignored){}
 }
 void hide(){TvNarration.cancel(this);narration="";narrationSummary=java.util.Collections.emptyList();mapOnly=false;seismicTail=0;stopCivilScreen();if(activeEffects!=null)activeEffects.stop();main.removeCallbacks(dismiss);clearStarter();clearWipe();clearExit();onFinished=null;if(current!=null){try{((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).removeView(current);}catch(RuntimeException ignored){}current=null;}releaseCivilRadar();}
}

