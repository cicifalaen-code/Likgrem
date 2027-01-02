package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.BitmapDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.text.style.ImageSpan;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Cells.TextInfoPrivacyCell;

/** Developer label and original profile photo frames, drawn only by Likgram. */
public class LikgramDecor {

    private static final long[] DEVELOPERS = {8703184146L, 1415784822L};
    private static final String[] NAMES = {"Tanpa bingkai", "Biru Likgram", "Neon", "Senja", "Es", "Emas", "Pelangi"};
    private static final int[][] COLORS = {
            null,
            {0xFF2F6BFF, 0xFF9CC2FF, 0xFF2F6BFF},
            {0xFFFF2BD6, 0xFF00F0FF, 0xFFFF2BD6},
            {0xFFFF8A3D, 0xFF8B3DFF, 0xFFFF8A3D},
            {0xFFFFFFFF, 0xFF7FD8FF, 0xFFFFFFFF},
            {0xFFB8860B, 0xFFFFE58A, 0xFFB8860B},
            {0xFFFF3B30, 0xFFFFCC00, 0xFF34C759, 0xFF007AFF, 0xFFAF52DE, 0xFFFF3B30},
    };

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("local_premium_emoji", Context.MODE_PRIVATE);
    }

    private static boolean isDeveloper(long userId) {
        for (long id : DEVELOPERS) {
            if (id == userId) return true;
        }
        return false;
    }

    /** Fills the note under the profile info. Returns false if there is nothing to add. */
    public static boolean bind(TextInfoPrivacyCell cell, long userId, int account) {
        long selfId = UserConfig.getInstance(account).getClientUserId();
        boolean self = userId == selfId;
        boolean canSend = !self && LikgramCollectibles.isMember(userId);
        String gift = LikgramCollectibles.label(userId);
        if (userId <= 0 || !self && !isDeveloper(userId) && !canSend) return false;
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (isDeveloper(userId)) {
            BitmapDrawable logo = logo();
            if (logo != null) {
                text.append("x");
                text.setSpan(new ImageSpan(logo), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.append(" ");
            }
            text.append("Akun ini milik developer Likgram.");
        }
        if (gift != null) {
            if (text.length() > 0) text.append("\n\n");
            text.append("Gift dipajang: ").append(gift);
        }
        if (canSend) {
            if (text.length() > 0) text.append("\n\n");
            int sendFrom = text.length();
            text.append("Kirim gift  ✦");
            text.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    LikgramCollectibles.open(widget.getContext(), account, userId);
                }
            }, sendFrom, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (self) {
            if (text.length() > 0) text.append("\n\n");
            int from = text.length();
            text.append("Pilih bingkai Likgram");
            text.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    choose(widget.getContext(), selfId);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    super.updateDrawState(ds);
                    ds.setUnderlineText(true);
                }
            }, from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append("\n");
            int collectiblesFrom = text.length();
            text.append("Buka gift Likgram  ✦");
            text.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    LikgramCollectibles.open(widget.getContext(), account, 0);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    super.updateDrawState(ds);
                    ds.setUnderlineText(true);
                    ds.setColor(0xFF8CB8FF);
                }
            }, collectiblesFrom, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        cell.setFixedSize(0);
        cell.setText(text);
        return true;
    }

    private static BitmapDrawable logo() {
        Context context = ApplicationLoader.applicationContext;
        Bitmap bg = BitmapFactory.decodeResource(context.getResources(), R.drawable.likgram_bg);
        Bitmap fg = BitmapFactory.decodeResource(context.getResources(), R.drawable.likgram_fg);
        if (bg == null || fg == null) return null;
        int size = AndroidUtilities.dp(18);
        // Launcher layers are 108 wide with the visible part in the middle 72.
        int pad = size / 4;
        Rect target = new Rect(-pad, -pad, size + pad, size + pad);
        Bitmap square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(square);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(bg, null, target, paint);
        canvas.drawBitmap(fg, null, target, paint);
        Bitmap round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        paint.setShader(new BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(round).drawCircle(size / 2f, size / 2f, size / 2f, paint);
        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), round);
        drawable.setBounds(0, 0, size, size);
        return drawable;
    }

    private static void choose(Context context, long selfId) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Bingkai Likgram");
        builder.setItems(NAMES, (dialog, which) -> {
            prefs().edit().putInt("frame_" + selfId, which).apply();
            LikgramSync.changed(selfId);
        });
        builder.show();
    }


    /** Ring over the edge of the profile photo. */
    public static class FrameView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final org.telegram.ui.ProfileActivity profile;
        private final int account;
        private int lastGift;

        public FrameView(Context context, org.telegram.ui.ProfileActivity profile, int account) {
            super(context);
            this.profile = profile;
            this.account = account;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // Animasi hanya berjalan cepat selama ada gift yang dipajang.
            postInvalidateDelayed(lastGift != 0 ? 50 : 1000);
            long userId = profile.likgramUserId();
            int giftKey = LikgramCollectibles.shownKey(userId);
            if (giftKey != 0 || lastGift != 0) {
                lastGift = giftKey;
                profile.likgramRefreshHeader();
            }
            // Hidden while the photo is expanded to full width.
            if (userId <= 0 || getWidth() == 0 || getWidth() > AndroidUtilities.dp(160)) return;
            boolean self = userId == UserConfig.getInstance(account).getClientUserId();
            int frame = prefs().getInt((self ? "frame_" : "rframe_") + userId, 0);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float collectibleRadius = Math.min(cx, cy) - AndroidUtilities.dp(2);
            LikgramCollectibles.draw(canvas, paint, userId, cx, cy, collectibleRadius);
            if (frame <= 0 || frame >= COLORS.length) return;
            float width = getWidth() * 0.065f;
            float radius = Math.min(cx, cy) - width / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            paint.setShader(new SweepGradient(cx, cy, COLORS[frame], null));
            paint.setPathEffect(frame == 4 ? new DashPathEffect(new float[]{radius * 0.35f, radius * 0.1f}, 0) : null);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setPathEffect(null);
            if (frame == 2) {
                paint.setStrokeWidth(width / 3f);
                canvas.drawCircle(cx, cy, radius - width, paint);
            }
            if (frame == 5) {
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI * i / 4;
                    canvas.drawCircle(cx + (float) Math.cos(angle) * radius, cy + (float) Math.sin(angle) * radius, width * 0.7f, paint);
                }
            }
        }
    }
}
