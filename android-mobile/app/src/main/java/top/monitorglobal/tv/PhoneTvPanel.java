package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Painel Argos TV no celular: todas as opções da TV (mapa de 92 itens em
 * 10 grupos) controladas pelo relay do Worker, escopo panel.
 *
 * Protocolo: POST link-pair {code} -> {phoneToken} (codigo unico:
 * o mesmo token vale para civil, Cinema, tarjas e painel);
 * GET panel -> {online, allowed, state:{chave:valor},
 * command:{id,key,value,state}|null, at};
 * POST panel {key,value} -> {commandId} (409 tv_unavailable).
 * Botoes de teste/replay/acao usam key "action:<nome>".
 *
 * Honestidade: o valor mostrado e sempre o informado pela TV. Comando
 * enviado fica "aguardando confirmação" e o controle volta ao estado da
 * TV ate o GET mostrar applied/failed/expired. Nada e fingido aplicado.
 */
final class PhoneTvPanel implements AutoCloseable {
 private static final String BASE =
  "https://black-sky-9ba0.terrestre.workers.dev/civil-relay/v1/phone/";
 private static final String PREFS = "argos-tv-panel";
 private static final int BACK = PhoneActivity.BACK, BODY = PhoneActivity.BODY,
  CYAN = PhoneActivity.CYAN, TEXT = PhoneActivity.TEXT,
  MUTED = PhoneActivity.MUTED, AMBER = PhoneActivity.AMBER;
 private static final int ERROR = 0xffff9e8a, GREEN = 0xff7ee2a8;
 /** Ações que a TV declarou não executáveis pelo painel (só na tela dela). */
 private static final java.util.Set<String> TV_ONLY_ACTIONS = new HashSet<>(
  java.util.Arrays.asList("overlayPermissionHelp", "pairCinema", "pairOverlay",
   "pairCivil", "unlinkCivilReceiver", "openSatelliteMap", "openSupercell",
   "weatherAiNow", "alexaCode", "googleHomeCode", "testSpeechRecognition",
   "openDiagnostics"));

 private final Activity activity;
 private final Runnable onOpen;
 private final SharedPreferences prefs;
 private final Handler main = new Handler(Looper.getMainLooper());
 private final ExecutorService network = Executors.newSingleThreadExecutor();
 private final List<ValueAnimator> animators = new ArrayList<>();
 private final Set<String> collapsed = new HashSet<>();
 private final Set<String> knownKeys = new HashSet<>();
 private final Map<String, String> sliderStyle = new HashMap<>();

 private LinearLayout container;
 private boolean open, closed, animateNextBuild, interacting, dirtyWhileInteracting;
 private boolean busyGet, busySend, contactOk, authExpired;
 private boolean online, allowed, hasState, stateFromCache;
 private JSONObject state = new JSONObject();
 private String lastSignature = "", statusMessage = "", errorMessage = "";
 private long lastContactAt;
 private int phraseIndex = 1;
 private final Runnable poll = this::refresh;

 PhoneTvPanel(Activity activity, Runnable onOpen) {
  this.activity = activity;
  this.onOpen = onOpen;
  prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  String cached = prefs.getString("cachedState", "");
  if (!cached.isEmpty()) {
   try {
    state = new JSONObject(cached);
    hasState = true;
    stateFromCache = true;
    lastContactAt = prefs.getLong("cachedAt", 0);
   } catch (Exception ignored) {
    state = new JSONObject();
   }
  }
 }

 // ------------------------------------------------------------------ ciclo
 /** Cartão da seção Argos TV na aba Mais (sem rede; só o estado do vínculo). */
 View summaryView() {
  LinearLayout card = card(null, "ARGOS TV");
  LinearLayout body = section(card);
  boolean linked = paired() && !authExpired;
  body.addView(text(linked
    ? "Painel da TV vinculado neste celular"
    : "Controle todas as opções do Argos TV pelo celular",
   17, linked ? CYAN : TEXT, 3));
  space(body, text(linked
    ? "Ligar e desligar, narrações, sons, testes, replays e diagnostico, "
      + "com o estado real informado pela TV."
    : "Vincule com o código único de 8 dígitos exibido na TV: um código "
      + "só vincula alertas, Cinema, tarjas e este painel.",
   14, MUTED, 6), 6);
  Button openButton = button(linked ? "Abrir painel da TV" : "Vincular e abrir o painel",
   () -> { if (onOpen != null) onOpen.run(); });
  openButton.setTag("open-tv-panel");
  space(body, openButton, 10);
  return card;
 }

 /** Abre o painel dentro do recipiente da pagina: GET imediato + polling leve. */
 void openInto(LinearLayout parent) {
  container = parent;
  open = true;
  animateNextBuild = true;
  rebuild();
  refresh();
 }

 void setOpen(boolean value) {
  if (value) return;
  open = false;
  container = null;
  main.removeCallbacks(poll);
  cancelAnimators();
 }

 @Override public void close() {
  if (closed) return;
  closed = true;
  setOpen(false);
  main.removeCallbacksAndMessages(null);
  network.shutdownNow();
 }

 private boolean paired() {
  String token = prefs.getString("token", "");
  return token.length() >= 16 && token.length() <= 512;
 }

 private String pendingId() { return prefs.getString("pendingId", ""); }
 private String pendingKey() { return prefs.getString("pendingKey", ""); }

 private boolean canSend() {
  return paired() && !authExpired && contactOk && online && allowed
   && !busySend && pendingId().isEmpty();
 }

 // ------------------------------------------------------------------- rede
 private interface Request { JSONObject run() throws Exception; }

 private static final class HttpProblem extends IOException {
  final int code;
  HttpProblem(int code, String message) { super(message); this.code = code; }
 }

 private void refresh() {
  if (!open || closed || busyGet || !paired() || authExpired) return;
  busyGet = true;
  String token = prefs.getString("token", "");
  network.execute(() -> {
   JSONObject data = null;
   HttpProblem problem = null;
   String failure = null;
   try {
    data = request("panel", token, null);
   } catch (HttpProblem e) {
    problem = e;
   } catch (Exception e) {
    failure = "Não foi possível falar com a ponte da TV agora.";
   }
   JSONObject result = data;
   HttpProblem httpProblem = problem;
   String problemText = failure;
   main.post(() -> {
    busyGet = false;
    if (closed || !open) return;
    if (result != null) applyPanelState(result);
    else if (httpProblem != null && httpProblem.code == 401) {
     authExpired = true;
     contactOk = false;
     errorMessage = "Vínculo expirado. Gere um novo código na TV e vincule de novo.";
     rebuild();
    } else {
     contactOk = false;
     errorMessage = httpProblem != null ? httpProblem.getMessage() : problemText;
     rebuild();
     schedulePoll(15000);
    }
   });
  });
 }

 private void applyPanelState(JSONObject data) {
  contactOk = true;
  authExpired = false;
  online = data.optBoolean("online");
  allowed = data.optBoolean("allowed");
  JSONObject nextState = data.optJSONObject("state");
  if (nextState != null) {
   state = nextState;
   hasState = true;
   stateFromCache = false;
   prefs.edit().putString("cachedState", state.toString())
    .putLong("cachedAt", System.currentTimeMillis()).apply();
  }
  lastContactAt = parseAt(data.opt("at"));
  if (lastContactAt <= 0) lastContactAt = System.currentTimeMillis();

  JSONObject command = data.optJSONObject("command");
  String pending = pendingId();
  if (!pending.isEmpty()) {
   String label = prefs.getString("pendingLabel", "Comando");
   if (command != null && pending.equals(command.optString("id"))) {
    String commandState = command.optString("state");
    if ("applied".equals(commandState)) {
     clearPending();
     errorMessage = "";
     statusMessage = "Confirmado pela TV · " + label;
    } else if ("failed".equals(commandState)) {
     clearPending();
     statusMessage = "";
     errorMessage = "A TV informou falha ao aplicar · " + label
      + ". O valor mostrado continua sendo o da TV.";
    } else if ("cancelled".equals(commandState)) {
     clearPending();
     statusMessage = "";
     errorMessage = "Comando cancelado na TV (permissão do painel desligada) · "
      + label + ".";
    } else if ("expired".equals(commandState)) {
     clearPending();
     statusMessage = "";
     errorMessage = "Comando expirado sem ser aplicado · " + label + ".";
    }
   } else if (System.currentTimeMillis() - prefs.getLong("pendingAt", 0) > 120000) {
    clearPending();
    statusMessage = "";
    errorMessage = "Sem confirmação da TV em 2 minutos · " + label
     + ". Confira o estado mostrado antes de tentar de novo.";
   }
  }
  String signature = online + "|" + allowed + "|" + state + "|" + command
   + "|" + pendingId() + "|" + statusMessage + "|" + errorMessage;
  boolean changed = !signature.equals(lastSignature);
  lastSignature = signature;
  schedulePoll(pendingId().isEmpty() ? 10000 : 3000);
  if (changed) {
   if (interacting) dirtyWhileInteracting = true;
   else rebuild();
  }
 }

 private void schedulePoll(long delayMs) {
  main.removeCallbacks(poll);
  if (open && !closed && paired() && !authExpired) main.postDelayed(poll, delayMs);
 }

 private void clearPending() {
  prefs.edit().remove("pendingId").remove("pendingKey").remove("pendingRawValue")
   .remove("pendingLabel").remove("pendingValue").remove("pendingAt").apply();
 }

