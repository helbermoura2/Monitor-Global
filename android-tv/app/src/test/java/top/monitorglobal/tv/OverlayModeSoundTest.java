package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/** Som do alerta x toggle de tarjas (defesa 1.0.269). */
public class OverlayModeSoundTest {
 @Test public void criticalPlaysImmediatelyAtDisplayAttempt(){
  // Tsunami warning/threat, Defesa Civil SEVERO/EXTREMO cell/CAP
  // e Breaking M6+: som uma vez ja na tentativa, sem esperar ack,
  // com o toggle ligado ou desligado.
  assertEquals(OverlayMode.Sound.NOW,OverlayMode.sound(true,true));
  assertEquals(OverlayMode.Sound.NOW,OverlayMode.sound(false,true));
 }
 @Test public void nonCriticalWaitsForDisplayConfirmation(){
  // Nao critico: som (e narracao) so na exibicao confirmada --
  // ACK_SHOWING ou overlay assumindo -- mesmo com o toggle
  // ligado. Toggle desligado e sem Mosaico: suprime visual e som
  // juntos, sem marcar exibido.
  assertEquals(OverlayMode.Sound.ON_DISPLAY,OverlayMode.sound(true,false));
  assertEquals(OverlayMode.Sound.ON_DISPLAY,OverlayMode.sound(false,false));
 }
}
