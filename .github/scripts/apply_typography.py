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
anchor = "        frameLayout.setClipChildren(false);"
if anchor not in s:
    raise SystemExit("message input frame insertion point not found")
s = s.replace(anchor, anchor + """
        // One continuous glass surface behind the editor and attachment controls.
        // Avoid separate overlapping rounded backgrounds on the EditText and attachLayout.
        android.graphics.drawable.GradientDrawable likgramInputGlass = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x2EFFFFFF, 0x1C9CCBFF, 0x28FFFFFF}
        );
        likgramInputGlass.setCornerRadius(dp(25));
        likgramInputGlass.setStroke(dp(1), 0x58FFFFFF);
        frameLayout.setBackground(likgramInputGlass);
""", 1)
chat.write_text(s)
print("Inter typeface and Liquid Glass chat input applied")