 private void pair(String code) {
  if (busySend) return;
  if (!code.matches("[0-9]{8}")) {
   errorMessage = "Digite os 8 dígitos exibidos na TV.";
   rebuild();
   return;
  }
  busySend = true;
  errorMessage = "";
  statusMessage = "Vinculando a TV…";
  rebuild();
  network.execute(() -> {
   JSONObject data = null;
   String failure = null;
   try {
    data = request("link-pair", "", new JSONObject().put("code", code));
   } catch (HttpProblem e) {
    failure = e.code == 404
     ? "Código expirado ou não reconhecido. Gere um novo código na TV."
     : e.getMessage();
   } catch (Exception e) {
    failure = "Não foi possível vincular agora. Confira a internet e tente de novo.";
   }
   JSONObject result = data;
   String problemText = failure;
   main.post(() -> {
    busySend = false;
    if (closed) return;
    String token = result == null ? "" : result.optString("phoneToken");
    if (token.length() >= 16 && token.length() <= 512) {
     prefs.edit().putString("token", token).apply();
     // Codigo unico: o mesmo token vale para civil, Cinema e tarjas.
     PhoneTvLink.store(activity, token);
     clearPending();
     authExpired = false;
     contactOk = false;
     errorMessage = "";
     statusMessage = "Celular vinculado a tudo (alertas, Cinema, tarjas e painel). Consultando o estado da TV…";
     rebuild();
     refresh();
    } else {
     statusMessage = "";
     errorMessage = problemText != null ? problemText
      : "A TV não confirmou o vínculo. Gere um novo código e tente de novo.";
     rebuild();
    }
   });
  });
 }

 /** Envia um comando. O controle volta ao estado da TV até a confirmação. */
 private void send(String key, Object value, String label, String valueText) {
  if (!canSend()) {
   rebuild();
   return;
  }
  busySend = true;
  errorMessage = "";
  statusMessage = "Enviando para a TV · " + label + "…";
  rebuild();
  String token = prefs.getString("token", "");
  network.execute(() -> {
   JSONObject data = null;
   String failure = null;
   boolean unavailable = false;
   try {
    data = request("panel", token, new JSONObject().put("key", key).put("value", value));
   } catch (HttpProblem e) {
    unavailable = e.code == 409;
    failure = unavailable
     ? "TV indisponível para controle agora (desligada, sem contato ou sem permissão do painel)."
     : e.code == 400
      ? "A ponte recusou este comando como inválido. Nada foi alterado na TV."
      : e.code == 429
       ? "Muitos comandos em pouco tempo. Aguarde alguns segundos e tente de novo."
       : e.getMessage();
   } catch (Exception e) {
    failure = "Não foi possível enviar o comando. Nada foi alterado na TV.";
   }
   JSONObject result = data;
   String problemText = failure;
   boolean wasUnavailable = unavailable;
   main.post(() -> {
    busySend = false;
    if (closed) return;
    String id = result == null ? "" : result.optString("commandId");
    if (!id.isEmpty()) {
     prefs.edit().putString("pendingId", id).putString("pendingKey", key)
      .putString("pendingRawValue", String.valueOf(value))
      .putString("pendingLabel", label).putString("pendingValue", valueText)
      .putLong("pendingAt", System.currentTimeMillis()).apply();
     errorMessage = "";
     statusMessage = "";
     rebuild();
     schedulePoll(2500);
    } else {
     statusMessage = "";
     errorMessage = problemText;
     rebuild();
     if (wasUnavailable) refresh();
    }
   });
  });
 }

 private static JSONObject request(String route, String token, JSONObject data)
   throws Exception {
  HttpURLConnection http = (HttpURLConnection) new URL(BASE + route).openConnection();
  try {
   http.setConnectTimeout(4000);
   http.setReadTimeout(6000);
   http.setInstanceFollowRedirects(false);
   http.setRequestMethod(data == null ? "GET" : "POST");
   http.setRequestProperty("Accept", "application/json");
   if (token != null && !token.isEmpty()) {
    http.setRequestProperty("Authorization", "Bearer " + token);
   }
   if (data != null) {
    byte[] payload = data.toString().getBytes(StandardCharsets.UTF_8);
    http.setDoOutput(true);
    http.setRequestProperty("Content-Type", "application/json");
    http.setFixedLengthStreamingMode(payload.length);
    try (OutputStream output = http.getOutputStream()) {
     output.write(payload);
    }
   }
   int code = http.getResponseCode();
   InputStream stream = code >= 200 && code < 300
    ? http.getInputStream() : http.getErrorStream();
   String body = "";
   if (stream != null) {
    try (InputStream input = stream;
         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
     byte[] chunk = new byte[1024];
     int count;
     while ((count = input.read(chunk)) != -1) {
      if (output.size() + count > 262144) throw new IOException("Resposta grande demais");
      output.write(chunk, 0, count);
     }
     body = new String(output.toByteArray(), StandardCharsets.UTF_8);
    }
   }
   if (code == 401) throw new HttpProblem(401, "Vínculo expirado.");
   if (code == 404) throw new HttpProblem(404, "Serviço ou código não encontrado.");
   if (code == 409) throw new HttpProblem(409, "tv_unavailable");
   if (code != 200) throw new HttpProblem(code, "A ponte da TV respondeu " + code + ".");
   return new JSONObject(body);
  } finally {
   http.disconnect();
  }
 }

 private static long parseAt(Object at) {
  if (at instanceof Number) {
   long value = ((Number) at).longValue();
   return value > 0 && value < 100000000000L ? value * 1000 : value;
  }
  if (at instanceof String) {
   String text = ((String) at).trim();
   try {
    long value = Long.parseLong(text);
    return value > 0 && value < 100000000000L ? value * 1000 : value;
   } catch (NumberFormatException ignored) {
    try {
     return java.time.Instant.parse(text).toEpochMilli();
    } catch (Exception ignoredAgain) {
     return 0;
    }
   }
  }
  return 0;
 }

 // ------------------------------------------------------------- estado TV
 private boolean has(String key) {
  knownKeys.add(key);
  return state.has(key) && !state.isNull(key);
 }

 private Object raw(String key) {
  knownKeys.add(key);
  return state.opt(key);
 }

 private boolean boolValue(String key, boolean fallback) {
  Object value = raw(key);
  if (value instanceof Boolean) return (Boolean) value;
  if (value instanceof Number) return ((Number) value).doubleValue() != 0;
  if (value instanceof String) {
   String text = ((String) value).trim().toLowerCase(Locale.ROOT);
   if (text.equals("true") || text.equals("1") || text.equals("on")
    || text.equals("sim") || text.equals("ligado")) return true;
   if (text.equals("false") || text.equals("0") || text.equals("off")
    || text.equals("nao") || text.equals("não") || text.equals("desligado")) return false;
  }
  return fallback;
 }

 private double numberValue(String key, double fallback) {
  Object value = raw(key);
  if (value instanceof Number) return ((Number) value).doubleValue();
  if (value instanceof String) {
   try {
    return Double.parseDouble(((String) value).trim().replace(',', '.'));
   } catch (NumberFormatException ignored) {
    return fallback;
   }
  }
  return fallback;
 }

 private String stringValue(String key) {
  Object value = raw(key);
  return value == null || value == JSONObject.NULL ? "" : String.valueOf(value);
 }

 private static String normalize(String value) {
  String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
  return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
   .replaceAll("\\p{M}", "").replace('_', '-').replace(' ', '-');
 }

 private boolean isPending(String key) {
  return !pendingId().isEmpty() && key.equals(pendingKey());
 }

 private String pendingText() {
  String value = prefs.getString("pendingValue", "");
  return "Aguardando confirmação da TV" + (value.isEmpty() ? "" : " → " + value);
 }

 private String missingNote(String key) {
  return has(key) ? "" : " · aguardando estado da TV";
 }

 // ----------------------------------------------------------------- tela
 private void rebuild() {
  if (container == null || closed) return;
  cancelAnimators();
  knownKeys.clear();
  container.removeAllViews();
  boolean animate = animateNextBuild && ValueAnimator.areAnimatorsEnabled();
  animateNextBuild = false;
  List<View> cards = new ArrayList<>();
  cards.add(statusCard());
  cards.add(group1());
  cards.add(group2());
  cards.add(group3());
  cards.add(group4());
  cards.add(group5());
  cards.add(group6());
  cards.add(group7());
  cards.add(group8());
  cards.add(group9());
  cards.add(group10());
  for (int i = 0; i < cards.size(); i++) {
   View card = cards.get(i);
   LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
   params.bottomMargin = dp(16);
   container.addView(card, params);
   if (animate) {
    card.setAlpha(0f);
    card.setTranslationY(dp(12));
    card.animate().alpha(1f).translationY(0).setDuration(280)
     .setStartDelay(i * 45L).setInterpolator(new DecelerateInterpolator()).start();
   }
  }
 }

