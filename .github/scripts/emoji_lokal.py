import io
B='TMessagesProj/src/main/java/org/telegram/'
def sub(f,old,new,count=1):
    p=B+f; s=io.open(p,encoding='utf-8',newline='').read()
    if '\r\n' in s: old=old.replace('\n','\r\n'); new=new.replace('\n','\r\n')
    n=s.count(old); assert n==count,(f,old,n)
    io.open(p,'w',encoding='utf-8',newline='').write(s.replace(old,new))

io.open(B+'messenger/LocalPremiumEmoji.java','w').write('''package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/** Premium custom emoji kept on this device only, for accounts without Premium. */
public class LocalPremiumEmoji {

    public static final boolean ENABLED = true;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("local_premium_emoji", Context.MODE_PRIVATE);
    }

    private static String idKey(int account, long dialogId, long id) {
        return UserConfig.getInstance(account).getClientUserId() + "_" + dialogId + "_" + id;
    }

    private static String randomKey(int account, long randomId) {
        return UserConfig.getInstance(account).getClientUserId() + "_r_" + randomId;
    }

    /** Removes custom emoji from the outgoing request and remembers them locally. */
    public static void strip(int account, TLObject req, MessageObject msg) {
        if (!ENABLED || msg == null || msg.messageOwner == null || UserConfig.getInstance(account).isPremium()) return;
        long dialogId = msg.getDialogId();
        // Saved Messages accepts premium emoji for everyone.
        if (dialogId == UserConfig.getInstance(account).getClientUserId()) return;

        final String text;
        final ArrayList<TLRPC.MessageEntity> entities;
        final boolean edit = req instanceof TLRPC.TL_messages_editMessage;
        if (req instanceof TLRPC.TL_messages_sendMessage) {
            text = ((TLRPC.TL_messages_sendMessage) req).message;
            entities = ((TLRPC.TL_messages_sendMessage) req).entities;
        } else if (req instanceof TLRPC.TL_messages_sendMedia) {
            text = ((TLRPC.TL_messages_sendMedia) req).message;
            entities = ((TLRPC.TL_messages_sendMedia) req).entities;
        } else if (edit) {
            text = ((TLRPC.TL_messages_editMessage) req).message;
            entities = ((TLRPC.TL_messages_editMessage) req).entities;
        } else {
            return;
        }
        if (text == null) return;

        ArrayList<TLRPC.MessageEntity> clean = new ArrayList<>();
        StringBuilder saved = new StringBuilder();
        if (entities != null) {
            for (TLRPC.MessageEntity e : entities) {
                if (e instanceof TLRPC.TL_messageEntityCustomEmoji) {
                    saved.append(e.offset).append(':').append(e.length).append(':')
                            .append(((TLRPC.TL_messageEntityCustomEmoji) e).document_id).append(';');
                } else {
                    clean.add(e);
                }
            }
        }
        String key = edit ? idKey(account, dialogId, msg.getId()) : randomKey(account, msg.messageOwner.random_id);
        if (saved.length() == 0) {
            if (edit) prefs().edit().remove(key).apply();
            return;
        }
        prefs().edit().putString(key, text.hashCode() + "|" + saved).apply();

        // A new list: the original is shared with the local message.
        if (req instanceof TLRPC.TL_messages_sendMessage) {
            TLRPC.TL_messages_sendMessage r = (TLRPC.TL_messages_sendMessage) req;
            r.entities = clean;
            if (clean.isEmpty()) r.flags &= ~8;
        } else if (req instanceof TLRPC.TL_messages_sendMedia) {
            TLRPC.TL_messages_sendMedia r = (TLRPC.TL_messages_sendMedia) req;
            r.entities = clean;
            if (clean.isEmpty()) r.flags &= ~8;
        } else {
            ((TLRPC.TL_messages_editMessage) req).entities = clean;
        }
    }

    /** Moves a pending record to the id assigned by the server. */
    public static void confirm(int account, long dialogId, long randomId, int newId) {
        if (!ENABLED || randomId == 0 || newId <= 0) return;
        String from = randomKey(account, randomId);
        String value = prefs().getString(from, null);
        if (value == null) return;
        prefs().edit().remove(from).putString(idKey(account, dialogId, newId), value).apply();
    }

    /** Puts the remembered emoji back before the message text is built. */
    public static void apply(int account, TLRPC.Message message) {
        if (!ENABLED || message == null || !message.out || message.message == null) return;
        SharedPreferences p = prefs();
        String value = p.getString(idKey(account, MessageObject.getDialogId(message), message.id), null);
        if (value == null && message.random_id != 0) {
            value = p.getString(randomKey(account, message.random_id), null);
        }
        if (value == null) return;
        int bar = value.indexOf('|');
        // Skip if the text was edited from another client.
        if (!value.substring(0, bar).equals(String.valueOf(message.message.hashCode()))) return;

        ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        if (message.entities != null) {
            for (TLRPC.MessageEntity e : message.entities) {
                if (!(e instanceof TLRPC.TL_messageEntityCustomEmoji)) result.add(e);
            }
        }
        for (String item : value.substring(bar + 1).split(";")) {
            String[] parts = item.split(":");
            TLRPC.TL_messageEntityCustomEmoji e = new TLRPC.TL_messageEntityCustomEmoji();
            e.offset = Integer.parseInt(parts[0]);
            e.length = Integer.parseInt(parts[1]);
            e.document_id = Long.parseLong(parts[2]);
            result.add(e);
        }
        message.entities = result;
        message.flags |= TLRPC.MESSAGE_FLAG_HAS_ENTITIES;
    }
}
''')

