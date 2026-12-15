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
needle = "        frameLayout.setClipChildren(false);"
idx = s.index(needle, pos) + len(needle)
glass = """
        android.graphics.drawable.GradientDrawable likgramInputGlass = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x22FFFFFF, 0x12AFCBFF, 0x1CFFFFFF}
        );
        likgramInputGlass.setCornerRadius(dp(24));
        likgramInputGlass.setStroke(dp(1), 0x44FFFFFF);
        // Slight inner padding keeps text and controls aligned inside the glass surface.
        frameLayout.setBackground(likgramInputGlass);
        frameLayout.setPadding(dp(5), 0, dp(8), 0);
        frameLayout.setElevation(0f);
"""
s = s[:idx] + glass + s[idx:]
# Move the glass field slightly inward so it never touches the separate clip/attachment button.
s = s.replace("DEFAULT_HEIGHT + 4, 0));", "DEFAULT_HEIGHT + 12, 0));", 1)
chat.write_text(s)
print("Inter typeface and Liquid Glass chat input applied")
