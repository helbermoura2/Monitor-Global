package top.monitorglobal.tv;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Relógio exato das tarjas do celular, igual ao da TV.
 *
 * Causa provada do atraso (foto do Helber em 2026-12-31 às
 * 04h09, temperatura das 04h00 aparecendo nove minutos
 * depois): o produtor do celular acordava só por
 * JobScheduler — job periódico de 15 min com flex de 5 min e
 * cadeia de minimumLatency de 60 s. JobScheduler é inexato
 * por desenho: o Android agrupa e adia jobs conforme standby
 * do aplicativo e doze, então "daqui a 60 s" pode virar
 * vários minutos. Na TV, o MonitorService é serviço em
 * primeiro plano com Handler marcado para o instante exato
 * do slot (WeatherForecast.delay/BrentQuote.delay), por isso
 * lá a tarja entra na hora.
 *
 * Todos os slots da TV caem em virada de minuto — temperatura
 * de hora em hora (:00, 00h05), cotações no minuto 15,
 * previsão 11h30/23h45, resumo à meia-noite — e as consultas
 * Defesa Civil/CGE/tempestade têm cadência de 1/3/5 min.
 * Então um alarme exato na virada de cada minuto iguala
 * todas as rotas de uma vez. Com a tela ligada assistindo ao
 * Mosaico o alarme dispara no instante; em doze o Android
 * limita alarmes exatos que furam o doze, e aí vale a rede
 * de segurança do job periódico, sem marcar slot nem dedupe
 * antes da exibição confirmada — nada se perde nem repete.
 */
public final class PhoneTvAlertsAlarm extends BroadcastReceiver {
    static final String ACTION =
            "top.monitorglobal.tv.TARJAS_NA_HORA";
    static final String EXTRA_BRIEF = "brief";

    /** Próxima virada de minuto, sempre no futuro. */
    static long nextMinute(long now) {
        return (now / 60_000L + 1L) * 60_000L;
    }

    private static PendingIntent pending(Context context,
                                         boolean brief) {
        Intent intent = new Intent(context,
                PhoneTvAlertsAlarm.class).setAction(ACTION);
        if (brief) intent.putExtra(EXTRA_BRIEF, true);
        return PendingIntent.getBroadcast(context,
                brief ? 271133 : 271132, intent,
                PendingIntent.FLAG_IMMUTABLE
                        | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Agenda o despertar exato da próxima virada de minuto. */
    static void scheduleNext(Context context) {
        scheduleAt(context, nextMinute(System.currentTimeMillis()),
                false);
    }

    /** Agenda despertar exato num instante de slot. */
    static void scheduleAt(Context context, long at, boolean brief) {
        AlarmManager alarms = context.getSystemService(
                AlarmManager.class);
        if (alarms == null) return;
        PendingIntent target = pending(context, brief);
        try {
            if (Build.VERSION.SDK_INT < 31
                    || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, at, target);
            } else {
                // Sem permissão de alarme exato: o mais perto
                // que o Android deixa, sem fingir exatidão.
                alarms.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, at, target);
            }
        } catch (SecurityException denied) {
            alarms.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, at, target);
        }
    }

    @Override public void onReceive(Context context,
                                    Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            // Jobs não persistidos morriam no reinício e nada
            // acordava até abrir o aplicativo: religa tudo.
            PhoneTvAlertsJob.sync(context);
            PhoneWeatherBriefJob.sync(context);
            return;
        }
        // Reagenda antes de trabalhar: a cadeia nunca morre
        // mesmo se uma consulta travar ou falhar.
        scheduleNext(context);
        boolean brief = intent != null
                && intent.getBooleanExtra(EXTRA_BRIEF, false);
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                if (brief) PhoneWeatherBriefJob.runNow(context);
                PhoneTvAlertsJob.runNow(context);
            } catch (Exception ignored) {
                // Fonte falhando nunca vira estado inventado;
                // a próxima virada de minuto tenta de novo.
            } finally {
                result.finish();
            }
        }, "argos-tarjas-alarme").start();
    }
}