S='messenger/SendMessagesHelper.java'
sub(S,'DelayedMessage delayedMessage, Object parentObject, HashMap<String, String> params, boolean scheduled) {\n        if (req instanceof TLRPC.TL_messages_addPollAnswer) {',
 'DelayedMessage delayedMessage, Object parentObject, HashMap<String, String> params, boolean scheduled) {\n        LocalPremiumEmoji.strip(currentAccount, req, msgObj);\n        if (req instanceof TLRPC.TL_messages_addPollAnswer) {')
sub(S,'            req.entities = entities;\n            req.flags |= 8;\n        }\n        if (scheduleDate != 0) {\n            req.schedule_date = scheduleDate;',
 '            req.entities = entities;\n            req.flags |= 8;\n        }\n        LocalPremiumEmoji.strip(currentAccount, req, messageObject);\n        if (scheduleDate != 0) {\n            req.schedule_date = scheduleDate;')
import re
p=B+'messenger/MessagesStorage.java'; s=io.open(p,newline='').read()
s,n=re.subn(r'(public long\[\] updateMessageStateAndId\(long random_id, long dialogId, Integer _oldId, int newId, int date, boolean useQueue, int scheduled, int topicId\) \{)(\r?\n)',lambda m:m[1]+m[2]+'        LocalPremiumEmoji.confirm(currentAccount, dialogId, random_id, newId);'+m[2],s)
assert n==1; io.open(p,'w',newline='').write(s)
sub('messenger/MessageObject.java','        messageOwner = message;\n        replyMessageObject = replyToMessage;\n        eventId = eid;',
 '        messageOwner = message;\n        LocalPremiumEmoji.apply(accountNum, message);\n        replyMessageObject = replyToMessage;\n        eventId = eid;')
sub('ui/Components/ChatActivityEnterView.java','        if (message == null || parentFragment == null) {\n            return false;\n        }\n        final boolean isPremium = UserConfig.getInstance(currentAccount).isPremium();',
 '        if (message == null || parentFragment == null || org.telegram.messenger.LocalPremiumEmoji.ENABLED) {\n            return false;\n        }\n        final boolean isPremium = UserConfig.getInstance(currentAccount).isPremium();')
