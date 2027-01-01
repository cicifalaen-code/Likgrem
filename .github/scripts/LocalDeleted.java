package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/** Keeps messages that were deleted on the server and remembers which ones. */
public class LocalDeleted {

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("local_deleted", Context.MODE_PRIVATE);
    }

    private static String key(int account, long dialogId, int id) {
        return UserConfig.getInstance(account).getClientUserId() + "_" + dialogId + "_" + id;
    }

    /** dialogId is 0 for private chats and basic groups, whose ids are shared. */
    public static boolean keep(int account, long dialogId, ArrayList<Integer> ids) {
        SharedPreferences.Editor editor = prefs().edit();
        for (int id : ids) {
            editor.putBoolean(key(account, dialogId, id), true);
        }
        editor.apply();
        return true;
    }

    public static boolean isDeleted(int account, TLRPC.Message message) {
        if (message == null || message.id <= 0) return false;
        long channel = message.peer_id != null ? message.peer_id.channel_id : 0;
        return prefs().getBoolean(key(account, -channel, message.id), false);
    }
}
