package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ui.ActionBar.AlertDialog;

import java.util.Locale;

/** Free, original Likgram profile collectibles. No blockchain, wallet, or resale. */
public final class LikgramCollectibles {
    private LikgramCollectibles() {}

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

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("likgram_collectibles", Context.MODE_PRIVATE);
    }

    private static boolean owned(int id) {
        return prefs().getBoolean("owned_" + id, true);
    }

    private static int equipped(long userId) {
        return prefs().getInt("equipped_" + userId, -1);
    }

    public static void open(Context context, long userId) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(8));

        TextView heading = new TextView(context);
        heading.setText("LIKGRAM  /  COLLECTIBLES");
        heading.setTextColor(0xFFF4F6FF);
        heading.setTextSize(16);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(heading, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(34)));

        TextView sub = new TextView(context);
        sub.setText("Koleksi digital orisinal • Gratis • Bukan NFT blockchain");
        sub.setTextColor(0xFF9BA8C2);
        sub.setTextSize(11);
        root.addView(sub, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(30)));

        ScrollView scroll = new ScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        int current = equipped(userId);
        for (int i = 0; i < NAMES.length; i++) {
            final int item = i;
            CollectibleCard card = new CollectibleCard(context, i, current == i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(112));
            lp.bottomMargin = AndroidUtilities.dp(10);
            list.addView(card, lp);
            card.setOnClickListener(v -> {
                prefs().edit().putInt("equipped_" + userId, item).apply();
                open(context, userId);
            });
        }
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(440)));

        AlertDialog dialog = new AlertDialog.Builder(context)
            .setTitle("Koleksi profil Likgram")
            .setView(root)
            .setNegativeButton("Tutup", (d, w) -> {})
            .create();
        dialog.show();
    }

    /** Draws the equipped collectible as a premium-style profile ring. */
    public static void draw(Canvas canvas, Paint paint, long userId, float cx, float cy, float radius) {
        int id = equipped(userId);
        if (id < 0 || id >= NAMES.length || !owned(id)) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(3f, radius * 0.075f));
        paint.setShader(new LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius,
                new int[]{A[id], B[id], A[id]}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(B[id]);
        float dot = Math.max(2f, radius * 0.07f);
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI * i / 2 - Math.PI / 4;
            canvas.drawCircle(cx + (float)Math.cos(angle) * radius,
                    cy + (float)Math.sin(angle) * radius, dot, paint);
        }
    }

    private static final class CollectibleCard extends View {
        private final int id;
        private final boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        CollectibleCard(Context context, int id, boolean selected) {
            super(context);
            this.id = id;
            this.selected = selected;
            setClickable(true);
            setContentDescription(NAMES[id] + ", " + RARITY[id] + (selected ? ", dipakai" : ", ketuk untuk memakai"));
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight(), r = AndroidUtilities.dp(15);
            rect.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, h, new int[]{A[id], 0xFF111827, 0xFF090D18}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(AndroidUtilities.dp(selected ? 2 : 1));
            p.setColor(selected ? B[id] : 0x557F91B5);
            c.drawRoundRect(rect, r, r, p);

            float cx = AndroidUtilities.dp(57), cy = h / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x337FFFFFF);
            c.drawCircle(cx, cy, AndroidUtilities.dp(37), p);
            p.setShader(new LinearGradient(cx - 30, cy - 30, cx + 30, cy + 30, A[id], B[id], Shader.TileMode.CLAMP));
            Path gem = new Path();
            gem.moveTo(cx, cy - AndroidUtilities.dp(27));
            gem.lineTo(cx + AndroidUtilities.dp(23), cy);
            gem.lineTo(cx, cy + AndroidUtilities.dp(27));
            gem.lineTo(cx - AndroidUtilities.dp(23), cy);
            gem.close();
            c.drawPath(gem, p);
            p.setShader(null);

            p.setColor(Color.WHITE);
            p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            p.setTextSize(AndroidUtilities.dp(14));
            c.drawText(NAMES[id], AndroidUtilities.dp(112), AndroidUtilities.dp(39), p);
            p.setTextSize(AndroidUtilities.dp(9));
            p.setColor(B[id]);
            c.drawText(RARITY[id], AndroidUtilities.dp(112), AndroidUtilities.dp(57), p);
            p.setTextSize(AndroidUtilities.dp(10));
            p.setColor(0xFFB6C1D5);
            c.drawText(String.format(Locale.US, "LIKGRAM  •  SERIES %03d", 101 + id), AndroidUtilities.dp(112), AndroidUtilities.dp(79), p);
            p.setTextSize(AndroidUtilities.dp(9));
            p.setColor(selected ? 0xFF9FFFC8 : 0xFFE0E7F4);
            c.drawText(selected ? "DIPAKAI  ✓" : "KETUK UNTUK PAKAI", Math.max(AndroidUtilities.dp(112), w - AndroidUtilities.dp(126)), AndroidUtilities.dp(98), p);
        }
    }
}
