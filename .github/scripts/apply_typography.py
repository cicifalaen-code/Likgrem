from pathlib import Path

android = Path("TMessagesProj/src/main/java/org/telegram/messenger/AndroidUtilities.java")
s = android.read_text()
start = s.index("                    Typeface t;")
end = s.index("                    typefaceCache.put(assetPath, t);", start)
replacement = """                    Typeface t;
                    if (TYPEFACE_ROBOTO_MONO.equals(assetPath)) {
                        t = Typeface.MONOSPACE;
                    } else {
                        String lower = assetPath.toLowerCase(java.util.Locale.ROOT);
                        int weight = 400;
                        if (lower.contains("rextrabold") || lower.contains("extrabold")) weight = 800;
                        else if (lower.contains("bold") || lower.contains("rbold")) weight = 700;
                        else if (lower.contains("medium")) weight = 500;
                        boolean italic = lower.contains("italic");
                        if (Build.VERSION.SDK_INT >= 26) {
                            Typeface.Builder builder = new Typeface.Builder(ApplicationLoader.applicationContext.getAssets(), "fonts/likgram_inter.ttf");
                            builder.setWeight(weight);
                            builder.setItalic(italic);
                            t = builder.build();
                        } else {
                            t = Typeface.createFromAsset(ApplicationLoader.applicationContext.getAssets(), "fonts/likgram_inter.ttf");
                            t = Typeface.create(t, italic ? (weight >= 700 ? Typeface.BOLD_ITALIC : Typeface.ITALIC) : (weight >= 700 ? Typeface.BOLD : Typeface.NORMAL));
                        }
                    }
"""
s = s[:start] + replacement + s[end:]
android.write_text(s)

chat = Path("TMessagesProj/src/main/java/org/telegram/ui/Components/ChatActivityEnterView.java")
s = chat.read_text()
anchor = "        FrameLayout frameLayout = messageEditTextContainer = new FrameLayout(context)"
pos = s.index(anchor)
# Keep the input glass strictly inside the text editor bounds. The attachment controls
# live in a separate right-side layout and receive their own matching glass capsule.
anchor = "        messageEditTextContainer.addView(messageEditText, 1, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM, 52, 0, isChat ? 50 : 2, 1.5f));"
if anchor not in s:
    raise SystemExit("messageEditText insertion point not found")
s = s.replace(anchor, anchor + """
        android.graphics.drawable.GradientDrawable likgramTextGlass = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x20FFFFFF, 0x12AFCBFF, 0x1AFFFFFF}
        );
        likgramTextGlass.setCornerRadius(dp(22));
        likgramTextGlass.setStroke(dp(1), 0x40FFFFFF);
        messageEditText.setBackground(likgramTextGlass);
""", 1)

anchor = "            attachLayout.setOrientation(LinearLayout.HORIZONTAL);"
if anchor not in s:
    raise SystemExit("attachLayout insertion point not found")
s = s.replace(anchor, anchor + """
            android.graphics.drawable.GradientDrawable likgramAttachGlass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22FFFFFF, 0x14AFCBFF, 0x1CFFFFFF}
            );
            likgramAttachGlass.setCornerRadius(dp(21));
            likgramAttachGlass.setStroke(dp(1), 0x48FFFFFF);
            attachLayout.setBackground(likgramAttachGlass);
""", 1)
chat.write_text(s)
print("Inter typeface and Liquid Glass chat input applied")