 private View statusCard() {
  LinearLayout card = card(null, "ARGOS TV · PAINEL DO CELULAR");
  LinearLayout body = section(card);
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  body.addView(row);
  TextView dot = text("●", 15, statusColor(), 1);
  row.addView(dot);
  pulse(dot);
  String headline;
  if (!paired()) headline = "TV não vinculada a este celular";
  else if (authExpired) headline = "Vínculo expirado";
  else if (!contactOk && !hasState) headline = "Consultando a TV…";
  else if (!contactOk) headline = "Sem contato com a ponte da TV agora";
  else if (!online) headline = "TV sem contato recente";
  else if (!allowed) headline = "TV online · controle pelo celular não permitido nela";
  else headline = "TV online · controle permitido";
  TextView title = text(headline, 19, TEXT, 3);
  LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
  titleParams.setMarginStart(dp(8));
  row.addView(title, titleParams);

  String detail;
  if (!paired()) {
   detail = "Na TV, abra Início rápido → Vincular celular · código único para tudo "
    + "e digite os 8 dígitos aqui. Um código só vincula alertas, Modo Cinema, "
    + "tarjas e este painel; depois esta tela mostra o estado real da TV.";
  } else if (authExpired) {
   detail = "Gere um novo código de 8 dígitos na TV e vincule de novo.";
  } else if (!contactOk) {
   detail = hasState
    ? "Mostrando o último estado conhecido" + contactSuffix()
      + ". Os controles voltam quando a ponte responder."
    : "Aguardando a primeira resposta da ponte da TV.";
  } else if (!online) {
   detail = "A TV não deu sinal recente" + contactSuffix()
    + ". Verifique se está ligada e com o monitoramento ativo. "
    + "Os valores abaixo são o último estado informado por ela.";
  } else if (!allowed) {
   detail = "A TV está online, mas o controle pelo celular está desativado nela. "
    + "Ative a permissão do painel na TV para liberar os controles. "
    + "Os valores abaixo são o estado real informado por ela.";
  } else {
   detail = "Valores informados pela TV" + contactSuffix()
    + ". Comando só muda aqui depois que a TV confirma.";
  }
  space(body, text(detail, 14, MUTED, 8), 8);

  if (!pendingId().isEmpty()) {
   TextView pending = text("⏳ " + pendingText() + " · "
    + prefs.getString("pendingLabel", ""), 15, AMBER, 4);
   pending.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
   space(body, pending, 10);
   pulse(pending);
  }
  if (!statusMessage.isEmpty()) {
   TextView message = text(statusMessage, 15, CYAN, 5);
   message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
   space(body, message, 10);
  }
  if (!errorMessage.isEmpty()) {
   TextView message = text(errorMessage, 15, ERROR, 6);
   message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
   space(body, message, 10);
  }

  if (!paired() || authExpired) {
   EditText pin = new EditText(activity);
   pin.setSingleLine(true);
   pin.setInputType(InputType.TYPE_CLASS_NUMBER);
   pin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
   pin.setHint("Código de 8 dígitos da TV");
   pin.setTextColor(TEXT);
   pin.setHintTextColor(MUTED);
   pin.setTextSize(20);
   pin.setGravity(Gravity.CENTER);
   pin.setLetterSpacing(0.35f);
   pin.setPadding(dp(12), dp(12), dp(12), dp(12));
   pin.setBackground(surface(0xff0c1a25, 0xff08131d, 0xff344b58, 12));
   pin.setTag("tv-panel-pin");
   space(body, pin, 12);
   Button pairButton = button(busySend ? "Vinculando…" : "Vincular à TV",
    () -> pair(pin.getText().toString().trim()));
   pairButton.setTag("tv-panel-pair");
   pairButton.setEnabled(!busySend);
   space(body, pairButton, 8);
  } else {
   LinearLayout actions = new LinearLayout(activity);
   Button refreshButton = button("Atualizar estado agora", () -> {
    statusMessage = "";
    errorMessage = "";
    refresh();
   });
   refreshButton.setTag("tv-panel-refresh");
   actions.addView(refreshButton, new LinearLayout.LayoutParams(0, -2, 1));
   Button forget = button("Remover vínculo", () -> confirm(
    "Remover o vínculo com a TV?",
    "Este celular deixa de controlar a TV até vincular de novo com um novo código. Se o vínculo é o código único, ele sai de alertas, Cinema, tarjas e painel de uma vez.",
    () -> {
     PhoneTvLink.forget(activity, prefs.getString("token", ""));
     prefs.edit().clear().apply();
     authExpired = false;
     contactOk = false;
     online = false;
     allowed = false;
     hasState = false;
     state = new JSONObject();
     lastSignature = "";
     statusMessage = "";
     errorMessage = "";
     main.removeCallbacks(poll);
     rebuild();
    }));
   LinearLayout.LayoutParams forgetParams = new LinearLayout.LayoutParams(0, -2, 1);
   forgetParams.setMarginStart(dp(8));
   actions.addView(forget, forgetParams);
   space(body, actions, 12);
  }
  return card;
 }

 private int statusColor() {
  if (!paired() || authExpired) return AMBER;
  if (!contactOk || !online) return ERROR;
  return allowed ? GREEN : AMBER;
 }

 private String contactSuffix() {
  if (lastContactAt <= 0) return "";
  String when = new SimpleDateFormat("dd/MM 'às' HH:mm:ss", Locale.forLanguageTag("pt-BR"))
   .format(new Date(lastContactAt));
  return (stateFromCache && !contactOk ? " · guardado neste celular, de " : " · último contato ")
   + when;
 }

 private void pulse(View view) {
  if (!ValueAnimator.areAnimatorsEnabled()) return;
  ValueAnimator animator = ValueAnimator.ofFloat(0.35f, 1f);
  animator.setDuration(750);
  animator.setRepeatMode(ValueAnimator.REVERSE);
  animator.setRepeatCount(ValueAnimator.INFINITE);
  animator.addUpdateListener(animation -> view.setAlpha((Float) animation.getAnimatedValue()));
  animator.start();
  animators.add(animator);
 }

 private void cancelAnimators() {
  for (ValueAnimator animator : animators) animator.cancel();
  animators.clear();
  if (container != null) {
   for (int i = 0; i < container.getChildCount(); i++) {
    container.getChildAt(i).animate().cancel();
   }
  }
 }

 private void confirm(String title, String message, Runnable action) {
  new AlertDialog.Builder(activity)
   .setTitle(title)
   .setMessage(message)
   .setNegativeButton("Cancelar", null)
   .setPositiveButton("Confirmar", (dialog, which) -> action.run())
   .show();
 }

 // ------------------------------------------------------------- controles
 private LinearLayout groupCard(String id, String caption, String subtitle) {
  LinearLayout card = card(null, caption);
  LinearLayout header = new LinearLayout(activity);
  header.setGravity(Gravity.CENTER_VERTICAL);
  header.setPadding(dp(16), dp(2), dp(16), dp(2));
  header.setBackground(ripple(BODY, false));
  header.setContentDescription(caption + (collapsed.contains(id) ? ", recolhido" : ", aberto"));
  TextView sub = text(subtitle, 13, MUTED, 3);
  header.addView(sub, new LinearLayout.LayoutParams(0, -2, 1));
  TextView chevron = text(collapsed.contains(id) ? "▸" : "▾", 18, AMBER, 1);
  header.addView(chevron);
  header.setOnClickListener(view -> {
   if (collapsed.contains(id)) collapsed.remove(id);
   else collapsed.add(id);
   rebuild();
  });
  card.addView(header, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout body = section(card);
  if (collapsed.contains(id)) body.setVisibility(View.GONE);
  return body;
 }

 private LinearLayout labelColumn(LinearLayout parent, String label, String sub) {
  LinearLayout column = new LinearLayout(activity);
  column.setOrientation(LinearLayout.VERTICAL);
  parent.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
  column.addView(text(label, 16, TEXT, 4));
  if (sub != null && !sub.isEmpty()) space(column, text(sub, 13, MUTED, 6), 3);
  return column;
 }

 private void pendingBadge(LinearLayout column, String key) {
  if (!isPending(key)) return;
  TextView badge = text("⏳ " + pendingText(), 13, AMBER, 3);
  badge.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  space(column, badge, 4);
  pulse(badge);
 }

 private void switchRow(LinearLayout parent, String key, String label, String sub,
                        boolean fallback) {
  switchRow(parent, key, label, sub, fallback, null, null);
 }

 private void switchRow(LinearLayout parent, String key, String label, String sub,
                        boolean fallback, Runnable confirmOff, String confirmOffText) {
  boolean present = has(key);
  boolean value = boolValue(key, fallback);
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(7), 0, dp(7));
  parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout column = labelColumn(row, label,
   (sub == null ? "" : sub) + missingNote(key));
  pendingBadge(column, key);
  Switch toggle = new Switch(activity);
  toggle.setChecked(value);
  toggle.setTag("tv-panel-" + key);
  toggle.setContentDescription(label);
  styleSwitch(toggle);
  toggle.setEnabled(canSend() && present);
  toggle.setOnCheckedChangeListener((view, checked) -> {
   if (checked == value) return;
   Runnable sendIt = () -> send(key, checked, label, checked ? "ligado" : "desligado");
   if (!checked && confirmOff != null) {
    toggle.setChecked(value);
    confirm(label, confirmOffText, sendIt);
   } else {
    sendIt.run();
   }
  });
  row.addView(toggle);
 }

 private void styleSwitch(Switch toggle) {
  int[][] states = {{android.R.attr.state_checked}, {-android.R.attr.state_enabled}, {}};
  toggle.setThumbTintList(new ColorStateList(states,
   new int[]{AMBER, 0xff5a6a75, 0xffc7d3dc}));
  toggle.setTrackTintList(new ColorStateList(states,
   new int[]{0x668adbe7, 0x335a6a75, 0x445a6a75}));
 }

