package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Shares local decorations with other Likgram users through the Likgram server. */
public class LikgramSync {

    private static final String SERVER = "https://hermes-wb-1.tailcec2fb.ts.net:8443";
    private static final String BOT = "LikgramBot";

    private static final ScheduledExecutorService queue = Executors.newSingleThreadScheduledExecutor();

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("local_premium_emoji", Context.MODE_PRIVATE);
    }

    private static String token(long selfId) {
        return prefs().getString("token_" + selfId, null);
    }

    private static final class Reply {
        int code;
        JSONObject body;
    }

    private static Reply call(String method, String path, String token, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVER + path).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestMethod(method);
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.toString().getBytes("UTF-8"));
                }
            }
            Reply reply = new Reply();
            reply.code = c.getResponseCode();
            if (reply.code == 200) {
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[2048];
                    int n;
                    while ((n = in.read(buffer)) > 0) bytes.write(buffer, 0, n);
                    reply.body = new JSONObject(bytes.toString("UTF-8"));
                }
            }
            return reply;
        } finally {
            c.disconnect();
        }
    }

    /** Uploads the current account's choices. Asks to connect first if needed. */
    public static void changed(long selfId) {
        if (token(selfId) == null) {
            askConnect(selfId);
            return;
        }
        queue.execute(() -> push(selfId));
    }

    private static void push(long selfId) {
        try {
            String token = token(selfId);
            if (token == null) return;
            JSONObject body = new JSONObject();
            if (prefs().contains("status_" + selfId)) {
                body.put("status", prefs().getLong("status_" + selfId, 0));
            }
            String colors = prefs().getString("color_" + selfId, null);
            if (colors != null) {
                String[] p = colors.split(":");
                body.put("name_color", Integer.parseInt(p[0]));
                body.put("name_emoji", Long.parseLong(p[1]));
                body.put("profile_color", Integer.parseInt(p[2]));
                body.put("profile_emoji", Long.parseLong(p[3]));
            }
            if (call("PUT", "/me", token, body).code == 401) {
                prefs().edit().remove("token_" + selfId).apply();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** Called when a profile page opens. */
    public static void profileOpened(int account, long userId) {
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (userId <= 0 || selfId == 0) return;
        if (userId == selfId) {
            if (token(selfId) == null && !prefs().getBoolean("asked_" + selfId, false)) {
                askConnect(selfId);
            }
            return;
        }
        String token = token(selfId);
        if (token == null) return;
        queue.execute(() -> {
            try {
                Reply reply = call("GET", "/users?ids=" + userId, token, null);
                if (reply.code == 401) {
                    prefs().edit().remove("token_" + selfId).apply();
                }
                if (reply.body == null) return;
                JSONObject d = reply.body.optJSONObject(String.valueOf(userId));
                if (d == null) return;
                SharedPreferences.Editor editor = prefs().edit();
                if (!d.isNull("status")) editor.putLong("rstatus_" + userId, d.getLong("status"));
                if (!d.isNull("profile_color")) {
                    editor.putString("rcolor_" + userId, d.optInt("name_color", -1) + ":" + d.optLong("name_emoji", 0)
                            + ":" + d.optInt("profile_color", -1) + ":" + d.optLong("profile_emoji", 0));
                }
                editor.apply();
                AndroidUtilities.runOnUIThread(() -> {
                    TLRPC.User user = MessagesController.getInstance(account).getUser(userId);
                    LocalPremiumEmoji.applyStatus(user);
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
                });
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private static void askConnect(long selfId) {
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment fragment = LaunchActivity.getLastFragment();
            if (fragment == null || fragment.getParentActivity() == null) return;
            prefs().edit().putBoolean("asked_" + selfId, true).apply();
            AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
            builder.setTitle("Hubungkan ke server Likgram?");
            builder.setMessage("Status dan warna lu akan terlihat oleh pengguna Likgram lain. Server menyimpan ID Telegram, status, dan warna. Tekan Start di @" + BOT + " untuk membuktikan akun ini milik lu.");
            builder.setNegativeButton("Nanti", null);
            builder.setPositiveButton("Hubungkan", (dialog, which) -> connect(selfId));
            builder.show();
        });
    }

    private static void connect(long selfId) {
        queue.execute(() -> {
            try {
                Reply reply = call("POST", "/auth/start", null, new JSONObject());
                if (reply.body == null) {
                    toast("Server Likgram tidak bisa dihubungi");
                    return;
                }
                String code = reply.body.getString("code");
                String secret = reply.body.getString("secret");
                AndroidUtilities.runOnUIThread(() -> {
                    BaseFragment fragment = LaunchActivity.getLastFragment();
                    if (fragment != null && fragment.getParentActivity() != null) {
                        Browser.openUrl(fragment.getParentActivity(), "https://t.me/" + BOT + "?start=" + code);
                    }
                });
                poll(selfId, secret, 0);
            } catch (Exception e) {
                FileLog.e(e);
                toast("Server Likgram tidak bisa dihubungi");
            }
        });
    }

    private static void poll(long selfId, String secret, int attempt) {
        if (attempt >= 100) return;
        queue.schedule(() -> {
            try {
                Reply reply = call("POST", "/auth/poll", null, new JSONObject().put("secret", secret));
                if (reply.code == 404) return;
                if (reply.body != null && reply.body.has("token")) {
                    // Only accept a login confirmed by this same account.
                    if (reply.body.getLong("user_id") != selfId) {
                        toast("Start ditekan dari akun lain");
                        return;
                    }
                    prefs().edit().putString("token_" + selfId, reply.body.getString("token")).apply();
                    toast("Terhubung ke server Likgram");
                    push(selfId);
                    return;
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            poll(selfId, secret, attempt + 1);
        }, 3, TimeUnit.SECONDS);
    }

    private static void toast(String text) {
        AndroidUtilities.runOnUIThread(() -> android.widget.Toast.makeText(ApplicationLoader.applicationContext, text, android.widget.Toast.LENGTH_SHORT).show());
    }
}
