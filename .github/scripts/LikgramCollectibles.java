package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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
        "AURORA", "NOVA", "PRISM", "ONYX", "SOLAR", "NEBULA", "ORBIT", "ECLIPSE"
    };
    private static final String[] RARITY = {
        "LEGENDARY", "EPIC", "EPIC", "RARE", "RARE", "RARE", "COMMON", "COMMON"
    };
    private static final int[] A = {
        0xFF6D45FF, 0xFF176B9C, 0xFFB13C91, 0xFF202536,
        0xFFB56B22, 0xFF493A88, 0xFF176C68, 0xFF343B51
    };
    private static final int[] B = {
        0xFFFFC86B, 0xFF66E5FF, 0xFFFF9BCB, 0xFF8797B8,
        0xFFFFE69A, 0xFFC2A2FF, 0xFF7EE8B8, 0xFFB4C5E8
    };
    // Bentuk lambang tiap gift: jumlah ujung dan dalamnya lekukan.
    private static final int[] POINTS = {4, 5, 6, 3, 8, 6, 12, 4};
    private static final float[] INNER = {1f, .45f, 1f, 1f, .55f, .55f, 1f, .35f};

    private static final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path path = new Path();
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
            editor.putString("gift_" + userId, gift.optInt("kind", -1) + ":" + gift.optInt("serial", 0));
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
        for (int i = 0; i < mine.length(); i++) {
            JSONObject gift = mine.optJSONObject(i);
            if (gift.optLong("id") == data.optLong("shown")) shown = gift;
        }
        remember(selfId, shown);
    }

    /** {kind, serial} or null. */
    private static int[] shown(long userId) {
        String value = prefs().getString("gift_" + userId, null);
        if (value == null) return null;
        String[] parts = value.split(":");
        int kind = Integer.parseInt(parts[0]);
        return kind < 0 || kind >= NAMES.length ? null : new int[]{kind, Integer.parseInt(parts[1])};
    }

    public static int shownKey(long userId) {
        int[] gift = shown(userId);
        return gift == null ? 0 : gift[0] * 1000000 + gift[1] + 1;
    }

    public static String label(long userId) {
        int[] gift = shown(userId);
        return gift == null ? null : NAMES[gift[0]] + " #" + gift[1];
    }

    private static void symbol(Canvas canvas, Paint paint, int kind, float cx, float cy, float r) {
        path.reset();
        int steps = POINTS[kind] * 2;
        for (int i = 0; i < steps; i++) {
            double angle = Math.PI * i / POINTS[kind] - Math.PI / 2;
            float d = i % 2 == 0 ? r : INNER[kind] == 1f ? r * (float) Math.cos(Math.PI / POINTS[kind]) : r * INNER[kind];
            float x = cx + (float) Math.cos(angle) * d, y = cy + (float) Math.sin(angle) * d;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        canvas.drawPath(path, paint);
    }

    /** Patterned profile background behind the photo. */
    public static void drawBackground(Canvas canvas, long userId, int width, int height, View avatar, int nameColor, float alpha) {
        int[] gift = shown(userId);
        if (gift == null || avatar == null || alpha <= 0 || width == 0 || height <= 0) return;
        int id = gift[0];
        float cx = avatar.getX() + avatar.getWidth() * avatar.getScaleX() / 2f;
        float cy = avatar.getY() + avatar.getHeight() * avatar.getScaleY() / 2f;
        // Warna mengikuti warna nama supaya nama tetap terbaca di tema terang dan gelap.
        boolean lightText = AndroidUtilities.computePerceivedBrightness(nameColor) > .6f;
        int inner = lightText ? A[id] : ColorUtils.blendARGB(B[id], Color.WHITE, .4f);
        int outer = lightText ? ColorUtils.blendARGB(A[id], Color.BLACK, .55f) : ColorUtils.blendARGB(A[id], Color.WHITE, .8f);
        String key = id + ":" + lightText + ":" + width;
        if (!key.equals(gradientKey)) {
            gradientKey = key;
            gradient = new RadialGradient(0, 0, width * .75f, inner, outer, Shader.TileMode.CLAMP);
        }
        int a = (int) (255 * Math.min(1f, alpha));
        canvas.save();
        canvas.clipRect(0, 0, width, height);
        canvas.translate(cx, cy);
        bg.setStyle(Paint.Style.FILL);
        bg.setShader(gradient);
        bg.setAlpha(a);
        canvas.drawRect(-cx, -cy, width - cx, height - cy, bg);
        bg.setShader(null);
        bg.setColor(lightText ? B[id] : A[id]);
        int[] counts = {6, 10, 14};
        float[] radius = {72, 118, 168};
        int[] strength = {110, 75, 45};
        for (int ring = 0; ring < counts.length; ring++) {
            bg.setAlpha((int) (strength[ring] * Math.min(1f, alpha)));
            for (int i = 0; i < counts[ring]; i++) {
                double angle = 2 * Math.PI * i / counts[ring] + ring * .35;
                symbol(canvas, bg, id, (float) Math.cos(angle) * AndroidUtilities.dp(radius[ring]),
                        (float) Math.sin(angle) * AndroidUtilities.dp(radius[ring]) * .72f, AndroidUtilities.dp(9 - ring));
            }
        }
        canvas.restore();
    }

    /** Ring and badge of the shown gift over the profile photo. */
    public static void draw(Canvas canvas, Paint paint, long userId, float cx, float cy, float radius) {
        int[] gift = shown(userId);
        if (gift == null) return;
        int id = gift[0];
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(3f, radius * 0.075f));
        paint.setShader(new LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius,
                new int[]{A[id], B[id], A[id]}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        float x = cx + radius * .68f, y = cy + radius * .68f;
        paint.setColor(A[id]);
        canvas.drawCircle(x, y, radius * .27f, paint);
        paint.setColor(B[id]);
        symbol(canvas, paint, id, x, y, radius * .18f);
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
                    builder.setItems(new CharSequence[]{on ? "Lepas dari profil" : "Pajang di profil"}, (d, w) ->
                            action(context, selfId, 0, "/gifts/show", json("id", on ? 0 : id, null, 0), on ? "Gift dilepas" : "Gift dipajang"));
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
            symbol(c, p, kind, AndroidUtilities.dp(48), h / 2f, AndroidUtilities.dp(26));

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
