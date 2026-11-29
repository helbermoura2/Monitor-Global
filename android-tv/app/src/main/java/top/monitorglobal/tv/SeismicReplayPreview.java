package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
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
    private static final int III_COLOR = 0xb54f97e2;
    private static final int IV_COLOR = 0xc66ad7ed;
    private static final float PLAYBACK_SPEED = 3f;

    static void show(Activity activity) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 28), dp(activity, 16), dp(activity, 28), dp(activity, 12));
        root.setBackgroundColor(0xff030405);
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        root.addView(header);
        ImageView brand = new ImageView(activity);
        brand.setImageResource(R.drawable.ic_monitor);
        header.addView(brand, new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)));
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(activity, 10), 0, 0, 0);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        addText(titles, "ARGOS ORBIS", 22, 0xffe0be85);
        addText(titles, "REPLAY SÍSMICO  ·  TESTE", 14, 0xffaab3bf);

        LinearLayout body = new LinearLayout(activity);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, 0, 1);
        bodyParams.topMargin = dp(activity, 12);
        root.addView(body, bodyParams);
        ReplayMap map = new ReplayMap(activity);
        map.setBackground(surface(activity, 0xff0a1621, 0xff364457));
        map.setClipToOutline(true);
        body.addView(map, new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 10));
        panel.setBackground(surface(activity, 0xff0e1219, 0xff34373e));
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(dp(activity, 240), -1);
        panelParams.leftMargin = dp(activity, 12);
        body.addView(panel, panelParams);
        addText(panel, "MAGNITUDE", 13, 0xffb6beca);
        addText(panel, "M6,7", 40, 0xffe0be85).setTypeface(Typeface.DEFAULT_BOLD);
        addText(panel, "Yelizovo, Rússia", 22, Color.WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        addText(panel, "28/11/2026 · 10:15 BRT", 15, 0xffc0c8d1);
        addText(panel, "Profundidade de 191 km", 15, 0xffc0c8d1);
        TextView clock = addText(panel, "Preparando replay…", 21, Color.WHITE);
        clock.setPadding(0, dp(activity, 12), 0, 0);
        TextView status = addText(panel, "Carregando modelo", 14, 0xffb6beca);
        addText(panel, "Intensidade estimada · MMI", 14, 0xffb6beca);
        addText(panel, "●  III · Fraco", 14, III_COLOR | 0xff000000);
        addText(panel, "●  IV · Leve", 14, IV_COLOR | 0xff000000);

        LinearLayout controls = new LinearLayout(activity);
        controls.setGravity(android.view.Gravity.END);
        root.addView(controls);
        Button restart = action(controls, "Recomeçar");
        restart.setEnabled(false);
        restart.setOnClickListener(view -> map.startAt(0));
        Button skip = action(controls, "Ir à pintura");
        skip.setEnabled(false);
        skip.setOnClickListener(view -> map.startAt(map.firstArrival()));
        Button close = action(controls, "Fechar");
        close.setOnClickListener(view -> dialog.dismiss());
        dialog.setContentView(root);
        dialog.setOnDismissListener(unused -> map.stop());
        dialog.show();
        close.requestFocus();
        map.prepare(clock, status, restart, skip);
    }

    private static TextView addText(LinearLayout root, String label, int size, int color) {
        TextView text = new TextView(root.getContext());
        text.setText(label);
        text.setTextSize(size);
        text.setTextColor(color);
        root.addView(text);
        return text;
    }

    private static GradientDrawable surface(Context context, int fill, int border) {
        GradientDrawable surface = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{fill, 0xff050609});
        surface.setCornerRadius(dp(context, 11));
        surface.setStroke(dp(context, 1), border);
        return surface;
    }

    private static Button action(LinearLayout row, String title) {
        Context context = row.getContext();
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(0xfff2eee8);
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        button.setPadding(dp(context, 15), 0, dp(context, 15), 0);
        button.setMinHeight(dp(context, 42));
        button.setBackground(surface(context, 0xff17191e, 0xff414149));
        button.setOnFocusChangeListener((view, focused) -> view.setBackground(surface(context,
                focused ? 0xff39291a : 0xff17191e, focused ? 0xffe0be85 : 0xff414149)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(dp(context, 8), dp(context, 7), 0, 0);
        row.addView(button, params);
        return button;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class ReplayMap extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path coastline = new Path();
        private final Path front = new Path();
        private final MapFrame frame = new MapFrame(147, 170, 48, 59.34);
        private final SatelliteImage satellite = new SatelliteImage();
        private final Handler main = new Handler(Looper.getMainLooper());
        private final RectF area = new RectF();
        private final RectF imageArea = new RectF();
        private Bitmap image;
        private TextView clock, status;
        private long startedAt;
        private int shownSecond = -1;
        private float[] radii;
        private float[] bandExtents;
        private volatile boolean stopped;
        private float scaleX, scaleY;

        ReplayMap(Context context) {
            super(context);
        }

        void prepare(TextView clock, TextView status, Button restart, Button skip) {
            this.clock = clock;
            this.status = status;
            Context app = getContext().getApplicationContext();
            new Thread(() -> {
                try (InputStream asset = app.getAssets().open("maps/yelizovo-intensity.json")) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[1024];
                    int count;
                    while ((count = asset.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    JSONObject fixture = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                    float[] samples = readSamples(fixture.getJSONArray("samples"));
                    JSONArray bands = fixture.getJSONArray("bands");
                    float[] extents = {(float) bands.getDouble(0), (float) bands.getDouble(1)};
                    float[][] land = MapInset.land(app);
                    main.post(() -> {
                        if (stopped) return;
                        buildCoastline(land);
                        radii = samples;
                        bandExtents = extents;
                        restart.setEnabled(true);
                        skip.setEnabled(true);
                        startAt(0);
                    });
                    Bitmap basemap = satellite.load(frame);
                    if (basemap != null) main.post(() -> {
                        if (stopped) basemap.recycle();
                        else {
                            image = basemap;
                            invalidate();
                        }
                    });
                } catch (Exception failure) {
                    main.post(() -> {
                        if (!stopped) status.setText("Modelo do teste indisponível.");
                    });
                }
            }, "tv-seismic-preview").start();
        }

        private static float[] readSamples(JSONArray values) throws Exception {
            if (values.length() < 2 || values.length() > 151) throw new IllegalArgumentException("Duração inválida");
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

        int firstArrival() {
            for (int second = 0; second < radii.length; second++) {
                if (Float.isFinite(radii[second])) return second;
            }
            return 0;
        }

        void startAt(int second) {
            startedAt = SystemClock.elapsedRealtime() - Math.round(second * 1000 / PLAYBACK_SPEED);
            shownSecond = -1;
            invalidate();
        }

        void stop() {
            stopped = true;
            satellite.close();
            if (image != null) {
                image.recycle();
                image = null;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xff08121c);
            if (radii == null || stopped) return;

            int end = radii.length - 1;
            float time = Math.min(end, (SystemClock.elapsedRealtime() - startedAt) * PLAYBACK_SPEED / 1000f);
            boolean animations = ValueAnimator.areAnimatorsEnabled();
            float displayTime = animations ? time : end;
            // Match geographic scale at the epicenter so a circular front
            // does not stretch with the aspect ratio of the television.
            double ratio = (frame.east - frame.west) * Math.cos(Math.toRadians(LATITUDE))
                    / (frame.north - frame.south);
            float width = (float) Math.min(getWidth(), getHeight() * ratio);
            float height = (float) (width / ratio);
            area.set((getWidth() - width) / 2, (getHeight() - height) / 2,
                    (getWidth() + width) / 2, (getHeight() + height) / 2);
            scaleX = width / 310f;
            scaleY = height / 150f;
            canvas.save();
            canvas.clipRect(area);
            canvas.translate(area.left, area.top);
            paint.setStyle(Paint.Style.FILL);
            if (image != null) {
                paint.setFilterBitmap(true);
                imageArea.set(0, 0, width, height);
                canvas.drawBitmap(image, null, imageArea, paint);
            } else {
                canvas.save();
                canvas.scale(scaleX, scaleY);
                paint.setColor(0xff242e37);
                canvas.drawPath(coastline, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(.4f);
                paint.setColor(0xff465463);
                canvas.drawPath(coastline, paint);
                canvas.restore();
            }
            float reached = radiusAt(radii, displayTime);
            if (Float.isFinite(reached)) {
                int land = canvas.save();
                canvas.scale(scaleX, scaleY);
                canvas.clipPath(coastline);
                canvas.scale(1 / scaleX, 1 / scaleY);
                drawBand(canvas, Math.min(reached, bandExtents[0]), III_COLOR);
                drawBand(canvas, Math.min(reached, bandExtents[1]), IV_COLOR);
                canvas.restoreToCount(land);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffe0be85);
            float x = frame.x(LONGITUDE) * scaleX, y = frame.y(LATITUDE) * scaleY;
            canvas.drawCircle(x, y, dp(getContext(), 5), paint);
            paint.setColor(Color.WHITE);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(dp(getContext(), 15));
            paint.setShadowLayer(dp(getContext(), 3), 0, 0, Color.BLACK);
            canvas.drawText("Epicentro", x + dp(getContext(), 10), y - dp(getContext(), 8), paint);
            paint.setTextSize(dp(getContext(), 11));
            canvas.drawText(image != null ? "Cartografia Esri" : "Cartografia Natural Earth",
                    dp(getContext(), 8), height - dp(getContext(), 8), paint);
            paint.clearShadowLayer();
            canvas.restore();

            int second = (int) displayTime;
            if (second != shownSecond) {
                shownSecond = second;
                String stage = second == end ? "Área estimada · quadro final" : Float.isNaN(reached)
                        ? "Tremor ainda não chegou à superfície pelo modelo" : "Pintando a intensidade em terra";
                clock.setText(String.format(Locale.ROOT, "+%02d s  ·  3×", second));
                status.setText(stage);
            }
            if (animations && time < end) postInvalidateDelayed(40);
        }

        private static float radiusAt(float[] samples, float time) {
            int current = (int) time;
            float first = samples[current];
            if (current == samples.length - 1 || !Float.isFinite(first)) return first;
            float next = samples[current + 1];
            return Float.isFinite(next) ? first + (next - first) * (time - current) : first;
        }

        private void drawBand(Canvas canvas, float radius, int color) {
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
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(front, paint);
        }
    }
}
