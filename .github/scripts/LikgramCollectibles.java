package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

/** Likgram gifts: limited serial numbers kept on the Likgram server. No blockchain, wallet, or money. */
public final class LikgramCollectibles {
    private LikgramCollectibles() {}

    // Urutan harus sama dengan SUPPLY di server/likgram_server.py.
    private static final String[] NAMES = {
        "MAHKOTA", "ASTRO BEAR", "ROKET", "HATI API", "NAGA", "PLANET", "KUE", "MAWAR"
    };
    private static final String[] RARITY = {
        "LEGENDARY", "EPIC", "EPIC", "RARE", "RARE", "RARE", "COMMON", "COMMON"
    };
    private static final int[] A = {
        0xFF5B3BD6, 0xFF1F4E8C, 0xFF8A4B1F, 0xFFA32626,
        0xFF1F6B45, 0xFF1D3C78, 0xFFA8486E, 0xFF7A1F35
    };
    private static final int[] B = {
        0xFFFFC86B, 0xFF8FD3FF, 0xFFFFD27A, 0xFFFF9A5C,
        0xFF9BF08A, 0xFFFFE08A, 0xFFFFC4DA, 0xFFFF8FA3
    };
    // Lembar animasi: 36 frame @192px, 6 kolom, 12 fps (lihat .github/gifts).
    private static final int[] SHEETS = {
        R.drawable.likgram_gift_0, R.drawable.likgram_gift_1, R.drawable.likgram_gift_2, R.drawable.likgram_gift_3,
        R.drawable.likgram_gift_4, R.drawable.likgram_gift_5, R.drawable.likgram_gift_6, R.drawable.likgram_gift_7
    };
    private static final int FRAMES = 36, COLUMNS = 6, FRAME_MS = 83;
    private static final android.util.LruCache<Integer, Bitmap> sheets = new android.util.LruCache<>(6);
    private static final java.util.HashSet<Integer> loading = new java.util.HashSet<>();