 /** Escolha (enum). Cada opcao: rotulo, valor canonico, apelidos aceitos. */
 private void enumRow(LinearLayout parent, String key, String label, String sub,
                      boolean integerValues, String[][] choices, String fallback) {
  boolean present = has(key);
  String currentRaw = stringValue(key);
  String current = present ? normalize(currentRaw) : normalize(fallback);
  int selected = -1;
  for (int i = 0; i < choices.length; i++) {
   for (int j = 1; j < choices[i].length; j++) {
    if (normalize(choices[i][j]).equals(current)) selected = i;
   }
  }
  LinearLayout block = new LinearLayout(activity);
  block.setOrientation(LinearLayout.VERTICAL);
  block.setPadding(0, dp(7), 0, dp(7));
  parent.addView(block, new LinearLayout.LayoutParams(-1, -2));
  String note = sub == null ? "" : sub;
  if (present && selected < 0) note += (note.isEmpty() ? "" : " · ")
   + "valor atual informado pela TV: " + currentRaw;
  LinearLayout column = labelColumn(block, label, note + missingNote(key));
  pendingBadge(column, key);
  HorizontalScrollView scroller = new HorizontalScrollView(activity);
  scroller.setHorizontalScrollBarEnabled(false);
  LinearLayout chips = new LinearLayout(activity);
  scroller.addView(chips, new HorizontalScrollView.LayoutParams(-2, -2));
  space(block, scroller, 8);
  for (int i = 0; i < choices.length; i++) {
   final int index = i;
   Button chip = chip(choices[i][0], i == selected);
   chip.setTag("tv-panel-" + key + "-" + choices[i][1]);
   chip.setEnabled(canSend() && present && i != selected);
   chip.setOnClickListener(view -> {
    String sendValue = adaptedValue(choices[index], currentRaw);
    Object value = integerValues ? (Object) Integer.valueOf(sendValue) : sendValue;
    send(key, value, label, choices[index][0]);
   });
   LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
   params.setMarginEnd(dp(8));
   chips.addView(chip, params);
  }
 }

 /** Envia no mesmo estilo que a TV informou (MAIUSCULO, portugues ou canonico). */
 private static String adaptedValue(String[] choice, String currentRaw) {
  String canonical = choice[1];
  if (currentRaw != null && !currentRaw.isEmpty()
   && currentRaw.equals(currentRaw.toUpperCase(Locale.ROOT))
   && !currentRaw.equals(currentRaw.toLowerCase(Locale.ROOT))) {
   return canonical.toUpperCase(Locale.ROOT);
  }
  return canonical;
 }

 private Button chip(String label, boolean selected) {
  Button chip = new Button(activity);
  chip.setText(label);
  chip.setAllCaps(false);
  chip.setTextSize(14);
  chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
  chip.setTextColor(new ColorStateList(
   new int[][]{{-android.R.attr.state_enabled}, {}},
   new int[]{selected ? AMBER : 0xff7d8f9c, selected ? AMBER : TEXT}));
  chip.setMinHeight(dp(42));
  chip.setMinimumHeight(dp(42));
  chip.setPadding(dp(14), dp(6), dp(14), dp(6));
  chip.setSelected(selected);
  GradientDrawable shape = selected
   ? surface(0xff34302a, 0xff24252a, AMBER, 21)
   : surface(0xff1a303e, 0xff11232f, 0xff344b58, 21);
  chip.setBackground(new RippleDrawable(
   ColorStateList.valueOf(0x3c9ed7e7), shape, pill(0xffffffff)));
  chip.setStateListAnimator(null);
  return chip;
 }

 private enum SliderKind { PERCENT, SPEED, RAIN_LEVEL }