sub('ui/Components/EmojiView.java','    private boolean allowEmojisForNonPremium;\n','    private boolean allowEmojisForNonPremium = org.telegram.messenger.LocalPremiumEmoji.ENABLED;\n')
import io
B='TMessagesProj/src/main/java/org/telegram/'
def sub(f,old,new,count=1):
    p=B+f; s=io.open(p,encoding='utf-8',newline='').read()
    if '\r\n' in s: old=old.replace('\n','\r\n'); new=new.replace('\n','\r\n')
    n=s.count(old); assert n==count,(f,old,n)
    io.open(p,'w',encoding='utf-8',newline='').write(s.replace(old,new))
L='org.telegram.messenger.LocalPremiumEmoji'

sub('messenger/LocalPremiumEmoji.java','    /** Removes custom emoji from the outgoing request','''    /** Remembers the chosen status on this device. 0 means removed. */
    public static void saveStatus(long userId, TLRPC.EmojiStatus status) {
        long documentId = status instanceof TLRPC.TL_emojiStatus ? ((TLRPC.TL_emojiStatus) status).document_id : 0;
        prefs().edit().putLong("status_" + userId, documentId).apply();
    }

    /** Re-applies the local status over whatever the server sent. */
    public static void applyStatus(TLRPC.User user) {
        if (!ENABLED || user == null || user.premium || !prefs().contains("status_" + user.id)) return;
        long documentId = prefs().getLong("status_" + user.id, 0);
        if (documentId == 0) {
            user.emoji_status = new TLRPC.TL_emojiStatusEmpty();
        } else {
            TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
            status.document_id = documentId;
            user.emoji_status = status;
        }
        user.flags |= 1073741824;
    }

    /** Removes custom emoji from the outgoing request''')

M='messenger/MessagesController.java'
sub(M,'''        TLObject r;
        if (myself) {
            TL_account.updateEmojiStatus req''','''        TLObject r;
        if (myself && LocalPremiumEmoji.ENABLED && !getUserConfig().isPremium()) {
            TLRPC.User self = getUserConfig().getCurrentUser();
            if (self != null) {
                LocalPremiumEmoji.saveStatus(self.id, new_emoji_status);
                LocalPremiumEmoji.applyStatus(self);
                TLRPC.User cached = getUser(self.id);
                LocalPremiumEmoji.applyStatus(cached);
                getUserConfig().saveConfig(true);
                getNotificationCenter().postNotificationName(NotificationCenter.userEmojiStatusUpdated, self);
                getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_EMOJI_STATUS);
            }
            return;
        }
        if (myself) {
            TL_account.updateEmojiStatus req''')
sub(M,'        fromCache = fromCache && user.id / 1000 != 333 && user.id != 777000;\n        TLRPC.User oldUser = users.get(user.id);',
'        fromCache = fromCache && user.id / 1000 != 333 && user.id != 777000;\n        if (user.id == getUserConfig().getClientUserId()) {\n            LocalPremiumEmoji.applyStatus(user);\n        }\n        TLRPC.User oldUser = users.get(user.id);')
sub('messenger/UserConfig.java','            currentUser = user;\n            clientUserId = user.id;\n            checkPremiumSelf',
'            LocalPremiumEmoji.applyStatus(user);\n            currentUser = user;\n            clientUserId = user.id;\n            checkPremiumSelf')
sub('ui/ProfileActivity.java','} else if (getMessagesController().isPremiumUser(user) && !CherrygramAppearanceConfig.INSTANCE.getDisablePremiumStatuses()) {',
'} else if ((getMessagesController().isPremiumUser(user) && !CherrygramAppearanceConfig.INSTANCE.getDisablePremiumStatuses()) || '+L+'.ENABLED && user.self) {',2)
sub('ui/ProfileActivity.java','if (user.self && getMessagesController().isPremiumUser(user)) {','if (user.self && (getMessagesController().isPremiumUser(user) || '+L+'.ENABLED)) {')
sub('ui/DialogsActivity.java','} else if (user != null && MessagesController.getInstance(currentAccount).isPremiumUser(user)) {\n            if (premiumStar',
'} else if (user != null && (MessagesController.getInstance(currentAccount).isPremiumUser(user) || '+L+'.ENABLED)) {\n            if (premiumStar')
D='ui/SelectAnimatedEmojiDialog.java'
sub(D,'lock = !pack.free && !UserConfig.getInstance(currentAccount).isPremium();','lock = !pack.free && !UserConfig.getInstance(currentAccount).isPremium() && !'+L+'.ENABLED;')
sub(D,'!pack.free && !UserConfig.getInstance(currentAccount).isPremium(), pack.installed','!pack.free && !UserConfig.getInstance(currentAccount).isPremium() && !'+L+'.ENABLED, pack.installed')
sub(D,'if (!pack.free && !UserConfig.getInstance(currentAccount).isPremium()) {\n                                BaseFragment','if (!pack.free && !UserConfig.getInstance(currentAccount).isPremium() && !'+L+'.ENABLED) {\n                                BaseFragment')

