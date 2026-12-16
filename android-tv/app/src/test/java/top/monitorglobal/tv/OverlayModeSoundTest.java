package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/** Som do alerta x toggle de tarjas da Fase 2. */
public class OverlayModeSoundTest {
 @Test public void enabledPlaysImmediately(){
  assertEquals(OverlayMode.Sound.NOW,OverlayMode.sound(true,false));
  assertEquals(OverlayMode.Sound.NOW,OverlayMode.sound(true,true));
 }
 @Test public void criticalPlaysImmediatelyEvenWhenSuppressed(){
  // Tsunami warning, Defesa Civil EXTREMO e Breaking M6+ nunca esperam ack.
  assertEquals(OverlayMode.Sound.NOW,OverlayMode.sound(false,true));
 }
 @Test public void suppressedNonCriticalWaitsForDisplayConfirmation(){
  // Desligado e nao critico: so toca com ack do Mosaico ou overlay;
  // tarja suprimida = silencio.
  assertEquals(OverlayMode.Sound.ON_DISPLAY,OverlayMode.sound(false,false));
 }
}
