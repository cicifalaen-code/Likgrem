package org.telegram.messenger;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;

/**
 * Bots without Premium send a premium emoji as its plain emoji linking to
 * https://t.me/likgramm?e=DOCUMENT_ID. Likgram shows the premium emoji instead.
 */
public class LikgramLinks {

    private static final String PREFIX = "https://t.me/likgramm?e=";

    private static long id(String url) {
        if (url == null || !url.startsWith(PREFIX)) return 0;
        try {
            return Long.parseLong(url.substring(PREFIX.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void apply(TLRPC.Message message) {
        if (message == null) return;
        try {
            if (message.entities != null) {
                for (int i = 0; i < message.entities.size(); i++) {
                    TLRPC.MessageEntity entity = message.entities.get(i);
                    if (!(entity instanceof TLRPC.TL_messageEntityTextUrl)) continue;
                    long id = id(entity.url);
                    if (id == 0) continue;
                    TLRPC.TL_messageEntityCustomEmoji emoji = new TLRPC.TL_messageEntityCustomEmoji();
                    emoji.offset = entity.offset;
                    emoji.length = entity.length;
                    emoji.document_id = id;
                    message.entities.set(i, emoji);
                }
            }
            if (message.rich_message != null) {
                walk(message.rich_message, new IdentityHashMap<>());
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** Returns the replacement for a value, or the value itself after visiting its children. */
    @SuppressWarnings("unchecked")
    private static Object walk(Object value, IdentityHashMap<Object, Boolean> seen) throws Exception {
        if (value instanceof ArrayList) {
            ArrayList<Object> list = (ArrayList<Object>) value;
            for (int i = 0; i < list.size(); i++) {
                Object next = walk(list.get(i), seen);
                if (next != list.get(i)) list.set(i, next);
            }
            return value;
        }
        if (!(value instanceof TLObject) || seen.put(value, true) != null) return value;
        if (value instanceof TL_iv.textUrl) {
            TL_iv.textUrl link = (TL_iv.textUrl) value;
            long id = id(link.url);
            if (id != 0) {
                TL_iv.textCustomEmoji emoji = new TL_iv.textCustomEmoji();
                emoji.document_id = id;
                emoji.alt = plain(link.text);
                emoji.parentRichText = link.parentRichText;
                return emoji;
            }
        }
        for (Field field : value.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
            Object child = field.get(value);
            Object next = walk(child, seen);
            if (next != child) field.set(value, next);
        }
        return value;
    }

    private static String plain(TL_iv.RichText text) {
        if (text instanceof TL_iv.textPlain) return ((TL_iv.textPlain) text).text;
        return "\u2B50";
    }
}