# --- Warna profil dan warna nama, disimpan lokal ---
F='messenger/LocalPremiumEmoji.java'
sub(F,'    /** Re-applies the local status over whatever the server sent. */','''    /** Keeps the chosen name and profile colors on this device. -1 means default. */
    public static void saveColors(long userId, int nameColor, long nameEmoji, int profileColor, long profileEmoji) {
        prefs().edit().putString("color_" + userId, nameColor + ":" + nameEmoji + ":" + profileColor + ":" + profileEmoji).apply();
    }

    private static TLRPC.TL_peerColor peerColor(int color, long emoji) {
        TLRPC.TL_peerColor result = new TLRPC.TL_peerColor();
        if (color >= 0) {
            result.flags |= 1;
            result.color = color;
        }
        if (emoji != 0) {
            result.flags |= 2;
            result.background_emoji_id = emoji;
        }
        return result;
    }

    private static void applyColors(TLRPC.User user) {
        String value = prefs().getString("color_" + user.id, null);
        if (value == null) return;
        String[] parts = value.split(":");
        user.color = peerColor(Integer.parseInt(parts[0]), Long.parseLong(parts[1]));
        user.profile_color = peerColor(Integer.parseInt(parts[2]), Long.parseLong(parts[3]));
        user.flags2 |= 256 | 512;
    }

    /** Re-applies the local status over whatever the server sent. */''')
sub(F,'if (!ENABLED || user == null || user.premium || !prefs().contains("status_" + user.id)) return;',
'if (!ENABLED || user == null || user.premium) return;\n        applyColors(user);\n        if (!prefs().contains("status_" + user.id)) return;')

P='ui/PeerColorActivity.java'
UNLOCK='(getUserConfig().isPremium() || '+L+'.ENABLED)'
sub(P,'        if (applying || !isChannel && !getUserConfig().isPremium()) {\n            return;\n        }\n','''        if (applying || !isChannel && !'''+UNLOCK+''') {
            return;
        }
        if (!isChannel && !getUserConfig().isPremium()) {
            final TLRPC.User self = getUserConfig().getCurrentUser();
            '''+L+'''.saveColors(self.id, namePage.selectedColor, namePage.selectedEmoji, profilePage.selectedColor, profilePage.selectedEmoji);
            '''+L+'''.applyStatus(self);
            '''+L+'''.applyStatus(getMessagesController().getUser(self.id));
            getUserConfig().saveConfig(true);
            applying = true;
            finishFragment();
            getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
            return;
        }
''')
sub(P,'!getUserConfig().isPremium() && !isChannel ? buttonLocked','!'+UNLOCK+' && !isChannel ? buttonLocked')
sub(P,'!isChannel && hasUnsavedChanged() && getUserConfig().isPremium()','!isChannel && hasUnsavedChanged() && '+UNLOCK,2)
sub(P,'            if (!getUserConfig().isPremium()) {','            if (!'+UNLOCK+') {')

# --- Tampilkan pack emoji premium di keyboard chat ---
E='ui/Components/EmojiView.java'
sub(E,'(chatFull != null && chatFull.emojiset != null) || UserConfig.getInstance(currentAccount).isPremium()));',
'(chatFull != null && chatFull.emojiset != null) || UserConfig.getInstance(currentAccount).isPremium() || '+L+'.ENABLED));')
sub(E,'if (type != 1 || allowAnimatedEmoji && UserConfig.getInstance(UserConfig.selectedAccount).isPremium()) {',
'if (type != 1 || allowAnimatedEmoji && (UserConfig.getInstance(UserConfig.selectedAccount).isPremium() || '+L+'.ENABLED)) {')

