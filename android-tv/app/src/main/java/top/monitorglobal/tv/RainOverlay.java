package top.monitorglobal.tv;

import android.content.Context;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import android.graphics.PixelFormat;
import android.provider.Settings;
import java.util.function.BooleanSupplier;

/** Silent weather/rain newsroom banner. The forecast and hour slots belong to
 * RainMonitor; only the old bottom-right card presentation is replaced.
 */
final class RainOverlay {
 static final long DURATION=12000L,WEATHER_DURATION=15000L;
 private final Context context;
 private final Banner banner;
 private View current;
 // Sem efeito de tela toda em evento de chuva/temperatura (Helber,
 // 2026-12-16): a animacao fica contida na lateral do L (frame
 // radar/satelite) e, no fallback overlay, no inset da tarja. A
 // janela fullscreen de sprites so existe no preview de estilo
 // (stormPreview, tela de escolha do Helber), nunca em evento real
 // nem no redirect.
 private PreviewRain previewRain;
 private FrameLayout effectHost;
 RainOverlay(Context c){context=c;banner=new Banner(c);banner.setGateStartedListener(()->current=banner.activeView());}
 boolean showing(){return current!=null||banner.mosaicoActive();}
 void satelliteSource(java.util.function.Supplier<WeatherSatelliteClient.Frame> source,java.util.function.BooleanSupplier loading){if(current instanceof ViewGroup){ViewGroup group=(ViewGroup)current;for(int i=0;i<group.getChildCount();i++)if(group.getChildAt(i) instanceof TvBroadcastInfoView)((TvBroadcastInfoView)group.getChildAt(i)).satelliteSource(()->ArgosMapFrames.from(source.get()),loading);}}
 void refreshBriefing(){
  if(current instanceof ViewGroup){
   ViewGroup group=(ViewGroup)current;
   for(int i=0;i<group.getChildCount();i++){
    View child=group.getChildAt(i);
    if(child instanceof TvBroadcastInfoView)((TvBroadcastInfoView)child).refreshBriefing();
   }
  }
 }
 boolean show(RainForecast.Summary rain,boolean effect,boolean demo){return show(rain,effect,demo,null);}
 boolean show(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather){return show(rain,effect,demo,weather,false);}
 boolean show(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,boolean stormPreview){
  return show(rain,effect,demo,weather,stormPreview,null);
 }
 boolean show(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,boolean stormPreview,Runnable onCompleted){
  return show(rain,effect,demo,weather,stormPreview,onCompleted,null);
 }
 boolean show(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,boolean stormPreview,
              Runnable onCompleted,BooleanSupplier satelliteReady){
  return showCard(rain,weather,effect,demo,stormPreview,onCompleted,satelliteReady,true,null,null,null);
 }
 /** Boletim de temperatura com o supplier vivo do frame: no L o
  *  frame vai contido na lateral; no overlay, no inset da tarja. */
 boolean showWeatherCard(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,
                         java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                         BooleanSupplier frameLoading,Runnable onCompleted){
  return showWeatherCard(rain,effect,demo,weather,frameSupplier,frameLoading,onCompleted,null);
 }
 boolean showWeatherCard(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,
                         java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                         BooleanSupplier frameLoading,Runnable onCompleted,Runnable onDisplayed){
  return showCard(rain,weather,effect,demo,false,onCompleted,null,true,
   frameSupplier,frameLoading,onDisplayed);
 }
 /** Alarme de chuva da Liberdade: mesma tarja oficial de chuva
  *  (12 s), fila serial do Banner com coalesce proprio, mapa
  *  lateral pelo supplier vivo. Sem efeito de tela toda. */
 boolean showRainAlarm(RainForecast.Summary rain,WeatherForecast.Summary weather,
                       java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                       BooleanSupplier frameLoading){
  long duration=Math.min(DURATION,rain.expiresAt-System.currentTimeMillis()-500);
  if(duration<=0)return false;
  Runnable finished=()->{current=null;stopEffect();};
  boolean shown=banner.showRainAlarm(rain,weather,duration,finished,frameSupplier,frameLoading);
  if(!shown)return false;
  current=banner.activeView();return true;
 }
 /** Estado CGE: tarja oficial em L, 15 s, mapa lateral pelo supplier. */
 boolean showCgeState(String title,String detail,String narration,
                      String cgeJson,
                      java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                      BooleanSupplier frameLoading){
  Runnable finished=()->{current=null;stopEffect();};
  boolean shown=banner.showCgeState(title,detail,narration,cgeJson,
   CgeStateMonitor.DURATION,finished,frameSupplier,frameLoading);
  if(!shown)return false;
  current=banner.activeView();return true;
 }
 boolean showRain(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,boolean stormPreview,Runnable onCompleted){
  return showRain(rain,effect,demo,weather,stormPreview,onCompleted,null,null);
 }
 /** Chuva com o supplier vivo do frame: overlay e Mosaico leem o mesmo. */
 boolean showRain(RainForecast.Summary rain,boolean effect,boolean demo,WeatherForecast.Summary weather,boolean stormPreview,Runnable onCompleted,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  BooleanSupplier frameLoading){
  return showCard(rain,weather,effect,demo,stormPreview,onCompleted,null,false,
   frameSupplier,frameLoading,null);
 }
 private boolean showCard(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean effect,boolean demo,
                          boolean stormPreview,Runnable onCompleted,BooleanSupplier satelliteReady,boolean hourlyCard,
                          java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                          BooleanSupplier frameLoading,Runnable onDisplayed){
  // Fila serial: nao esconde apresentacao ativa/pendente; o
  // Banner enfileira/coalesce esta categoria.
  long expiry=!hourlyCard?(rain==null?0:rain.expiresAt):weather==null?(rain==null?0:rain.expiresAt):rain==null?weather.expiresAt:Math.min(weather.expiresAt,rain.expiresAt);
  long max=hourlyCard&&weather!=null?WEATHER_DURATION:DURATION;
  long duration=demo?max:Math.min(max,expiry-System.currentTimeMillis()-500);
  if(duration<=0)return false;
  // Preview de estilo de chuva: unico caminho com efeito de tela
  // toda, e so porque a tela e a escolha do estilo. Evento real
  // (redirect L ou fallback overlay) nunca abre esta janela.
  if(effect&&stormPreview&&RainVisualPolicy.decorativeAllowed(rain,demo,System.currentTimeMillis())&&TvEffectsPrefs.selected(context)==TvEffectsController.EffectsMode.FULL&&TvEffectsPrefs.enabled(context)){
   previewRain=new PreviewRain(context,WeatherPreviewOptions.style(context),
    WeatherPreviewOptions.level(context),0f);
   effectHost=new FrameLayout(context);
   effectHost.addView(previewRain,new FrameLayout.LayoutParams(-1,-1));
   WindowManager.LayoutParams screen=new WindowManager.LayoutParams(-1,-1,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
    PixelFormat.TRANSLUCENT);
   screen.gravity=Gravity.TOP|Gravity.LEFT;
   try{context.getSystemService(WindowManager.class).addView(effectHost,screen);}
   catch(RuntimeException error){stopEffect();}
  }
  Runnable finished=()->{
   current=null;stopEffect();
   if(satelliteReady!=null)satelliteReady.getAsBoolean();
   if(onCompleted!=null)onCompleted.run();
  };
  // Som do boletim/chuva sai dentro do redirect do Banner (regra
  // atual, uma vez so); aqui nao toca de novo.
  boolean shown=hourlyCard?banner.showWeather(rain,weather,demo,duration,finished,frameSupplier,frameLoading,onDisplayed):banner.showRain(rain,weather,demo,duration,finished,frameSupplier,frameLoading);
  if(!shown){stopEffect();return false;}
  current=banner.activeView();return true;
 }
 private void stopEffect(){
  if(previewRain!=null){previewRain.stop();previewRain=null;}
  if(effectHost!=null){
   try{context.getSystemService(WindowManager.class).removeView(effectHost);}
   catch(RuntimeException ignored){}
   effectHost=null;
  }
 }
 void hide(){
  // Cancelamento explicito do dono: retira so chuva/temperatura
  // desta instancia da fila; aviso de outro produtor nao e tocado.
  banner.hide();current=null;stopEffect();
 }
}