 /**
  * Controle deslizante. PERCENT: 0-100 (aceita fracao 0-1 da TV e devolve
  * na mesma escala). SPEED: 0,70x-1,30x em passos de 0,05. RAIN_LEVEL:
  * 4 paradas com rotulo, enviando o valor enum da parada.
  */
 private void sliderRow(LinearLayout parent, String key, String label, String sub,
                        SliderKind kind, double min, double max, double step,
                        double fallback, String[] stopLabels, String[][] stopValues) {
  boolean present = has(key);
  double rawNumber = numberValue(key, Double.NaN);
  double value = fallback;
  String style = "plain";
  if (present && !Double.isNaN(rawNumber)) {
   if (kind == SliderKind.PERCENT) {
    Object rawObject = raw(key);
    if (rawObject instanceof Double || rawObject instanceof Float) {
     if (rawNumber > 0 && rawNumber <= 1) {
      style = "fraction";
      value = rawNumber * 100;
     } else {
      value = rawNumber;
     }
    } else {
     value = rawNumber;
    }
   } else if (kind == SliderKind.SPEED) {
    if (rawNumber > 3) {
     style = "percent";
     value = rawNumber / 100;
    } else {
     value = rawNumber;
    }
   } else {
    value = rawNumber;
   }
  }
  if (kind == SliderKind.RAIN_LEVEL && present) {
   String current = normalize(stringValue(key));
   for (int i = 0; i < stopValues.length; i++) {
    for (int j = 0; j < stopValues[i].length; j++) {
     if (normalize(stopValues[i][j]).equals(current)) value = i;
    }
   }
  }
  sliderStyle.put(key, style);
  value = Math.max(min, Math.min(max, value));
  final double tvValue = value;
  final String sendStyle = style;
  int steps = (int) Math.round((max - min) / step);

  LinearLayout block = new LinearLayout(activity);
  block.setOrientation(LinearLayout.VERTICAL);
  block.setPadding(0, dp(7), 0, dp(7));
  parent.addView(block, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  block.addView(row, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout column = labelColumn(row, label,
   (sub == null ? "" : sub) + missingNote(key));
  pendingBadge(column, key);
  TextView valueText = text(formatSlider(kind, tvValue, stopLabels), 17, AMBER, 2);
  valueText.setGravity(Gravity.END);
  row.addView(valueText, new LinearLayout.LayoutParams(-2, -2));

  SeekBar seek = new SeekBar(activity);
  seek.setMax(steps);
  seek.setProgress((int) Math.round((tvValue - min) / step));
  seek.setTag("tv-panel-" + key);
  seek.setContentDescription(label);
  seek.setProgressTintList(ColorStateList.valueOf(CYAN));
  seek.setThumbTintList(ColorStateList.valueOf(AMBER));
  seek.setEnabled(canSend() && present);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
   @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
    if (fromUser) {
     valueText.setText(formatSlider(kind, min + progress * step, stopLabels));
    }
   }
   @Override public void onStartTrackingTouch(SeekBar bar) { interacting = true; }
   @Override public void onStopTrackingTouch(SeekBar bar) {
    interacting = false;
    double chosen = min + bar.getProgress() * step;
    if (Math.abs(chosen - tvValue) < step / 2) {
     valueText.setText(formatSlider(kind, tvValue, stopLabels));
     if (dirtyWhileInteracting) { dirtyWhileInteracting = false; rebuild(); }
     return;
    }
    Object sendValue;
    String shown = formatSlider(kind, chosen, stopLabels);
    if (kind == SliderKind.RAIN_LEVEL) {
     int stop = (int) Math.round(chosen);
     String stopValue = adaptedValue(
      new String[]{stopLabels[stop], stopValues[stop][0]}, stringValue(key));
     try {
      sendValue = Integer.valueOf(stopValue);
     } catch (NumberFormatException notNumeric) {
      sendValue = stopValue;
     }
    } else if (kind == SliderKind.PERCENT) {
     sendValue = "fraction".equals(sendStyle)
      ? (Object) (Math.round(chosen) / 100.0) : (Object) (int) Math.round(chosen);
    } else {
     double rounded = Math.round(chosen * 100) / 100.0;
     sendValue = "percent".equals(sendStyle)
      ? (Object) (int) Math.round(rounded * 100) : (Object) rounded;
    }
    send(key, sendValue, label, shown);
   }
  });
  space(block, seek, 4);
  if (kind == SliderKind.RAIN_LEVEL) {
   LinearLayout stops = new LinearLayout(activity);
   for (String stopLabel : stopLabels) {
    TextView stop = text(stopLabel, 12, MUTED, 1);
    stop.setGravity(Gravity.CENTER);
    stops.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
   }
   block.addView(stops, new LinearLayout.LayoutParams(-1, -2));
  }
 }

 private String formatSlider(SliderKind kind, double value, String[] stopLabels) {
  if (kind == SliderKind.PERCENT) return Math.round(value) + "%";
  if (kind == SliderKind.SPEED) {
   return String.format(Locale.forLanguageTag("pt-BR"), "%.2fx", value);
  }
  int stop = Math.max(0, Math.min(stopLabels.length - 1, (int) Math.round(value)));
  return stopLabels[stop];
 }

 private void actionRow(LinearLayout parent, String action, String label, String sub) {
  actionRow(parent, action, label, sub, null, null);
 }

 private void actionRow(LinearLayout parent, String action, String label, String sub,
                        String confirmTitle, String confirmText) {
  String key = "action:" + action;
  boolean pending = isPending(key);
  boolean tvOnly = TV_ONLY_ACTIONS.contains(action)
   || (has(key) && !boolValue(key, true));
  Button button = button(pending ? "⏳ Aguardando a TV · " + label : label, () -> {
   Runnable sendIt = () -> send(key, true, label, "executar na TV");
   if (confirmTitle != null) confirm(confirmTitle, confirmText, sendIt);
   else sendIt.run();
  });
  button.setTag("tv-panel-" + key);
  button.setEnabled(canSend() && !tvOnly);
  button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
  space(parent, button, 8);
  String note = sub == null ? "" : sub;
  if (tvOnly) {
   note = (note.isEmpty() ? "" : note + " · ")
    + "só na tela da TV: a TV informou que esta ação não é executável pelo painel";
  }
  if (!note.isEmpty()) space(parent, text(note, 13, tvOnly ? AMBER : MUTED, 6), 4);
  if (pending) {
   TextView badge = text("⏳ " + pendingText(), 13, AMBER, 3);
   space(parent, badge, 4);
   pulse(badge);
  }
 }

 /** Informacao somente leitura vinda do estado da TV (primeira chave presente). */
 private void infoRow(LinearLayout parent, String label, String... keys) {
  String foundKey = null;
  for (String key : keys) if (has(key)) { foundKey = key; break; }
  LinearLayout block = new LinearLayout(activity);
  block.setOrientation(LinearLayout.VERTICAL);
  block.setPadding(0, dp(7), 0, dp(7));
  parent.addView(block, new LinearLayout.LayoutParams(-1, -2));
  block.addView(text(label, 16, TEXT, 4));
  String value;
  if (foundKey == null) {
   value = "A TV não informou nesta consulta.";
  } else {
   Object rawValue = raw(foundKey);
   if (rawValue instanceof Boolean) value = (Boolean) rawValue ? "Sim" : "Não";
   else value = String.valueOf(rawValue);
   if (value.length() > 900) value = value.substring(0, 900) + "…";
  }
  space(block, text(value, 14, foundKey == null ? MUTED : CYAN, 30), 4);
 }

 private void noteRow(LinearLayout parent, String note) {
  space(parent, text(note, 13, MUTED, 8), 8);
 }

 private void subHeading(LinearLayout parent, String label) {
  TextView heading = text(label, 13, AMBER, 2);
  heading.setLetterSpacing(0.06f);
  space(parent, heading, 14);
 }

 // ---------------------------------------------------------------- grupos
 private View group1() {
  LinearLayout body = groupCard("g1", "1 · GERAL / INÍCIO RÁPIDO",
   "Monitoramento, Modo Cinema e tarjas da TV");
  switchRow(body, "enabled", "Ativar monitoramento",
   "Liga ou desliga o serviço inteiro de avisos em segundo plano na TV", false,
   () -> { }, "Desligar o monitoramento para todos os avisos da TV, "
    + "inclusive Defesa Civil e sismos. Tem certeza?");
  actionRow(body, "overlayPermissionHelp",
   "Autorizar sobreposição / ajuda para Fire Stick",
   "Abre na TV a ajuda da permissão de desenhar sobre outros apps");
  switchRow(body, "cinemaMode", "Modo Cinema · sismos M6+ e Cell Broadcast",
   "Ligado, só sismo M6+ e cell broadcast interrompem o filme", false);
  switchRow(body, "cinemaRemote",
   "Permitir que celulares vinculados controlem o Modo Cinema",
   "Trava de permissão do controle do Modo Cinema pelo celular", false);
  actionRow(body, "pairCinema", "Vincular celular · código único para tudo",
   "Na TV: Início rápido → Vincular celular. Um código vincula alertas, Cinema, tarjas e painel");
  switchRow(body, "overlayEnabled",
   "Tarjas do Argos nesta TV (desligado: só dentro do Mosaico)",
   "Desligado, as tarjas só aparecem no L do Mosaico; crítico de verdade "
    + "(tsunami, Defesa Civil severo/extremo, M6+) ainda cai no overlay "
    + "sem confirmação, para nunca perder o alerta", true);
  switchRow(body, "overlayRemote",
   "Permitir que celulares vinculados controlem as tarjas da TV",
   "Trava de permissão do controle das tarjas pelo celular", false);
  actionRow(body, "pairOverlay", "Vincular celular · código único para tudo",
   "Na TV: Início rápido → Vincular celular. Um código vincula alertas, Cinema, tarjas e painel");
  switchRow(body, "panelRemote",
   "Permitir que celulares vinculados controlem este painel",
   "Trava de permissão deste painel na TV; desligar corta o controle "
    + "deste celular até religar na TV", false,
   () -> { }, "Desligar a permissão do painel corta o controle deste "
    + "celular na hora. Para religar, só na TV. Tem certeza?");
  infoRow(body, "Permissão de sobreposição na TV", "info:overlayPermission");
  return (View) body.getParent();
 }

 private View group2() {
  LinearLayout body = groupCard("g2", "2 · DEFESA CIVIL",
   "Replays, testes e a ponte celular → Worker → TV");
  actionRow(body, "replayLastCivil", "Ver e reproduzir o ÚLTIMO ALERTA (celular ou CAP)",
   "Replay histórico de 20 s na TV, sem som, começa em 10 s");
  actionRow(body, "replayLastSevereOfficial",
   "Replay · último aviso SEVERO oficial (histórico)", null);
  actionRow(body, "replayLastExtremeOfficial",
   "Replay · último aviso EXTREMO oficial (histórico)", null);
  actionRow(body, "replayLastSeverePhone",
   "Replay · último SEVERO recebido do celular", "Histórico de 7 dias");
  actionRow(body, "replayLastExtremePhone",
   "Replay · último EXTREMO recebido do celular", null);
  infoRow(body, "Diagnóstico · celular → Worker → TV", "info:civilPhoneDiagnostic");
  infoRow(body, "Receptor de alertas do celular vinculado", "info:civilPhonePaired");
  actionRow(body, "pairCivil",
   "Vincular celular · código único para tudo",
   "Na TV: Início rápido → Vincular celular. Um código vincula alertas, Cinema, tarjas e painel");
  actionRow(body, "unlinkCivilReceiver", "Desvincular o receptor desta TV",
   "Apaga na TV o vínculo de recebimento de alertas do celular",
   null, null);
  actionRow(body, "testCivilSevere", "Testar aviso SEVERO · fictício (em 10 s)",
   "Simulação local de 20 s na TV, sem som");
  actionRow(body, "testCivilExtreme", "Testar aviso EXTREMO · fictício (em 10 s)",
   "Simulação local na TV, sem som");
  return (View) body.getParent();
 }

 private View group3() {
  LinearLayout body = groupCard("g3", "3 · APARÊNCIA DAS TARJAS",
   "Efeitos, abertura M6+, mapa do Brasil e duração");
  enumRow(body, "tvEffectsMode", "Efeitos das tarjas",
   "Modo de animação das entradas e ícones premium", false,
   new String[][]{
    {"Completo", "FULL", "full", "completo"},
    {"Suave", "SOFT", "soft", "suave"},
    {"Sem efeitos", "OFF", "off", "sem-efeitos", "nenhum"}},
   "FULL");
  actionRow(body, "testAllEffects", "Testar todos os efeitos (simulações em 10 s)",
   "Roda na TV a sequência de demonstração de efeitos e ícones");
  actionRow(body, "cancelEffectsTest", "Cancelar teste de efeitos",
   "Para a sequência de demonstração na TV");
  switchRow(body, "globalM6IntroEnabled",
   "Abertura animada M6+ (vídeo 2)",
   "Desligada, o M6+ entra com a tarja clássica", true);
  enumRow(body, "brazilBannerModel", "Mapa da tarja Brasil",
   "Modelo do mapa na tarja de sismo no Brasil", true,
   new String[][]{
    {"Compacto", "2"}, {"Ampliado", "1"}},
   "2");
  enumRow(body, "seconds", "Duração da faixa",
   "Tempo base de exibição. Os tempos firmados por evento (Defesa Civil "
    + "cerca de 17 s, cell broadcast 20 s etc.) continuam valendo na TV", true,
   new String[][]{
    {"15 s", "15"}, {"20 s", "20"}, {"30 s", "30"},
    {"60 s", "60"}, {"90 s", "90"}, {"120 s", "120"}},
   "20");
  return (View) body.getParent();
 }

 private View group4() {
  LinearLayout body = groupCard("g4", "4 · SISMOLOGIA E TSUNAMI",
   "Aviso menor M5+, áreas monitoradas, replays, resumos e testes");
  switchRow(body, "targetAlerts",
   "Aviso menor · M5,0–5,9 raso nas áreas monitoradas",
   "Tarja menor de 15 s para M5,0–5,9 até 70 km nas áreas escolhidas", true);
  areasRow(body);
  actionRow(body, "replayRegionalM5", "Replay · Último aviso regional M5,0–5,9 (15 s)", null);
  infoRow(body, "Dados do último aviso regional", "info:lastTargetRegional");
  actionRow(body, "testRegionalM5", "Testar aviso menor M5+ (fictício, em 10 s)", null);
  actionRow(body, "replayTsunami", "Replay · Último aviso real de tsunami", null);
  actionRow(body, "replayM6", "Replay · Último sismo M6+ mundial (72 h)", null);
  actionRow(body, "replayBrazilQuake",
   "Replay · Último sismo no Brasil, qualquer magnitude (72 h)", null);
  actionRow(body, "biggestToday", "Maiores de hoje · parcial até agora",
   "Resumo sísmico do dia na TV");
  actionRow(body, "replayYesterdaySummary",
   "Replay · Resumo de ontem completo (6 s por sismo)", null);
  switchRow(body, "dailyAuto", "Resumo automático à meia-noite · horário de Brasília",
   "Resumo do dia encerrado, sozinho, à meia-noite", true);
  subHeading(body, "TESTES NA TV");
  actionRow(body, "testMapYelizovo", "Testar mapa na tarja · Yelizovo M6,7", null);
  actionRow(body, "testM6Intro", "Testar abertura M6+ · vídeo 2 (fictício, em 10 s)", null);
  actionRow(body, "testBrazilBanner", "Testar tarja do Brasil (simulação, 10 s)", null);
  actionRow(body, "testTsunamiRed", "Tsunami · alerta vermelho", "Simulação laboratório");
  actionRow(body, "testTsunamiOrange", "Tsunami · aviso laranja", null);
  actionRow(body, "testTsunamiYellow", "Tsunami · vigilância amarela", null);
  actionRow(body, "testTsunamiInfo", "Tsunami · boletim informativo", null);
  actionRow(body, "testTsunamiAll", "Tsunami · todos os níveis e encerramento",
   "Teste em sequência na TV");
  actionRow(body, "testQuakeTsunamiIndication",
   "3 · Testar sismo com indicação de tsunami (fictício)", null);
  actionRow(body, "testRevisionM72M69", "4 · Testar revisão M7,2 → M6,9 (fictícia)", null);
  actionRow(body, "testTsunami", "5 · Testar aviso de tsunami (fictício)", null);
  actionRow(body, "testTsunamiEnd", "6 · Testar encerramento de tsunami (fictício)", null);
  actionRow(body, "testTsunamiNoThreat", "Testar tsunami sem ameaça (dados fictícios)", null);
  actionRow(body, "testTsunamiFullSequence",
   "7 · Testar sequência completa em 10 segundos (fictícia)", null);
  return (View) body.getParent();
 }

 /** Áreas M5+ uma a uma, quando o estado da TV traz a lista. */
 private void areasRow(LinearLayout parent) {
  List<String[]> areas = parseAreas();
  subHeading(parent, "ÁREAS MONITORADAS PARA M5+");
  if (areas.isEmpty()) {
   noteRow(parent, "A TV não informou a lista de áreas nesta consulta. "
    + "Quando ela informar, cada área aparece aqui para ligar e desligar uma a uma.");
   return;
  }
  int on = 0;
  for (String[] area : areas) if ("1".equals(area[2])) on++;
  boolean expanded = !collapsed.contains("areas");
  Button toggle = button((expanded ? "▾ " : "▸ ") + "Escolher áreas monitoradas · "
   + on + " de " + areas.size() + " ligadas", () -> {
   if (expanded) collapsed.add("areas");
   else collapsed.remove("areas");
   rebuild();
  });
  toggle.setTag("tv-panel-areas-toggle");
  toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
  space(parent, toggle, 8);
  if (!expanded) return;
  for (String[] area : areas) {
   boolean value = "1".equals(area[2]);
   LinearLayout row = new LinearLayout(activity);
   row.setGravity(Gravity.CENTER_VERTICAL);
   row.setPadding(0, dp(5), 0, dp(5));
   parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
   LinearLayout column = labelColumn(row, area[1], null);
   boolean areaPending = (isPending("action:targetAreaOn")
     || isPending("action:targetAreaOff"))
    && area[1].equals(prefs.getString("pendingRawValue", ""));
   if (areaPending) {
    TextView badge = text("⏳ " + pendingText(), 13, AMBER, 3);
    space(column, badge, 4);
    pulse(badge);
   }
   Switch toggleSwitch = new Switch(activity);
   toggleSwitch.setChecked(value);
   toggleSwitch.setTag("tv-panel-targetArea-" + area[1]);
   toggleSwitch.setContentDescription("Área monitorada " + area[1]);
   styleSwitch(toggleSwitch);
   toggleSwitch.setEnabled(canSend());
   toggleSwitch.setOnCheckedChangeListener((view, checked) -> {
    if (checked != value) {
     send(checked ? "action:targetAreaOn" : "action:targetAreaOff", area[1],
      "Área M5+ · " + area[1], checked ? "ligada" : "desligada");
    }
   });
   row.addView(toggleSwitch);
  }
 }

 /** Aceita os formatos plausíveis da lista de áreas no estado da TV. */
 private List<String[]> parseAreas() {
  List<String[]> areas = new ArrayList<>();
  Iterator<String> stateKeys = state.keys();
  while (stateKeys.hasNext()) {
   String key = stateKeys.next();
   if (key.startsWith("targetArea:") && key.length() > "targetArea:".length()) {
    String name = key.substring("targetArea:".length());
    if (!name.matches("[0-9]+")) {
     areas.add(new String[]{name, name, boolValue(key, true) ? "1" : "0"});
    }
   }
  }
  if (!areas.isEmpty()) return areas;
  if (has("info:targetAreas")) {
   Object names = raw("info:targetAreas");
   List<String> labels = new ArrayList<>();
   if (names instanceof JSONArray) {
    JSONArray array = (JSONArray) names;
    for (int i = 0; i < array.length(); i++) {
     Object item = array.opt(i);
     if (item instanceof JSONObject) {
      labels.add(firstString((JSONObject) item, "label", "name", "cidade", "id"));
     } else {
      labels.add(array.optString(i));
     }
    }
   } else if (names instanceof String) {
    for (String name : ((String) names).split("[,;\n]")) {
     if (!name.trim().isEmpty()) labels.add(name.trim());
    }
   }
   for (int i = 0; i < labels.size(); i++) {
    String key = "targetArea:" + i;
    boolean enabled = has(key) ? boolValue(key, true) : true;
    String label = labels.get(i).isEmpty() ? "Área " + (i + 1) : labels.get(i);
    areas.add(new String[]{String.valueOf(i), label, enabled ? "1" : "0"});
   }
   if (!areas.isEmpty()) return areas;
  }
  String[] listKeys = {"targetAreas", "areasM5", "monitoredAreas", "targetAreaList"};
  for (String listKey : listKeys) {
   if (!has(listKey)) continue;
   Object value = raw(listKey);
   if (value instanceof JSONArray) {
    JSONArray array = (JSONArray) value;
    for (int i = 0; i < array.length(); i++) {
     Object item = array.opt(i);
     if (item instanceof JSONObject) {
      JSONObject object = (JSONObject) item;
      String id = firstString(object, "id", "key", "name", "label", "cidade");
      String label = firstString(object, "label", "name", "cidade", "id", "key");
      if (id.isEmpty()) continue;
      boolean enabled = true;
      for (String field : new String[]{"enabled", "on", "ativo", "ligada"}) {
       if (object.has(field)) {
        Object fieldValue = object.opt(field);
        enabled = fieldValue instanceof Boolean
         ? (Boolean) fieldValue : !"false".equalsIgnoreCase(String.valueOf(fieldValue));
        break;
       }
      }
      if (object.optBoolean("disabled")) enabled = false;
      areas.add(new String[]{id, label.isEmpty() ? id : label, enabled ? "1" : "0"});
     } else if (item instanceof String && !((String) item).isEmpty()) {
      areas.add(new String[]{(String) item, (String) item, "1"});
     }
    }
   } else if (value instanceof JSONObject) {
    JSONObject object = (JSONObject) value;
    Iterator<String> keys = object.keys();
    while (keys.hasNext()) {
     String id = keys.next();
     Object item = object.opt(id);
     boolean enabled = !(item instanceof Boolean) || (Boolean) item;
     String label = id;
     if (item instanceof JSONObject) {
      JSONObject entry = (JSONObject) item;
      label = firstString(entry, "label", "name", "cidade");
      if (label.isEmpty()) label = id;
      enabled = !entry.has("enabled") || entry.optBoolean("enabled");
     }
     areas.add(new String[]{id, label, enabled ? "1" : "0"});
    }
   }
   if (!areas.isEmpty()) return areas;
  }
  // Lista completa + desligadas, ou só as desligadas informadas.
  Set<String> disabled = new HashSet<>();
  if (has("disabledTargetAreas")) {
   Object value = raw("disabledTargetAreas");
   if (value instanceof JSONArray) {
    JSONArray array = (JSONArray) value;
    for (int i = 0; i < array.length(); i++) {
     String name = array.optString(i);
     if (!name.isEmpty()) disabled.add(name);
    }
   } else if (value instanceof String) {
    for (String name : ((String) value).split("[,;]")) {
     if (!name.trim().isEmpty()) disabled.add(name.trim());
    }
   }
  }
  if (has("targetAreaNames")) {
   Object value = raw("targetAreaNames");
   if (value instanceof JSONArray) {
    JSONArray array = (JSONArray) value;
    for (int i = 0; i < array.length(); i++) {
     String name = array.optString(i);
     if (!name.isEmpty()) {
      areas.add(new String[]{name, name, disabled.contains(name) ? "0" : "1"});
     }
    }
   }
  }
  if (areas.isEmpty()) {
   for (String name : disabled) areas.add(new String[]{name, name, "0"});
  }
  return areas;
 }

 private static String firstString(JSONObject object, String... fields) {
  for (String field : fields) {
   String value = object.optString(field);
   if (!value.isEmpty()) return value;
  }
  return "";
 }

 private View group5() {
  LinearLayout body = groupCard("g5", "5 · METEOROLOGIA, CHUVA E SATÉLITE",
   "Boletim da Liberdade, satélite, chuva e IA do tempo");
  switchRow(body, "weatherHourly",
   "Resumo do tempo na Liberdade · horas cheias; 00h05 à meia-noite",
   "Boletim e previsão premium de hora em hora", true);
  actionRow(body, "weatherNow", "Ver tempo · Liberdade · em 10 segundos",
   "Consulta manual na TV");
  switchRow(body, "weatherSatellite",
   "Satélite do Sudeste e monitor de tempestades do Brasil",
   "Imagem de satélite após o boletim, com monitor de tempestades", true);
  actionRow(body, "openSatelliteMap", "Mapa do satélite em tela cheia · consulta manual",
   "Visualizador Brasil/Sudeste (camada Radar/Satélite, Animar/Pausar, "
    + "Anterior/Próximo/Mais recente, Região, Previsão) fica na tela da TV, "
    + "no controle remoto");
  actionRow(body, "openSupercell", "Suspeita de supercélula · Brasil",
   "Abre na TV a tela experimental (Ao vivo / Triagem por modelo / "
    + "Radar + modelo / Replay histórico)");
  actionRow(body, "weatherAiNow", "IA meteorológica · entender e consultar agora",
   "Consulta manual à IA do tempo, na TV");
  enumRow(body, "rainMode", "Avisos de chuva na Liberdade", null, true,
   new String[][]{
    {"Desligado", "0"}, {"Só cartão", "1"}, {"Cartão com chuva", "2"}},
   "2");
  switchRow(body, "rainAlarmEnabled", "Alarme de chuva da Liberdade",
   "Aviso de chuva a caminho do ponto fixo da Liberdade, com distância, "
    + "intensidade e chegada estimada", true);
  enumRow(body, "previewRainStyle", "Estilo da prévia de chuva em tela inteira", null, true,
   new String[][]{
    {"Chuva no vidro", "0"}, {"Chuva na cena", "1"},
    {"Combinação · tela inteira", "2"}},
   "2");
  sliderRow(body, "previewRainLevel", "Intensidade visual da prévia de chuva", null,
   SliderKind.RAIN_LEVEL, 0, 3, 1, 2,
   new String[]{"Fraca", "Moderada", "Forte", "Tempestade"},
   new String[][]{{"0"}, {"1"}, {"2"}, {"3"}});
  actionRow(body, "testRainFullscreen", "Testar chuva em tela inteira · fictícia",
   "Abre a prévia na TV com o estilo e a intensidade escolhidos acima");
  actionRow(body, "testRainCard", "Testar cartão e chuva (fictício, em 10 s)", null);
  infoRow(body, "Estado do tempo", "info:weatherStatus");
  infoRow(body, "Estado da chuva", "info:rainStatus");
  infoRow(body, "Estado do alarme de chuva da Liberdade", "info:rainAlarmStatus");
  infoRow(body, "Estado do satélite", "info:satelliteStatus");
  infoRow(body, "Estado de tempestades", "info:stormStatus");
  return (View) body.getParent();
 }

 private View group6() {
  LinearLayout body = groupCard("g6", "6 · MERCADO",
   "Cotação do Brent e do dólar na TV");
  switchRow(body, "brentHourly",
   "Mostrar cotação do Brent de hora em hora · só durante o mercado aberto",
   "Card Brent e dólar aos 15 min de cada hora", true);
  actionRow(body, "testBrentCard", "Testar visual do card Brent (valores fictícios · 10 s)", null);
  actionRow(body, "brentNow", "Conferir cotação REAL do Brent agora",
   "Consulta manual na TV");
  infoRow(body, "Estado das cotações", "info:brentStatus");
  return (View) body.getParent();
 }

 private View group7() {
  LinearLayout body = groupCard("g7", "7 · SONS DOS AVISOS",
   "Liga e desliga, intensidade e som de cada categoria");
  switchRow(body, "sound", "Sons dos avisos ativados",
   "Sons diferentes por aviso, no volume de mídia da TV", true);
  sliderRow(body, "soundVolume", "Intensidade do aplicativo",
   "Volume dos sons dos avisos", SliderKind.PERCENT, 0, 100, 1, 85, null, null);
  actionRow(body, "restoreSoundVolume", "Restaurar padrão (85%)",
   "Volta a intensidade dos sons para 85% na TV");
  subHeading(body, "SOM POR CATEGORIA · OUVIR TESTA NA TV");
  soundCueRow(body, "soundCue_CIVIL_SEVERE", "Alerta Severo", "CIVIL_SEVERE");
  soundCueRow(body, "soundCue_CIVIL_EXTREME", "Alerta Extremo", "CIVIL_EXTREME");
  soundCueRow(body, "soundCue_EARTHQUAKE", "Sismo", "EARTHQUAKE");
  soundCueRow(body, "soundCue_REGIONAL", "Sismo regional M5+", "REGIONAL");
  soundCueRow(body, "soundCue_TSUNAMI", "Tsunami · aviso ativo", "TSUNAMI");
  soundCueRow(body, "soundCue_TSUNAMI_END", "Tsunami · informação / encerramento",
   "TSUNAMI_END");
  soundCueRow(body, "soundCue_SUMMARY", "Resumo sísmico diário", "SUMMARY");
  soundCueRow(body, "soundCue_RAIN", "Aviso de chuva", "RAIN");
  soundCueRow(body, "soundCue_WEATHER", "Boletim do tempo", "WEATHER");
  soundCueRow(body, "soundCue_MARKET", "Brent e dólar", "MARKET");
  infoRow(body, "Estado dos sons", "info:soundStatus");
  return (View) body.getParent();
 }

 private void soundCueRow(LinearLayout parent, String key, String label, String hearAction) {
  boolean present = has(key);
  boolean value = boolValue(key, true);
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(7), 0, dp(7));
  parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout column = labelColumn(row, label, missingNote(key).replace(" · ", ""));
  pendingBadge(column, key);
  String hearKey = "action:listenSound";
  boolean hearPending = isPending(hearKey)
   && hearAction.equals(prefs.getString("pendingRawValue", ""));
  Button hear = chip(hearPending ? "⏳ Ouvir" : "Ouvir", false);
  hear.setTag("tv-panel-" + hearKey + "-" + hearAction);
  hear.setEnabled(canSend());
  hear.setOnClickListener(view ->
   send(hearKey, hearAction, "Ouvir som · " + label, "tocar na TV"));
  LinearLayout.LayoutParams hearParams = new LinearLayout.LayoutParams(-2, -2);
  hearParams.setMarginEnd(dp(10));
  row.addView(hear, hearParams);
  Switch toggle = new Switch(activity);
  toggle.setChecked(value);
  toggle.setTag("tv-panel-" + key);
  toggle.setContentDescription("Som · " + label);
  styleSwitch(toggle);
  toggle.setEnabled(canSend() && present);
  toggle.setOnCheckedChangeListener((view, checked) -> {
   if (checked != value) {
    send(key, checked, "Som · " + label, checked ? "ligado" : "desligado");
   }
  });
  row.addView(toggle);
 }

 private View group8() {
  LinearLayout body = groupCard("g8", "8 · NARRAÇÃO · CENTRAL DE ÁUDIO",
   "Narração por tipo, frases fixas, locutor, resumo dinâmico e teste");
  switchRow(body, "newsNarration", "Narração dos avisos ao vivo",
   "Frases fixas faladas nos avisos", false);
  narrationReplayRow(body);
  subHeading(body, "NARRAÇÃO POR TIPO · CADA UM LIGA E DESLIGA SOZINHO");
  switchRow(body, "narrationTypeSevereExtreme",
   "Severo e extremo", "Defesa Civil, cell broadcast e CGE", true);
  switchRow(body, "narrationTypeEarthquake",
   "Sismo", "Inclui o resumo sísmico diário", true);
  switchRow(body, "narrationTypeTsunami", "Tsunami", null, true);
  switchRow(body, "narrationTypeTemperature",
   "Temperatura", "Inclui a previsão do tempo", true);
  switchRow(body, "narrationTypeMarket",
   "Cotações", "Brent e dólar", true);
  switchRow(body, "narrationTypeRainStorm",
   "Chuva e tempestades", "Inclui alarme da Liberdade e granizo", true);
  enumRow(body, "newsNarrationVoice", "Locutor das frases fixas",
   "Voz das 22 frases fixas", false,
   new String[][]{
    {"Thiago · Amazon Polly", "thiago", "Thiago"},
    {"Miro · Piper (uso não comercial)", "miro", "Miro"},
    {"Razo · Piper", "razo", "Razo"}},
   "thiago");
  String voice = currentVoiceId();
  String speedKey = narrationKey("narrationSpeed", voice);
  String volumeKey = narrationKey("narrationVolume", voice);
  sliderRow(body, speedKey, "Velocidade da voz fixa",
   "Do locutor atual (" + voiceLabel(voice) + "), de 0,70x a 1,30x",
   SliderKind.SPEED, 0.70, 1.30, 0.05, 0.90, null, null);
  sliderRow(body, volumeKey, "Volume da voz",
   "Do locutor atual (" + voiceLabel(voice) + ")",
   SliderKind.PERCENT, 0, 100, 1, 85, null, null);
  actionRow(body, "restoreNarrationDefaults", "Restaurar 1,00x e 85%",
   "Volta a velocidade e o volume do locutor atual na TV");
  switchRow(body, "newsNarrationSummary",
   "Resumo dinâmico após a frase fixa (voz neural Camila, Dora offline de reserva)",
   "A frase-resumo falada com cidade e valores; só fala com a narração ligada", true);
  switchRow(body, "narrationSummaryServer",
   "Voz neural do servidor (Camila); sem internet usa a Dora",
   "Desligado, o resumo usa só a Dora offline", true);
  sliderRow(body, "narrationSummarySpeed", "Velocidade do resumo",
   "De 0,70x a 1,10x", SliderKind.SPEED, 0.70, 1.10, 0.05, 0.90, null, null);
  phraseTestRow(body);
  infoRow(body, "Diagnóstico da narração", "info:narrationStatus");
  return (View) body.getParent();
 }

 private void narrationReplayRow(LinearLayout parent) {
  String key = "newsNarrationReplay";
  boolean present = has(key);
  boolean live = boolValue("newsNarration", false);
  boolean value = present ? boolValue(key, live) : live;
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(7), 0, dp(7));
  parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout column = labelColumn(row, "Narração dos replays",
   present ? "Frases fixas faladas nos replays"
    : "Segue a narração ao vivo até ser mexido aqui ou na TV");
  pendingBadge(column, key);
  Switch toggle = new Switch(activity);
  toggle.setChecked(value);
  toggle.setTag("tv-panel-" + key);
  toggle.setContentDescription("Narração dos replays");
  styleSwitch(toggle);
  toggle.setEnabled(canSend() && (present || has("newsNarration")));
  toggle.setOnCheckedChangeListener((view, checked) -> {
   if (checked != value) {
    send(key, checked, "Narração dos replays", checked ? "ligada" : "desligada");
   }
  });
  row.addView(toggle);
 }

 private String currentVoiceId() {
  String rawVoice = normalize(stringValue("newsNarrationVoice"));
  if (rawVoice.contains("miro")) return "miro";
  if (rawVoice.contains("razo")) return "razo";
  return "thiago";
 }

 private String voiceLabel(String voice) {
  if ("miro".equals(voice)) return "Miro";
  if ("razo".equals(voice)) return "Razo";
  return "Thiago";
 }

 /** Chave por locutor, aceitando a forma que a TV informar no estado. */
 private String narrationKey(String base, String voice) {
  String[] candidates = {
   base + "_" + stringValue("newsNarrationVoice"),
   base + "_" + voice,
   base + "_" + voiceLabel(voice),
   base};
  for (String candidate : candidates) {
   if (!candidate.endsWith("_") && has(candidate)) return candidate;
  }
  knownKeys.add(base + "_" + voice);
  return base + "_" + voice;
 }

 private void phraseTestRow(LinearLayout parent) {
  subHeading(parent, "TESTAR UMA DAS 22 FRASES");
  LinearLayout row = new LinearLayout(activity);
  row.setGravity(Gravity.CENTER_VERTICAL);
  space(parent, row, 8);
  Button previous = chip("◀", false);
  previous.setContentDescription("Frase anterior");
  previous.setOnClickListener(view -> {
   phraseIndex = phraseIndex <= 1 ? 22 : phraseIndex - 1;
   rebuild();
  });
  row.addView(previous);
  TextView label = text("Frase " + phraseIndex + " de 22", 16, TEXT, 2);
  String phraseText = narrationPhraseText(phraseIndex - 1);
  label.setGravity(Gravity.CENTER);
  row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
  Button next = chip("▶", false);
  next.setContentDescription("Próxima frase");
  next.setOnClickListener(view -> {
   phraseIndex = phraseIndex >= 22 ? 1 : phraseIndex + 1;
   rebuild();
  });
  row.addView(next);
  if (!phraseText.isEmpty()) {
   space(parent, text("“" + phraseText + "”", 15, CYAN, 6), 8);
  }
  String hearKey = "action:listenPhrase";
  boolean hearTvOnly = has(hearKey) && !boolValue(hearKey, true);
  Button hear = button(isPending(hearKey)
    ? "⏳ Aguardando a TV · Ouvir frase selecionada"
    : "Ouvir frase selecionada (" + phraseIndex + ")",
   () -> send(hearKey, String.valueOf(phraseIndex - 1),
    "Ouvir frase " + phraseIndex, "tocar na TV"));
  hear.setTag("tv-panel-" + hearKey);
  hear.setEnabled(canSend() && !hearTvOnly);
  hear.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
  space(parent, hear, 8);
  actionRow(parent, "stopPhraseTest", "Parar teste", null);
 }

 private String narrationPhraseText(int index) {
  if (!has("info:narrationPhrases")) return "";
  Object value = raw("info:narrationPhrases");
  if (value instanceof JSONArray) {
   JSONArray array = (JSONArray) value;
   return index >= 0 && index < array.length() ? array.optString(index) : "";
  }
  if (value instanceof String) {
   String[] parts = ((String) value).split("\n");
   return index >= 0 && index < parts.length ? parts[index].trim() : "";
  }
  return "";
 }

 private View group9() {
  LinearLayout body = groupCard("g9", "9 · DISPOSITIVOS E VOZ",
   "Alexa, Google Home e reconhecimento local");
  actionRow(body, "alexaCode", "Vincular Alexa · mostrar código de 6 dígitos",
   "O código aparece na tela da TV");
  actionRow(body, "googleHomeCode",
   "Vincular Google Home · gerar código de 6 dígitos",
   "O código aparece na tela da TV");
  infoRow(body, "Alexa vinculada", "info:alexaLinked");
  infoRow(body, "Estado da Alexa", "info:alexaStatus");
  infoRow(body, "Google Home vinculado", "info:googleHomeLinkStatus");
  actionRow(body, "checkGoogleHome", "Verificar se o Google Home está vinculado",
   "A verificação roda na TV; o resultado aparece no estado informado por ela");
  actionRow(body, "testSpeechRecognition",
   "🎙 Testar reconhecimento local do Android (pode abrir pesquisa)",
   "Teste do microfone local da TV");
  return (View) body.getParent();
 }

 private View group10() {
  LinearLayout body = groupCard("g10", "10 · SISTEMA E DIAGNÓSTICO",
   "Atualização, diagnóstico local e estado das fontes");
  actionRow(body, "checkUpdate", "Verificar atualização oficial",
   "Procura APK novo no canal oficial, na TV");
  infoRow(body, "Resultado da verificação de atualização", "info:updateStatus");
  infoRow(body, "Versão do Argos TV", "info:version");
  infoRow(body, "Código da versão do Argos TV", "info:versionCode");
  actionRow(body, "openDiagnostics", "Diagnóstico local · memória e desenho da tarja",
   "Baixar diagnóstico pelo celular (QR Code), diagnóstico anterior à "
    + "atualização, atualizar leitura salva, salvar em JSON e compartilhar "
    + "ficam na tela da TV");
  infoRow(body, "Diagnóstico local informado pela TV", "info:frameDiagnostics");
  infoRow(body, "Estado do sistema e das fontes", "info:systemStatus");
  infoRow(body, "Estado geral", "info:status");
  infoRow(body, "Saúde das fontes", "info:sourceHealth");
  infoRow(body, "Última consulta das fontes", "info:lastCheck");
  unknownStateRows(body);
  return (View) body.getParent();
 }

 /** Nenhum dado da TV fica escondido: chaves sem controle próprio aparecem. */
 private void unknownStateRows(LinearLayout parent) {
  List<String> unknown = new ArrayList<>();
  Iterator<String> keys = state.keys();
  while (keys.hasNext()) {
   String key = keys.next();
   if (!knownKeys.contains(key) && !state.isNull(key)) unknown.add(key);
  }
  if (unknown.isEmpty()) return;
  subHeading(parent, "OUTROS DADOS INFORMADOS PELA TV");
  int shown = 0;
  for (String key : unknown) {
   if (++shown > 80) {
    noteRow(parent, "E mais " + (unknown.size() - 80) + " dados informados pela TV.");
    break;
   }
   String value = String.valueOf(state.opt(key));
   if (value.length() > 300) value = value.substring(0, 300) + "…";
   space(parent, text(key + ": " + value, 13, MUTED, 10), 5);
  }
 }

 // ------------------------------------------------- visual (padrão do app)
 private int dp(int n) {
  return Math.round(n * activity.getResources().getDisplayMetrics().density);
 }

 private TextView text(String value, int size, int color, int maxLines) {
  TextView view = new TextView(activity);
  view.setText(value);
  view.setTextColor(color);
  view.setTextSize(size);
  view.setTypeface(size >= 17
   ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
  view.setFontFeatureSettings("tnum");
  view.setMaxLines(maxLines);
  view.setEllipsize(TextUtils.TruncateAt.END);
  view.setIncludeFontPadding(false);
  return view;
 }

 private GradientDrawable surface(int top, int bottom, int edge, int radius) {
  GradientDrawable shape =
   new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bottom});
  shape.setCornerRadius(dp(radius));
  if (edge != 0) shape.setStroke(dp(1), edge);
  return shape;
 }

 private GradientDrawable pill(int color) {
  GradientDrawable shape = new GradientDrawable();
  shape.setColor(color);
  shape.setCornerRadius(dp(14));
  return shape;
 }

 private android.graphics.drawable.Drawable glass() {
  return surface(0xff142936, 0xff0c1a25, 0xff293e49, 18);
 }

 private android.graphics.drawable.Drawable ripple(int color, boolean outline) {
  GradientDrawable shape = pill(color);
  if (outline) shape.setStroke(dp(1), 0xff244a62);
  return new RippleDrawable(ColorStateList.valueOf(0x5038bdf8), shape, pill(0xffffffff));
 }

 private LinearLayout card(LinearLayout page, String caption) {
  LinearLayout panel = new LinearLayout(activity);
  panel.setOrientation(LinearLayout.VERTICAL);
  panel.setBackground(glass());
  if (page != null) {
   LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
   params.bottomMargin = dp(16);
   page.addView(panel, params);
  }
  TextView heading = text(caption, 12, AMBER, 3);
  heading.setLetterSpacing(0.06f);
  heading.setPadding(dp(16), dp(16), dp(16), 0);
  heading.setAccessibilityHeading(true);
  panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
  return panel;
 }

 private LinearLayout section(LinearLayout card) {
  LinearLayout body = new LinearLayout(activity);
  body.setOrientation(LinearLayout.VERTICAL);
  body.setPadding(dp(16), dp(12), dp(16), dp(16));
  card.addView(body, new LinearLayout.LayoutParams(-1, -2));
  return body;
 }

 private void space(LinearLayout parent, View child, int margin) {
  LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
  params.topMargin = dp(margin);
  parent.addView(child, params);
 }

 private Button button(String value, Runnable action) {
  Button button = new Button(activity);
  button.setText(value);
  button.setAllCaps(false);
  button.setTextSize(15);
  button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
  button.setTextColor(new ColorStateList(
   new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
   new int[]{0xffa6b2ba, TEXT}));
  button.setMinHeight(dp(48));
  button.setMinimumHeight(dp(48));
  button.setPadding(dp(10), dp(8), dp(10), dp(8));
  android.graphics.drawable.StateListDrawable states =
   new android.graphics.drawable.StateListDrawable();
  states.addState(new int[]{-android.R.attr.state_enabled},
   surface(0xff1b2731, 0xff17222b, 0xff32404b, 12));
  states.addState(new int[]{android.R.attr.state_focused},
   surface(0xff264553, 0xff132d3a, CYAN, 12));
  states.addState(new int[]{android.R.attr.state_selected},
   surface(0xff32444b, 0xff26343b, AMBER, 12));
  states.addState(new int[]{}, surface(0xff1a303e, 0xff11232f, 0xff344b58, 12));
  button.setStateListAnimator(null);
  button.setBackground(new RippleDrawable(
   ColorStateList.valueOf(0x3c9ed7e7), states, pill(0xffffffff)));
  button.setOnClickListener(view -> action.run());
  return button;
 }
}