# --- Emoji status hanya tampil di halaman profil ---
F='messenger/LocalPremiumEmoji.java'
p=B+F; s=io.open(p,encoding='utf-8').read()
a=s.index('        if (!prefs().contains("status_" + user.id)) return;')
b=s.index('    /** Removes custom emoji from the outgoing request')
s=s[:a]+'''    }

    /** The status to draw on the profile page. Other screens keep the server value. */
    public static TLRPC.EmojiStatus profileStatus(TLRPC.User user) {
        if (!ENABLED || user == null || !user.self || user.premium || !prefs().contains("status_" + user.id)) {
            return user == null ? null : user.emoji_status;
        }
        long documentId = prefs().getLong("status_" + user.id, 0);
        if (documentId == 0) return new TLRPC.TL_emojiStatusEmpty();
        TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
        status.document_id = documentId;
        return status;
    }

'''+s[b:]
io.open(p,'w',encoding='utf-8').write(s)

sub('ui/DialogsActivity.java','(MessagesController.getInstance(currentAccount).isPremiumUser(user) || '+L+'.ENABLED)','MessagesController.getInstance(currentAccount).isPremiumUser(user)')
P='ui/ProfileActivity.java'
p=B+P; s=io.open(p,encoding='utf-8',newline='').read()
for old,new in (('DialogObject.getEmojiStatusDocumentId(user.emoji_status) != 0','DialogObject.getEmojiStatusDocumentId('+L+'.profileStatus(user)) != 0'),
                ('getEmojiStatusDrawable(user.emoji_status,','getEmojiStatusDrawable('+L+'.profileStatus(user),')):
    assert old in s,(P,old)
    print(old, s.count(old))
    s=s.replace(old,new)
io.open(p,'w',encoding='utf-8',newline='').write(s)

# --- Sinkron dengan server Likgram ---
import os, shutil
shutil.copy(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'LikgramSync.java'), B+'messenger/LikgramSync.java')
F='messenger/LocalPremiumEmoji.java'
sub(F,'prefs().edit().putLong("status_" + userId, documentId).apply();\n',
'prefs().edit().putLong("status_" + userId, documentId).apply();\n        LikgramSync.changed(userId);\n')
sub(F,'profileColor + ":" + profileEmoji).apply();\n',
'profileColor + ":" + profileEmoji).apply();\n        LikgramSync.changed(userId);\n')
# Warna milik pengguna Likgram lain diambil dari cache server.
sub(F,'String value = prefs().getString("color_" + user.id, null);',
'String value = prefs().getString((user.self ? "color_" : "rcolor_") + user.id, null);')
sub(F,'if (!ENABLED || user == null || !user.self || user.premium || !prefs().contains("status_" + user.id)) {',
'String key = user == null ? null : (user.self ? "status_" : "rstatus_") + user.id;\n        if (!ENABLED || user == null || user.premium || !prefs().contains(key)) {')
sub(F,'long documentId = prefs().getLong("status_" + user.id, 0);','long documentId = prefs().getLong(key, 0);')
sub('messenger/MessagesController.java','''        if (user.id == getUserConfig().getClientUserId()) {
            LocalPremiumEmoji.applyStatus(user);
        }''','''        LocalPremiumEmoji.applyStatus(user);''')
P='ui/ProfileActivity.java'
p=B+P; s=io.open(p,encoding='utf-8',newline='').read()
anchor='userId = arguments.getLong("user_id", 0);'
assert s.count(anchor)==1,(P,anchor,s.count(anchor))
io.open(p,'w',encoding='utf-8',newline='').write(s.replace(anchor,anchor+'\n        org.telegram.messenger.LikgramSync.profileOpened(currentAccount, userId);'))