    private static final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Rect source = new Rect();
    private static final RectF target = new RectF();
    private static RadialGradient gradient;
    private static String gradientKey;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("likgram_collectibles", Context.MODE_PRIVATE);
    }

    /** Remembers what a user shows. gift is null when nothing is shown. */
    public static void remember(long userId, JSONObject gift) {
        SharedPreferences.Editor editor = prefs().edit();
        if (gift == null) {
            editor.remove("gift_" + userId);
        } else {
            editor.putString("gift_" + userId, gift.optInt("kind", -1) + ":" + gift.optInt("serial", 0) + ":" + gift.optInt("bg", 1));
        }
        editor.apply();
    }

    public static void rememberMember(long userId) {
        prefs().edit().putBoolean("member_" + userId, true).apply();
    }

    public static boolean isMember(long userId) {
        return prefs().getBoolean("member_" + userId, false);
    }

    public static void rememberOwn(long selfId, JSONObject data) {
        JSONArray mine = data.optJSONArray("mine");
        if (mine == null) return;
        JSONObject shown = null;
        int bgChoice = data.optInt("bg", 1);
        for (int i = 0; i < mine.length(); i++) {
            JSONObject gift = mine.optJSONObject(i);
            if (gift.optLong("id") == data.optLong("shown")) {
                shown = gift;
                try {
                    shown.put("bg", bgChoice);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        }
        remember(selfId, shown);
    }

    /** {kind, serial, background} or null. */
    private static int[] shown(long userId) {
        String value = prefs().getString("gift_" + userId, null);
        if (value == null) return null;
        String[] parts = value.split(":");
        int kind = Integer.parseInt(parts[0]);
        if (kind < 0 || kind >= NAMES.length) return null;
        return new int[]{kind, Integer.parseInt(parts[1]), parts.length > 2 ? Integer.parseInt(parts[2]) : 1};
    }

    public static int shownKey(long userId) {
        int[] gift = shown(userId);
        return gift == null ? 0 : (gift[0] * 1000000 + gift[1] + 1) * 2 + gift[2];
    }

    public static String label(long userId) {
        int[] gift = shown(userId);
        return gift == null ? null : NAMES[gift[0]] + " #" + gift[1];
    }

    /** Decoded off the UI thread; null until ready. */
    private static Bitmap sheet(int kind) {
        Bitmap bitmap = sheets.get(kind);
        if (bitmap == null && loading.add(kind)) {
            Utilities.globalQueue.postRunnable(() -> {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                Bitmap decoded = BitmapFactory.decodeResource(ApplicationLoader.applicationContext.getResources(), SHEETS[kind], options);
                AndroidUtilities.runOnUIThread(() -> {
                    loading.remove(kind);
                    if (decoded != null) sheets.put(kind, decoded);
                });
            });
        }
        return bitmap;
    }

    /** Draws one animation frame (frame < 0 means the current one). */
    private static void gift(Canvas canvas, int kind, int frame, float cx, float cy, float size, int alpha) {
        Bitmap bitmap = sheet(kind);
        if (bitmap == null) return;
        if (frame < 0) frame = (int) (SystemClock.uptimeMillis() / FRAME_MS % FRAMES);
        int side = bitmap.getWidth() / COLUMNS;
        int x = frame % COLUMNS * side, y = frame / COLUMNS * side;
        source.set(x, y, x + side, y + side);
        target.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        image.setAlpha(alpha);
        canvas.drawBitmap(bitmap, source, target, image);
    }

    /** Patterned background (optional) and the large animated gift beside the photo. */
    public static void drawBackground(Canvas canvas, long userId, int width, int height, View avatar, int nameColor, float alpha) {
        int[] shown = shown(userId);
        if (shown == null || avatar == null || width == 0 || height <= 0) return;
        // Memudar saat header ditutup atau foto diperbesar.
        float fade = Math.min(1f, alpha) * Math.max(0f, Math.min(1f, (height - AndroidUtilities.dp(150)) / (float) AndroidUtilities.dp(70)));
        float avatarWidth = avatar.getWidth() * avatar.getScaleX();
        if (fade <= 0 || avatarWidth > AndroidUtilities.dp(170)) return;
        int id = shown[0];
        float cx = avatar.getX() + avatarWidth / 2f;
        float cy = avatar.getY() + avatar.getHeight() * avatar.getScaleY() / 2f;
        canvas.save();
        canvas.clipRect(0, 0, width, height);
        if (shown[2] == 1) {
            // Warna mengikuti warna nama supaya nama tetap terbaca di tema terang dan gelap.
            boolean lightText = AndroidUtilities.computePerceivedBrightness(nameColor) > .6f;
            int inner = lightText ? A[id] : ColorUtils.blendARGB(B[id], Color.WHITE, .4f);
            int outer = lightText ? ColorUtils.blendARGB(A[id], Color.BLACK, .55f) : ColorUtils.blendARGB(A[id], Color.WHITE, .8f);
            String key = id + ":" + lightText + ":" + width;
            if (!key.equals(gradientKey)) {
                gradientKey = key;
                gradient = new RadialGradient(0, 0, width * .75f, inner, outer, Shader.TileMode.CLAMP);
            }
            canvas.save();
            canvas.translate(cx, cy);
            bg.setShader(gradient);
            bg.setAlpha((int) (255 * fade));
            canvas.drawRect(-cx, -cy, width - cx, height - cy, bg);
            bg.setShader(null);
            canvas.restore();
            int[] counts = {6, 10, 14};
            float[] radius = {76, 124, 172};
            int[] strength = {90, 60, 38};
            double turn = SystemClock.uptimeMillis() % 60000 / 60000.0 * 2 * Math.PI;
            for (int ring = 0; ring < counts.length; ring++) {
                for (int i = 0; i < counts[ring]; i++) {
                    double angle = 2 * Math.PI * i / counts[ring] + ring * .35 + (ring % 2 == 0 ? turn : -turn);
                    gift(canvas, id, 0, cx + (float) Math.cos(angle) * AndroidUtilities.dp(radius[ring]),
                            cy + (float) Math.sin(angle) * AndroidUtilities.dp(radius[ring]) * .72f,
                            AndroidUtilities.dp(24 - ring * 3), (int) (strength[ring] * fade));
                }
            }
        }
        float bob = (float) Math.sin(SystemClock.uptimeMillis() / 500.0) * AndroidUtilities.dp(3);
        gift(canvas, id, -1, cx + AndroidUtilities.dp(108), cy + bob, AndroidUtilities.dp(84), (int) (255 * fade));
        canvas.restore();
    }

    /** Turning ring over the profile photo. */
    public static void draw(Canvas canvas, Paint paint, long userId, float cx, float cy, float radius) {
        int[] shown = shown(userId);
        if (shown == null) return;
        int id = shown[0];
        double angle = SystemClock.uptimeMillis() % 4000 / 4000.0 * 2 * Math.PI;
        float dx = (float) Math.cos(angle) * radius, dy = (float) Math.sin(angle) * radius;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(3f, radius * 0.075f));
        paint.setShader(new LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy,
                new int[]{A[id], B[id], A[id]}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    /** targetId 0 shows the own collection, otherwise picks a gift to send to that user. */
    public static void open(Context context, int account, long targetId) {
        long selfId = UserConfig.getInstance(account).getClientUserId();
        LikgramSync.gifts(selfId, "GET", "/gifts", null, data -> show(context, selfId, targetId, data));
    }

    private static void action(Context context, long selfId, long targetId, String path, JSONObject body, String done) {
        LikgramSync.gifts(selfId, "POST", path, body, data -> {
            LikgramSync.toast(done);
            show(context, selfId, targetId, data);
        });
    }

    private static JSONObject json(String name, long value, String name2, long value2) {
        try {
            JSONObject body = new JSONObject().put(name, value);
            if (name2 != null) body.put(name2, value2);
            return body;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static TextView heading(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(Theme.getColor(Theme.key_dialogTextGray));
        view.setTextSize(13);
        view.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8));
        return view;
    }

    private static void show(Context context, long selfId, long targetId, JSONObject data) {
        JSONArray mine = data.optJSONArray("mine");
        JSONArray left = data.optJSONArray("left");
        if (mine == null || left == null) return;
        rememberOwn(selfId, data);

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), AndroidUtilities.dp(8));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list);
        LinearLayout root = new LinearLayout(context);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(440)));
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(targetId == 0 ? "Gift Likgram" : "Pilih gift untuk dikirim")
                .setView(root)
                .setNegativeButton("Tutup", null)
                .create();

        list.addView(heading(context, mine.length() == 0 ? "Belum punya gift."
                : targetId == 0 ? "Punyaku. Buka profil teman untuk mengirim." : "Punyaku"));
        for (int i = 0; i < mine.length(); i++) {
            JSONObject gift = mine.optJSONObject(i);
            int kind = gift.optInt("kind", -1);
            if (kind < 0 || kind >= NAMES.length) continue;
            long id = gift.optLong("id");
            int serial = gift.optInt("serial");
            boolean on = id == data.optLong("shown");
            add(context, list, new Card(context, kind, "#" + serial, on ? "DIPAJANG ✓" : targetId == 0 ? "ATUR" : "KIRIM", on), v -> {
                dialog.dismiss();
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                builder.setTitle(NAMES[kind] + " #" + serial);
                if (targetId == 0) {
                    CharSequence[] choices = on ? new CharSequence[]{"Pakai latar gift", "Tanpa latar gift", "Lepas dari profil"}
                            : new CharSequence[]{"Pakai latar gift", "Tanpa latar gift"};
                    builder.setItems(choices, (d, w) ->
                            action(context, selfId, 0, "/gifts/show", json("id", w == 2 ? 0 : id, "bg", w == 0 ? 1 : 0),
                                    w == 2 ? "Gift dilepas" : "Gift dipajang"));
                } else {
                    builder.setMessage("Kirim gift ini? Setelah dikirim, gift jadi milik penerima.");
                    builder.setPositiveButton("Kirim", (d, w) ->
                            action(context, selfId, targetId, "/gifts/send", json("id", id, "to", targetId), "Gift terkirim"));
                }
                builder.setNegativeButton("Batal", null);
                builder.show();
            });
        }

        if (targetId == 0) {
            int wait = data.optInt("wait");
            list.addView(heading(context, wait > 0 ? "Ambil lagi sekitar " + ((wait + 3599) / 3600) + " jam lagi."
                    : "Ambil gratis, 1 gift per hari."));
            for (int i = 0; i < NAMES.length && i < left.length(); i++) {
                int kind = i;
                int stock = left.optInt(i);
                add(context, list, new Card(context, kind, "sisa " + stock, stock > 0 ? wait > 0 ? "" : "AMBIL" : "HABIS", false), v -> {
                    if (stock <= 0 || wait > 0) return;
                    dialog.dismiss();
                    action(context, selfId, 0, "/gifts/claim", json("kind", kind, null, 0), "Dapat " + NAMES[kind]);
                });
            }
        }
        dialog.show();
    }

    private static void add(Context context, LinearLayout list, Card card, View.OnClickListener listener) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(96));
        lp.bottomMargin = AndroidUtilities.dp(10);
        list.addView(card, lp);
        card.setOnClickListener(listener);
    }

    private static final class Card extends View {
        private final int kind;
        private final String detail, state;
        private final boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        Card(Context context, int kind, String detail, String state, boolean selected) {
            super(context);
            this.kind = kind;
            this.detail = detail;
            this.state = state;
            this.selected = selected;
            setContentDescription(NAMES[kind] + ", " + RARITY[kind] + ", " + detail + ", " + state);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = AndroidUtilities.dp(15);
            rect.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, h, new int[]{A[kind], 0xFF111827, 0xFF090D18}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, p);
            p.setShader(null);
            if (selected) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(AndroidUtilities.dp(2));
                p.setColor(B[kind]);
                c.drawRoundRect(rect, r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(B[kind]);
            gift(c, kind, -1, AndroidUtilities.dp(46), h / 2f, AndroidUtilities.dp(76), 255);
            postInvalidateDelayed(FRAME_MS);

            float x = AndroidUtilities.dp(92);
            p.setColor(Color.WHITE);
            p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            p.setTextSize(AndroidUtilities.dp(14));
            c.drawText(NAMES[kind], x, AndroidUtilities.dp(32), p);
            p.setTextSize(AndroidUtilities.dp(10));
            p.setColor(B[kind]);
            c.drawText(RARITY[kind], x, AndroidUtilities.dp(50), p);
            p.setColor(0xFFB6C1D5);
            c.drawText(detail, x, AndroidUtilities.dp(72), p);
            p.setColor(selected ? 0xFF9FFFC8 : 0xFFE0E7F4);
            c.drawText(state, w - p.measureText(state) - AndroidUtilities.dp(14), AndroidUtilities.dp(72), p);
        }
    }
}
