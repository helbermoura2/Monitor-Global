package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Short confirmation over the current TV app, with no control or sound. */
final class CinemaStatusPopup {
 static final long DURATION_MS=3000;
 private final Context context;
 private final WindowManager windows;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Runnable dismiss=this::hide;
 private TextView current;

 CinemaStatusPopup(Context context){
  this.context=context;
  windows=context.getSystemService(WindowManager.class);
 }

 static String message(boolean enabled){
  return enabled?"Modo Cinema ativado":"Modo Cinema desativado";
 }

 boolean show(boolean enabled){
  hide();
  if(windows==null||!Settings.canDrawOverlays(context))return false;
  TextView label=new TextView(context);
  label.setText(message(enabled));
  label.setTextSize(22);
  label.setTypeface(TvCardStyle.brand(context));
  label.setTextColor(TvCardStyle.WHITE);
  label.setGravity(Gravity.CENTER);
  label.setPadding(dp(20),dp(10),dp(20),dp(10));
  GradientDrawable background=new GradientDrawable();
  background.setColor(TvCardStyle.BODY);
  background.setCornerRadius(dp(10));
  background.setStroke(dp(1),enabled?TvCardStyle.CYAN:TvCardStyle.MUTED);
  label.setBackground(background);

  WindowManager.LayoutParams params=new WindowManager.LayoutParams(
   WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
   WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
   WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
   PixelFormat.TRANSLUCENT);
  params.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
  params.y=dp(36);
  try{
   windows.addView(label,params);
  }catch(RuntimeException rejected){
   return false;
  }
  current=label;
  main.postDelayed(dismiss,DURATION_MS);
  return true;
 }

 void hide(){
  main.removeCallbacks(dismiss);
  if(current==null)return;
  try{windows.removeViewImmediate(current);}catch(IllegalArgumentException alreadyRemoved){}
  current=null;
 }

 private int dp(int value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
}