# --- Emoji premium di chat terlihat sesama pengguna Likgram ---
F='messenger/LocalPremiumEmoji.java'
sub(F,'''        if (saved.length() == 0) {
            if (edit) prefs().edit().remove(key).apply();''','''        if (edit) {
            LikgramSync.upload(account, msg.messageOwner.date, text, saved.toString());
        }
        if (saved.length() == 0) {
            if (edit) prefs().edit().remove(key).apply();''')
sub(F,'    /** Puts the remembered emoji back before the message text is built. */','''    /** Shares the emoji of a message the server has just accepted. */
    public static void sent(int account, TLRPC.Message message, int date) {
        if (!ENABLED || message == null || message.message == null) return;
        String value = prefs().getString(randomKey(account, message.random_id), null);
        if (value == null) {
            value = prefs().getString(idKey(account, MessageObject.getDialogId(message), message.id), null);
        }
        if (value != null) {
            LikgramSync.upload(account, date, message.message, value.substring(value.indexOf('|') + 1));
        }
    }

    /** Puts the remembered emoji back before the message text is built. */''')
p=B+F; s=io.open(p,encoding='utf-8').read()
a=s.index('        if (!ENABLED || message == null || !message.out || message.message == null) return;')
b=s.index('        ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();',a)
s=s[:a]+'''        if (!ENABLED || message == null || message.message == null) return;
        final String list;
        if (message.out) {
            SharedPreferences p = prefs();
            String value = p.getString(idKey(account, MessageObject.getDialogId(message), message.id), null);
            if (value == null && message.random_id != 0) {
                value = p.getString(randomKey(account, message.random_id), null);
            }
            if (value == null) return;
            int bar = value.indexOf('|');
            // Skip if the text was edited from another client.
            if (!value.substring(0, bar).equals(String.valueOf(message.message.hashCode()))) return;
            list = value.substring(bar + 1);
        } else {
            list = LikgramSync.incoming(account, message);
            if (list == null) return;
        }

'''+s[b:]
s=s.replace('for (String item : value.substring(bar + 1).split(";")) {','for (String item : list.split(";")) {')
s=s.replace('            e.document_id = Long.parseLong(parts[2]);\n            result.add(e);','''            e.document_id = Long.parseLong(parts[2]);
            // Data from other people: ignore ranges outside the text.
            if (e.offset >= 0 && e.length > 0 && e.offset + e.length <= message.message.length()) {
                result.add(e);
            }''')
io.open(p,'w',encoding='utf-8').write(s)
S='messenger/SendMessagesHelper.java'
sub(S,'newMsgObj.date = res.date;\n','newMsgObj.date = res.date;\n                            LocalPremiumEmoji.sent(currentAccount, newMsgObj, res.date);\n')
sub(S,'msgObj.messageOwner.entities = message.entities;\n','msgObj.messageOwner.entities = message.entities;\n                                msgObj.messageOwner.date = message.date;\n                                LocalPremiumEmoji.sent(currentAccount, newMsgObj, message.date);\n')

# --- Emoji status juga tampil di daftar chat dan judul chat ---
F='messenger/LocalPremiumEmoji.java'
sub(F,'''        if (!ENABLED || user == null || user.premium) return;
        applyColors(user);
''','''        if (!ENABLED || user == null) return;
        LikgramSync.refreshAll();
        if (user.premium) return;
        applyColors(user);
        String key = (user.self ? "status_" : "rstatus_") + user.id;
        if (prefs().contains(key)) {
            user.emoji_status = profileStatus(user);
            user.flags |= 1073741824;
        }
''')
# Header daftar chat tetap bersih untuk status lokal.
sub('ui/DialogsActivity.java','Long emojiStatusId = UserObject.getEmojiStatusDocumentId(user);\n        statusDrawableGiftId = null;',
'Long emojiStatusId = '+L+'.ENABLED && user != null && !user.premium ? null : UserObject.getEmojiStatusDocumentId(user);\n        statusDrawableGiftId = null;')
sub('ui/Cells/DialogCell.java','drawPremium = MessagesController.getInstance(currentAccount).isPremiumUser(user) && UserConfig.getInstance(currentAccount).clientUserId != user.id && user.id != 0 && !CherrygramAppearanceConfig.INSTANCE.getDisablePremiumStatuses();',
'drawPremium = (MessagesController.getInstance(currentAccount).isPremiumUser(user) && !CherrygramAppearanceConfig.INSTANCE.getDisablePremiumStatuses() || '+L+'.ENABLED && !user.premium && DialogObject.getEmojiStatusDocumentId(user.emoji_status) != 0) && UserConfig.getInstance(currentAccount).clientUserId != user.id && user.id != 0;')
sub('messenger/LikgramSync.java','toast("Terhubung ke server Likgram");\n                    push(selfId);',
'toast("Terhubung ke server Likgram");\n                    push(selfId);\n                    nextRefresh = 0;\n                    refreshAll();')

