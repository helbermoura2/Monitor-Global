package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Solid, accessible weather/rain card. Icons are local paths, not remote images. */
final class WeatherCardView extends LinearLayout {
 static final int BODY=TvCardStyle.BODY,FOOT=TvCardStyle.FOOT,CYAN=TvCardStyle.CYAN,MUTED=TvCardStyle.MUTED;
 private final Typeface brand;private TextView ai;private LinearLayout aiHost;private WeatherForecast.Summary aiWeather;private RainForecast.Summary aiRain;
 WeatherCardView(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,boolean preview){
  super(c);setOrientation(VERTICAL);brand=TvCardStyle.brand(c);setBackground(shape(BODY,true));
  boolean rainFocus=weather==null&&rain!=null&&!rain.state.equals("dry");
  String topic=rainFocus?(rain.title.startsWith("Neve")?"NEVE":"CHUVA"):"TEMPO";
  LinearLayout header=section(CYAN,10,5);line(header,topic+" · LIBERDADE, SP"+(demo?" · TESTE FICTÍCIO":""),15,BODY,brand,2);
  LinearLayout body=section(BODY,12,10);
  if(preview){line(body,"CHUVA · PRÉVIA VISUAL FICTÍCIA",15,CYAN,brand,2);line(body,WeatherPreviewOptions.STYLES[WeatherPreviewOptions.style(c)]+" · "+WeatherPreviewOptions.LEVELS[WeatherPreviewOptions.level(c)],13,MUTED,brand,2);}
  if(rainFocus)rainBody(body,rain,weather);else if(weather!=null)weatherBody(body,weather,rain);else if(rain!=null){hero(body,Icon.CLOUD,rain.title,25,"");line(body,rain.amountText,16,Color.WHITE,brand,2);}else line(body,"Meteorologia indisponível",23,Color.WHITE,brand,2);
  LinearLayout footer=new LinearLayout(c);footer.setOrientation(VERTICAL);footer.setPadding(dp(12),dp(7),dp(12),dp(8));footer.setBackground(shape(FOOT,true));addView(footer,new LayoutParams(-1,-2));
  if(!demo&&weather!=null){aiWeather=weather;aiRain=rain;ai=text("",13,CYAN,brand,6);aiHost=footer;refreshBriefing();}
  if(demo)line(footer,"DEMONSTRAÇÃO LOCAL · DADOS FICTÍCIOS",12,CYAN,brand,2);
  if(weather!=null)line(footer,weather.timing,11,MUTED,Typeface.DEFAULT,2);
  line(footer,"Rainbow Weather"+(rain==null?" · previsão horária":" · chuva consultada "+WeatherForecast.time(rain.at)),12,MUTED,brand,2);
  line(footer,demo?"Demonstração · não informa o tempo atual":"Estimativa para um ponto da Liberdade · sujeita a mudanças",11,MUTED,Typeface.DEFAULT,2);
 }
 void refreshBriefing(){
  if(ai==null)return;
  String value=WeatherBriefingClient.text(getContext(),"hourly",aiWeather,aiRain);
  String next30=WeatherBriefingClient.outlookText(getContext(),aiRain);
  if(value.isEmpty()&&next30.isEmpty()){if(ai.getParent()!=null)aiHost.removeView(ai);return;}
  ai.setText((next30.isEmpty()?"":"PROJEÇÃO 30 MIN · "+next30)+(value.isEmpty()?"":(next30.isEmpty()?"":"\n")+"RESUMO COM IA · "+value));
  if(ai.getParent()==null)aiHost.addView(ai,0,new LayoutParams(-1,-2));
 }
 private void weatherBody(LinearLayout body,WeatherForecast.Summary w,RainForecast.Summary rain){
  boolean components=!w.temperatureValue.equals("—");
  if(components){
   LinearLayout hero=new LinearLayout(getContext());hero.setGravity(Gravity.CENTER_VERTICAL);body.addView(hero,new LayoutParams(-1,-2));
   TextView temperature=text(w.temperatureValue,36,Color.WHITE,brand,2);LayoutParams value=new LayoutParams(0,-2,1.05f);value.setMarginEnd(dp(8));hero.addView(temperature,value);
   Icon icon=new Icon(getContext(),conditionIcon(w.conditionKey));LayoutParams glyph=new LayoutParams(dp(38),dp(38));glyph.setMarginEnd(dp(8));hero.addView(icon,glyph);
   LinearLayout conditions=new LinearLayout(getContext());conditions.setOrientation(VERTICAL);hero.addView(conditions,new LayoutParams(0,-2,1.35f));line(conditions,WeatherForecast.sky(w,System.currentTimeMillis()),20,Color.WHITE,brand,3);line(conditions,"Sensação "+w.feelsValue,15,MUTED,brand,2);
   LinearLayout metrics=metrics(body);metric(metrics,Icon.DROP,w.humidityValue,"Umidade");metric(metrics,Icon.WIND,w.windValue,"Vento");metric(metrics,Icon.GUST,w.gustValue,"Rajadas");
  }else{
   hero(body,conditionIcon(w.conditionKey),w.temperature,25,w.condition);
   line(body,w.humidity,16,Color.WHITE,brand,2);line(body,w.wind,16,Color.WHITE,brand,2);
  }
  line(body,rain==null?"Chuva por minuto: indisponível":rain.title,14,MUTED,brand,2);
  if(rain!=null)line(body,rain.amountText,13,MUTED,brand,2);
 }
 private void rainBody(LinearLayout body,RainForecast.Summary r,WeatherForecast.Summary w){
  hero(body,r.title.startsWith("Neve")?Icon.SNOW:Icon.RAIN,r.title,27,r.forecastLevel.isEmpty()?"":r.forecastLevel+" · previsão por minuto");
  if(w!=null&&w.stormForecast&&r.rain)line(body,"Tempestade prevista pela fonte horária",14,CYAN,brand,2);
  LinearLayout row=metrics(body);metric(row,Icon.DROP,RainForecast.number(r.amount)+" mm","Acumulado previsto · próximos 60 min");metric(row,Icon.HOURGLASS,r.durationMinutes>0?"~"+r.durationMinutes+" min":"—",r.durationLabel);metric(row,Icon.RAIN,Double.isFinite(r.forecastRate)?RainForecast.number(r.forecastRate)+" mm/h":"—",r.state.equals("soon")?"Intensidade no início previsto":"Intensidade estimada agora");
  if(!Double.isFinite(r.forecastRate))line(body,"Intensidade ainda indisponível",12,MUTED,brand,2);
  detail(body,Icon.CLOCK,r.stopText,14);
  if(w!=null){line(body,w.temperature+" · "+w.humidity,13,MUTED,brand,2);line(body,w.condition+" · "+w.wind,13,MUTED,brand,3);}
 }
 private void hero(LinearLayout body,int kind,String title,int size,String subtitle){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);body.addView(row,new LayoutParams(-1,-2));Icon icon=new Icon(getContext(),kind);LayoutParams glyph=new LayoutParams(dp(42),dp(42));glyph.setMarginEnd(dp(10));row.addView(icon,glyph);LinearLayout words=new LinearLayout(getContext());words.setOrientation(VERTICAL);row.addView(words,new LayoutParams(0,-2,1));line(words,title,size,Color.WHITE,brand,3);if(!subtitle.isEmpty())line(words,subtitle,14,MUTED,brand,2);}
 private void detail(LinearLayout body,int kind,String value,int size){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);LayoutParams rp=new LayoutParams(-1,-2);rp.topMargin=dp(8);body.addView(row,rp);LayoutParams glyph=new LayoutParams(dp(20),dp(20));glyph.setMarginEnd(dp(7));row.addView(new Icon(getContext(),kind),glyph);row.addView(text(value,size,MUTED,brand,3),new LayoutParams(0,-2,1));}
 private LinearLayout metrics(LinearLayout body){LinearLayout row=new LinearLayout(getContext());row.setBaselineAligned(false);LayoutParams rp=new LayoutParams(-1,-2);rp.topMargin=dp(11);rp.bottomMargin=dp(3);body.addView(row,rp);return row;}
 private void metric(LinearLayout row,int kind,String value,String label){LinearLayout cell=new LinearLayout(getContext());cell.setOrientation(VERTICAL);cell.setPadding(0,0,dp(6),0);row.addView(cell,new LayoutParams(0,-2,1));LinearLayout top=new LinearLayout(getContext());top.setGravity(Gravity.CENTER_VERTICAL);cell.addView(top,new LayoutParams(-1,-2));LayoutParams glyph=new LayoutParams(dp(18),dp(18));glyph.setMarginEnd(dp(5));top.addView(new Icon(getContext(),kind),glyph);top.addView(text(value,20,Color.WHITE,brand,2),new LayoutParams(0,-2,1));line(cell,label,12,MUTED,brand,3);}
 private LinearLayout section(int color,int horizontal,int vertical){LinearLayout v=new LinearLayout(getContext());v.setOrientation(VERTICAL);v.setPadding(dp(horizontal),dp(vertical),dp(horizontal),dp(vertical));v.setBackgroundColor(color);addView(v,new LayoutParams(-1,-2));return v;}
 private GradientDrawable shape(int color,boolean bottom){GradientDrawable d=new GradientDrawable();d.setColor(color);float r=dp(8);d.setCornerRadii(new float[]{0,0,0,0,bottom?r:0,bottom?r:0,bottom?r:0,bottom?r:0});return d;}
 private TextView text(String value,int size,int color,Typeface font,int lines){TextView t=new TextView(getContext());t.setText(value);t.setTextColor(color);t.setTextSize(size);t.setTypeface(font);t.setIncludeFontPadding(false);t.setMaxLines(lines);return t;}
 private void line(LinearLayout parent,String value,int size,int color,Typeface font,int lines){TextView t=text(value,size,color,font,lines);LayoutParams p=new LayoutParams(-1,-2);p.topMargin=dp(2);parent.addView(t,p);}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 static int conditionIcon(String key){return BroadcastIcons.conditionIcon(key);}
 static int conditionIcon(String key,long at){return BroadcastIcons.conditionIcon(key,at);}
 /** Same glyphs as the core strip; drawing lives in BroadcastIcons. */
 static final class Icon extends BroadcastIcons.Icon {
  Icon(Context c,int kind){super(c,kind);}
 }
}
