package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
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
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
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
            if (reply.code == 200 || reply.code == 409) {
                try (InputStream in = reply.code == 200 ? c.getInputStream() : c.getErrorStream()) {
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

    public interface GiftCallback {
        void run(JSONObject data);
    }

    /** Calls a gift endpoint and hands the reply to the UI thread. Asks to connect first if needed. */
    public static void gifts(long selfId, String method, String path, JSONObject body, GiftCallback callback) {
        if (token(selfId) == null) {
            askConnect(selfId);
            return;
        }
        queue.execute(() -> {
            try {
                Reply reply = call(method, path, token(selfId), body);
                if (reply.code == 200 && reply.body != null) {
                    AndroidUtilities.runOnUIThread(() -> callback.run(reply.body));
                } else if (reply.code == 401) {
                    prefs().edit().remove("token_" + selfId).apply();
                    askConnect(selfId);
                } else {
                    toast(reply.code == 409 && reply.body != null ? reply.body.optString("error") : "Gagal, coba lagi");
                }
            } catch (Exception e) {
                FileLog.e(e);
                toast("Server Likgram tidak bisa dihubungi");
            }
        });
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
            if (prefs().contains("frame_" + selfId)) {
                body.put("frame", prefs().getInt("frame_" + selfId, 0));
            }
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
            if (token(selfId) != null) {
                queue.execute(() -> {
                    try {
                        Reply reply = call("GET", "/gifts", token(selfId), null);
                        if (reply.body != null) LikgramCollectibles.rememberOwn(selfId, reply.body);
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                });
            }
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
                if (d.optBoolean("member")) {
                    LikgramCollectibles.rememberMember(userId);
                    LikgramCollectibles.remember(userId, d.optJSONObject("gift"));
                }
                SharedPreferences.Editor editor = prefs().edit();
                if (!d.isNull("status")) editor.putLong("rstatus_" + userId, d.getLong("status"));
                if (!d.isNull("frame")) editor.putInt("rframe_" + userId, d.getInt("frame"));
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

    // --- Status dan warna semua pengguna Likgram, untuk daftar chat ---

    private static volatile long nextRefresh;

    /** Cheap to call often: does real work at most every five minutes. */
    public static void refreshAll() {
        long now = System.currentTimeMillis();
        if (now < nextRefresh) return;
        nextRefresh = now + 300_000;
        queue.schedule(() -> {
            try {
                int account = UserConfig.selectedAccount;
                long selfId = UserConfig.getInstance(account).getClientUserId();
                String token = token(selfId);
                if (token == null) {
                    nextRefresh = System.currentTimeMillis() + 15_000;
                    return;
                }
                Reply reply = call("GET", "/members", token, null);
                if (reply.body == null) return;
                JSONArray ids = reply.body.getJSONArray("ids");
                for (int start = 0; start < ids.length(); start += 100) {
                    StringBuilder list = new StringBuilder();
                    for (int i = start; i < Math.min(start + 100, ids.length()); i++) {
                        if (ids.getLong(i) != selfId) list.append(ids.getLong(i)).append(',');
                    }
                    Reply users = call("GET", "/users?ids=" + list, token, null);
                    if (users.body != null) store(account, users.body);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }, 3, TimeUnit.SECONDS);
    }

    private static void store(int account, JSONObject all) throws Exception {
        SharedPreferences.Editor editor = prefs().edit();
        ArrayList<Long> changed = new ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String id = it.next();
            JSONObject d = all.getJSONObject(id);
            if (!d.isNull("status")) editor.putLong("rstatus_" + id, d.getLong("status"));
            if (!d.isNull("frame")) editor.putInt("rframe_" + id, d.getInt("frame"));
            if (!d.isNull("profile_color")) {
                editor.putString("rcolor_" + id, d.optInt("name_color", -1) + ":" + d.optLong("name_emoji", 0)
                        + ":" + d.optInt("profile_color", -1) + ":" + d.optLong("profile_emoji", 0));
            }
            changed.add(Long.parseLong(id));
        }
        editor.apply();
        AndroidUtilities.runOnUIThread(() -> {
            for (long id : changed) {
                LocalPremiumEmoji.applyStatus(MessagesController.getInstance(account).getUser(id));
            }
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
        });
    }

    // --- Emoji premium di chat ---

    private static final class Wanted {
        int account;
        long author;
        TLRPC.Message message;
        int attempt;
    }

    // Hanya disentuh dari thread queue.
    private static final Map<String, Wanted> wanted = new HashMap<>();
    private static final Set<String> missing = new HashSet<>();
    private static final Set<Long> members = new HashSet<>();
    private static long membersLoadedAt;
    private static boolean scheduled;

    /** Same on both sides of a chat: message ids are not, in private chats. */
    private static String key(int date, String text) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest((date + "\n" + text).getBytes("UTF-8"))) {
            hex.append(String.format("%02x", b & 0xff));
        }
        return hex.toString();
    }

    /** Channel posts belong to the channel, everything else to the sender. */
    private static long authorOf(TLRPC.Message message) {
        if (message.post && message.peer_id != null && message.peer_id.channel_id != 0) {
            return -message.peer_id.channel_id;
        }
        return MessageObject.getFromChatId(message);
    }

    public static void upload(int account, TLRPC.Message target, int date, String text, String entities) {
        long author = authorOf(target);
        long selfId = UserConfig.getInstance(account).getClientUserId();
        queue.execute(() -> {
            try {
                String token = token(selfId);
                if (token == null || text == null) return;
                JSONObject body = new JSONObject().put("key", key(date, text)).put("value", entities);
                if (author < 0) body.put("chat", -author);
                if (call("PUT", "/emoji", token, body).code == 403) {
                    toast("Jadikan @" + BOT + " admin di channel ini dulu");
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    /** Returns the sender's emoji if already known, otherwise asks the server later. */
    public static String incoming(int account, TLRPC.Message message) {
        long author = authorOf(message);
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (author == 0 || author == selfId || token(selfId) == null || message.message.isEmpty()) return null;
        try {
            String item = author + ":" + key(message.date, message.message);
            String cached = prefs().getString("remoji_" + item, null);
            if (cached != null) return cached;
            queue.execute(() -> {
                if (missing.contains(item) || wanted.containsKey(item)) return;
                Wanted w = new Wanted();
                w.account = account;
                w.author = author;
                w.message = message;
                wanted.put(item, w);
                scheduleFlush(2);
            });
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    private static void scheduleFlush(int seconds) {
        if (scheduled) return;
        scheduled = true;
        queue.schedule(LikgramSync::flush, seconds, TimeUnit.SECONDS);
    }

    private static void flush() {
        scheduled = false;
        if (wanted.isEmpty()) return;
        try {
            int account = wanted.values().iterator().next().account;
            String token = token(UserConfig.getInstance(account).getClientUserId());
            if (token == null) {
                wanted.clear();
                return;
            }
            if (System.currentTimeMillis() - membersLoadedAt > 120_000) {
                Reply reply = call("GET", "/members", token, null);
                if (reply.body != null) {
                    JSONArray ids = reply.body.getJSONArray("ids");
                    members.clear();
                    for (int i = 0; i < ids.length(); i++) members.add(ids.getLong(i));
                    membersLoadedAt = System.currentTimeMillis();
                }
            }
            if (membersLoadedAt == 0) {
                wanted.clear();
                return;
            }
            ArrayList<String> items = new ArrayList<>();
            for (Iterator<Map.Entry<String, Wanted>> it = wanted.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Wanted> entry = it.next();
                // Pesan dari orang di luar Likgram tidak pernah dikirim ke server.
                if (!members.contains(entry.getValue().author)) it.remove();
                else if (items.size() < 50 && entry.getValue().account == account) items.add(entry.getKey());
            }
            if (items.isEmpty()) return;
            Reply reply = call("GET", "/emoji?items=" + android.text.TextUtils.join(",", items), token, null);
            for (String item : items) {
                Wanted w = wanted.get(item);
                String value = reply.body == null ? "" : reply.body.optString(item, "");
                if (!value.isEmpty()) {
                    wanted.remove(item);
                    prefs().edit().putString("remoji_" + item, value).apply();
                    refresh(w);
                } else if (++w.attempt >= 3) {
                    wanted.remove(item);
                    missing.add(item);
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
            wanted.clear();
        }
        if (!wanted.isEmpty()) scheduleFlush(5);
    }

    private static void refresh(Wanted w) {
        AndroidUtilities.runOnUIThread(() -> {
            ArrayList<MessageObject> list = new ArrayList<>();
            list.add(new MessageObject(w.account, w.message, true, true));
            NotificationCenter.getInstance(w.account).postNotificationName(NotificationCenter.replaceMessagesObjects, MessageObject.getDialogId(w.message), list);
        });
    }

    private static void askConnect(long selfId) {
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment fragment = LaunchActivity.getLastFragment();
            if (fragment == null || fragment.getParentActivity() == null) return;
            prefs().edit().putBoolean("asked_" + selfId, true).apply();
            AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
            builder.setTitle("Hubungkan ke server Likgram?");
            builder.setMessage("Status, warna, dan emoji premium, dan gift lu akan terlihat oleh pengguna Likgram lain. Server menyimpan ID Telegram, status, warna, daftar emoji per pesan, koleksi gift, dan sidik jari (hash) pesannya, bukan isinya. Tekan Start di @" + BOT + " untuk membuktikan akun ini milik lu.");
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

    static void toast(String text) {
        AndroidUtilities.runOnUIThread(() -> android.widget.Toast.makeText(ApplicationLoader.applicationContext, text, android.widget.Toast.LENGTH_SHORT).show());
    }
}