# --- Perbaikan: emoji balik jadi biasa setelah terkirim ---
F='messenger/LocalPremiumEmoji.java'
# Kunci random_id tetap disimpan sampai pesan selesai dikonfirmasi.
sub(F,'prefs().edit().remove(from).putString(idKey(account, dialogId, newId), value).apply();','prefs().edit().putString(idKey(account, dialogId, newId), value).apply();')
S='messenger/SendMessagesHelper.java'
sub(S,'newMsgObj.entities = res.entities;\n','newMsgObj.entities = res.entities;\n                            LocalPremiumEmoji.apply(currentAccount, newMsgObj);\n')
sub(S,'LocalPremiumEmoji.sent(currentAccount, newMsgObj, message.date);\n','LocalPremiumEmoji.sent(currentAccount, newMsgObj, message.date);\n                                LocalPremiumEmoji.apply(currentAccount, newMsgObj);\n')
sub(S,'                object.messageOwner = sentMessage;\n','''                sentMessage.random_id = randomId;
                LocalPremiumEmoji.sent(currentAccount, sentMessage, sentMessage.date);
                LocalPremiumEmoji.apply(currentAccount, sentMessage);
                object.messageOwner = sentMessage;
''')

# --- Perbaikan: emoji di samping judul Likgram ---
sub('ui/Stories/DialogStoriesCell.java','Long emojiStatusId = UserObject.getEmojiStatusDocumentId(user);',
'Long emojiStatusId = '+L+'.ENABLED && user != null && !user.premium ? null : UserObject.getEmojiStatusDocumentId(user);')

# --- Pesan yang dihapus tetap ada, diberi tanda tempat sampah ---
shutil.copy(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'LocalDeleted.java'), B+'messenger/LocalDeleted.java')
M='messenger/MessagesController.java'
sub(M,'} else if (baseUpdate instanceof TL_update.TL_updateDeleteMessages) {',
'} else if (baseUpdate instanceof TL_update.TL_updateDeleteMessages\n                    && !LocalDeleted.keep(currentAccount, 0, ((TL_update.TL_updateDeleteMessages) baseUpdate).messages)) {')
sub(M,'} else if (baseUpdate instanceof TL_update.TL_updateDeleteChannelMessages) {',
'} else if (baseUpdate instanceof TL_update.TL_updateDeleteChannelMessages\n                    && !LocalDeleted.keep(currentAccount, -((TL_update.TL_updateDeleteChannelMessages) baseUpdate).channel_id, ((TL_update.TL_updateDeleteChannelMessages) baseUpdate).messages)) {')
sub('ui/Cells/ChatMessageCell.java','        timeTextWidth = timeWidth = (int) Math.ceil(Theme.chat_timePaint.measureText(currentTimeString, 0, currentTimeString == null ? 0 : currentTimeString.length()));',
'''        if (currentTimeString != null && org.telegram.messenger.LocalDeleted.isDeleted(currentAccount, messageObject.messageOwner)) {
            currentTimeString.insert(0, "\\uD83D\\uDDD1 ");
        }
        timeTextWidth = timeWidth = (int) Math.ceil(Theme.chat_timePaint.measureText(currentTimeString, 0, currentTimeString == null ? 0 : currentTimeString.length()));''')

