package top.monitorglobal.tv;
import android.content.Context;
import android.view.View;

/** Full-width newsroom lower-third, silent and touch-through, shared with weather.
 * Brent market hours and 12-second display are still controlled by BrentMonitor.
 * Fila serial: nao esconde apresentacao ativa/pendente; o Banner
 * enfileira/coalesce a categoria market (1 pendente refrescado).
 */
final class BrentOverlay {
 private final Banner banner;private View current;
 BrentOverlay(Context c){banner=new Banner(c);banner.setGateStartedListener(()->current=banner.activeView());}
 boolean showing(){return current!=null||banner.mosaicoActive();}
 boolean show(BrentQuote quote,boolean demo){return show(quote,null,demo);}
 boolean show(BrentQuote quote,DollarQuote dollar,boolean demo){
  if(quote==null)return false;
  if(!banner.showBrent(quote,dollar,demo,BrentQuote.DISPLAY,()->{current=null;}))return false;
  current=banner.activeView();return true;
 }
 boolean showMarket(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo){
  return showMarket(quote,dollar,bs,ds,demo,null);
 }
 boolean showMarket(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo,Runnable onFinished){
  if(quote==null&&(bs==null||!bs.closed()))return false;
  if(!banner.showMarket(quote,dollar,bs,ds,demo,BrentQuote.DISPLAY,
      ()->{current=null;if(onFinished!=null)onFinished.run();}))return false;
  current=banner.activeView();return true;
 }
 /** Same official strip shown while the live source is being consulted.
  * Only manual/voice calls use this longer pending state; hourly timing is unchanged.
  * O resultado da mesma consulta encerra so este placeholder. */
 boolean showPending(){
  if(!banner.showMarketPending(65000L,()->{current=null;}))return false;
  current=banner.activeView();return true;
 }
 boolean showUnavailable(DollarQuote dollar,MarketState brentState,MarketState dollarState){
  return showUnavailable(dollar,brentState,dollarState,null);
 }
 boolean showUnavailable(DollarQuote dollar,MarketState brentState,MarketState dollarState,Runnable onFinished){
  if(!banner.showMarket(null,dollar,brentState==null?MarketState.unknown():brentState,
      dollarState==null?MarketState.unknown():dollarState,false,BrentQuote.DISPLAY,
      ()->{current=null;if(onFinished!=null)onFinished.run();}))return false;
  current=banner.activeView();return true;
 }
 void hide(){banner.hide();current=null;/* cancela so o mercado proprio */}
}
