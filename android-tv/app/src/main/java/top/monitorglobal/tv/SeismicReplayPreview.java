package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;

/** Isolated remote-control preview, using the site's IASP91 samples for a 191 km source. */
final class SeismicReplayPreview {
    private static final double LATITUDE = 53.67;
    private static final double LONGITUDE = 158.22;
    private static final int SECONDS = 53;
    private static final int P_COLOR = 0xffa5e6ff;
    private static final int S_COLOR = 0xffe0dcff;

    static void show(Activity activity) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 28), dp(activity, 16), dp(activity, 28), dp(activity, 12));
        root.setBackgroundColor(0xff071522);
        addText(root, "TESTE DE REPLAY  ·  YELIZOVO, RÚSSIA  ·  M6,7", 26, Color.WHITE);
        addText(root, "28/11/2026 · 10:15 BRT   |   Profundidade de 191 km", 18, 0xffbbcad9);
        ReplayMap map = new ReplayMap(activity);
        root.addView(map, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView status = addText(root, "Carregando a reprodução…", 18, Color.WHITE);
        LinearLayout controls = new LinearLayout(activity);
        root.addView(controls);
        Button restart = new Button(activity);
        restart.setText("Recomeçar");
        restart.setEnabled(false);
        restart.setOnClickListener(view -> map.restart());
        controls.addView(restart);
        Button close = new Button(activity);
        close.setText("Fechar");
        close.setOnClickListener(view -> dialog.dismiss());
        controls.addView(close);
        dialog.setContentView(root);
        dialog.setOnDismissListener(unused -> map.stop());
        dialog.show();
        close.requestFocus();
        map.prepare(status, restart);
    }

    private static TextView addText(LinearLayout root, String label, int size, int color) {
        TextView text = new TextView(root.getContext());
        text.setText(label);
        text.setTextSize(size);
        text.setTextColor(color);
        root.addView(text);
        return text;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class ReplayMap extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path coastline = new Path();
        private final Path front = new Path();
        private final MapFrame frame = new MapFrame(147, 170, 48, 59.34);
        private TextView status;
        private long startedAt;
        private int shownSecond = -1;
        private float[][] radii;
        private boolean stopped;
        private float scaleX, scaleY;

        ReplayMap(Context context) {
            super(context);
        }

        void prepare(TextView status, Button restart) {
            this.status = status;
            Context app = getContext().getApplicationContext();
            new Thread(() -> {
                try (InputStream asset = app.getAssets().open("maps/yelizovo-waves.json")) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[1024];
                    int count;
                    while ((count = asset.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    JSONObject fixture = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                    float[][] samples = {readSamples(fixture.getJSONArray("p")), readSamples(fixture.getJSONArray("s"))};
                    float[][] land = MapInset.land(app);
                    post(() -> {
                        if (stopped) return;
                        buildCoastline(land);
                        radii = samples;
                        restart.setEnabled(true);
                        restart();
                    });
                } catch (Exception failure) {
                    post(() -> {
                        if (!stopped) status.setText("Modelo do teste indisponível.");
                    });
                }
            }, "tv-seismic-preview").start();
        }

        private static float[] readSamples(JSONArray values) throws Exception {
            if (values.length() != SECONDS + 1) throw new IllegalArgumentException("Duração inválida");
            float[] result = new float[values.length()];
            Arrays.fill(result, Float.NaN);
            for (int i = 0; i < result.length; i++) {
                if (!values.isNull(i)) result[i] = (float) values.getDouble(i);
            }
            return result;
        }

        private void buildCoastline(float[][] land) {
            for (float[] ring : land) {
                if (ring.length < 6) continue;
                float minX = Float.POSITIVE_INFINITY;
                float maxX = Float.NEGATIVE_INFINITY;
                float minY = Float.POSITIVE_INFINITY;
                float maxY = Float.NEGATIVE_INFINITY;
                Path path = new Path();
                for (int i = 0; i < ring.length; i += 2) {
                    float x = frame.x(ring[i]);
                    float y = frame.y(ring[i + 1]);
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    if (i == 0 || Math.abs(x - frame.x(ring[i - 2])) > 310) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                if (maxX >= 0 && minX <= 310 && maxY >= 0 && minY <= 150) {
                    path.close();
                    coastline.addPath(path);
                }
            }
        }

        void restart() {
            startedAt = SystemClock.elapsedRealtime();
            shownSecond = -1;
            invalidate();
        }

        void stop() {
            stopped = true;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xff0b273b);
            if (radii == null || stopped) return;

            float time = Math.min(SECONDS, (SystemClock.elapsedRealtime() - startedAt) / 1000f);
            boolean animations = ValueAnimator.areAnimatorsEnabled();
            float displayTime = animations ? time : SECONDS;
            scaleX = getWidth() / 310f;
            scaleY = getHeight() / 150f;
            canvas.save();
            canvas.scale(scaleX, scaleY);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff315345);
            canvas.drawPath(coastline, paint);
            canvas.restore();
            drawWave(canvas, radiusAt(radii[0], displayTime), P_COLOR);
            drawWave(canvas, radiusAt(radii[1], displayTime), S_COLOR);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(frame.x(LONGITUDE) * scaleX, frame.y(LATITUDE) * scaleY,
                    dp(getContext(), 5), paint);

            int second = (int) displayTime;
            if (second != shownSecond) {
                shownSecond = second;
                String stage = second == SECONDS ? "Quadro final" : Float.isNaN(radii[0][second])
                        ? "Aguardando a chegada estimada à superfície" : "Ondas estimadas";
                status.setText(String.format(Locale.ROOT, "+%02d s  ·  %s  |  P azul-claro  ·  S lilás",
                        second, stage));
            }
            if (animations && time < SECONDS) postInvalidateDelayed(40);
        }

        private static float radiusAt(float[] samples, float time) {
            int current = (int) time;
            float first = samples[current];
            if (current == SECONDS || !Float.isFinite(first)) return first;
            float next = samples[current + 1];
            return Float.isFinite(next) ? first + (next - first) * (time - current) : first;
        }

        private void drawWave(Canvas canvas, float radius, int color) {
            if (!Float.isFinite(radius)) return;
            front.reset();
            double lat = Math.toRadians(LATITUDE);
            double angular = radius / 6379.0;
            for (int point = 0; point < 90; point++) {
                double azimuth = point * Math.PI / 45;
                double y = Math.asin(Math.sin(lat) * Math.cos(angular)
                        + Math.cos(lat) * Math.sin(angular) * Math.cos(azimuth));
                double x = LONGITUDE + Math.toDegrees(Math.atan2(Math.sin(azimuth) * Math.sin(angular)
                        * Math.cos(lat), Math.cos(angular) - Math.sin(lat) * Math.sin(y)));
                float screenX = frame.x(x) * scaleX;
                float screenY = frame.y(Math.toDegrees(y)) * scaleY;
                if (point == 0) front.moveTo(screenX, screenY);
                else front.lineTo(screenX, screenY);
            }
            front.close();
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(getContext(), 2));
            canvas.drawPath(front, paint);
        }
    }
}