# --- Perbaikan: tombol Balas diam pada pesan yang dilindungi (balas di chat yang sama) ---
p=B+'ui/ChatActivity.java'; s=io.open(p,encoding='utf-8',newline='').read()
s,n=re.subn(r'(case OPTION_REPLY: \{)\s*if \(selectedObject != null && selectedObject\.messageOwner != null && selectedObject\.messageOwner\.noforwards\) \{\s*return;\s*\}',lambda m:m[1],s)
assert n==1,n
io.open(p,'w',encoding='utf-8',newline='').write(s)

# --- Emoji premium di postingan channel ---
F='messenger/LocalPremiumEmoji.java'
sub(F,'LikgramSync.upload(account, msg.messageOwner.date, text, saved.toString());','LikgramSync.upload(account, msg.messageOwner, msg.messageOwner.date, text, saved.toString());')
sub(F,'LikgramSync.upload(account, date, message.message, value.substring','LikgramSync.upload(account, message, date, message.message, value.substring')
# Pesan "keluar" tanpa catatan di HP ini (mis. dikirim dari HP lain) tetap ditanyakan ke server.
sub(F,'''        final String list;
        if (message.out) {''','''        String list = null;
        if (message.out) {''')
sub(F,'''            if (value == null) return;
            int bar = value.indexOf('|');
            // Skip if the text was edited from another client.
            if (!value.substring(0, bar).equals(String.valueOf(message.message.hashCode()))) return;
            list = value.substring(bar + 1);
        } else {
            list = LikgramSync.incoming(account, message);''','''            if (value != null) {
                int bar = value.indexOf('|');
                // Skip if the text was edited from another client.
                if (!value.substring(0, bar).equals(String.valueOf(message.message.hashCode()))) return;
                list = value.substring(bar + 1);
            }
        }
        if (list == null) {
            list = LikgramSync.incoming(account, message);''')

# --- Label developer dan bingkai foto profil ---
shutil.copy(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'LikgramDecor.java'), B+'messenger/LikgramDecor.java')
P='ui/ProfileActivity.java'
sub(P,'TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;\n                    cell.setLinkTextRippleColor(null);\n                    if (position == infoSectionRow) {',
'TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;\n                    cell.setLinkTextRippleColor(null);\n                    if (position == infoSectionRow) {\n                        if (org.telegram.messenger.LikgramDecor.bind(cell, userId, currentAccount)) {\n                            break;\n                        }')
p=B+P; s=io.open(p,encoding='utf-8',newline='').read()
s,n=re.subn(r'(avatarContainer\.addView\(avatarProgressView, [^\n]*\);)',lambda m:m[1]+'\n        avatarContainer.addView(new org.telegram.messenger.LikgramDecor.FrameView(context, this, currentAccount), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));',s)
assert n==1,n
io.open(p,'w',encoding='utf-8',newline='').write(s)
sub('ui/ProfileActivity.java','\n    public long getDialogId() {\n','\n    public long likgramUserId() {\n        return userId;\n    }\n\n    public void likgramRefreshHeader() {\n        if (topView != null) topView.invalidate();\n    }\n\n    public long getDialogId() {\n')

# --- Latar profil gift ---
anchor='                if (previousTransitionFragment != null) {\n                    ActionBar actionBar = previousTransitionFragment.getActionBar();'
sub('ui/ProfileActivity.java',anchor,
    '                org.telegram.messenger.LikgramCollectibles.drawBackground(canvas, userId, getMeasuredWidth(), y1, avatarContainer,\n'
    '                        nameTextView[1] == null ? Color.WHITE : nameTextView[1].getTextColor(),\n'
    '                        playProfileAnimation == 0 ? 1f : avatarAnimationProgress);\n'+anchor)

# --- Emoji premium dari bot tanpa Premium (tautan tersembunyi) ---
shutil.copy(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'LikgramLinks.java'), B+'messenger/LikgramLinks.java')
sub('messenger/LocalPremiumEmoji.java','public static void apply(int account, TLRPC.Message message) {\n',
    'public static void apply(int account, TLRPC.Message message) {\n        LikgramLinks.apply(message);\n')
