path = "app/src/main/java/com/haligali/messenger/ui/ChatKitChatActivity.java"
with open(path, "r", encoding="utf-8") as f:
    lines = f.readlines()

text = "".join(lines)
old_pick = "                if (uris == null || uris.isEmpty()) return;\n                int n = Math.min(10, uris.size());"
new_pick = """                if (uris == null || uris.isEmpty()) return;
                # Одиночное фото из галереи — тот же путь, что и фото с камеры
                if (uris.size() == 1:
                    single = uris.get(0)
                    if single is not None:
                        try: pass
                int n = Math.min(10, uris.size());"""
# Actually, let me use the correct Java syntax
new_pick = '''                if (uris == null || uris.isEmpty()) return;
                // Одиночное фото из галереи
                if (uris.size() == 1) {
                    Uri single = uris.get(0);
                    if (single != null) {
                        try { getContentResolver().takePersistableUriPermission(single, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
                        try { onMediaPicked(single, MediaStore.KIND_IMAGE); }
                        catch (Throwable t) { com.haligali.messenger.util.DiagLog.e("UI", "pickImages single failed: " + t); Toast.makeText(this, "Err: " + t.getMessage(), Toast.LENGTH_LONG).show(); }
                    }
                    return;
                }
                int n = Math.min(10, uris.size());'''
assert old_pick in text, "pickImages pattern not found"
text = text.replace(old_pick, new_pick)

lines = text.split("\n")
for i, line in enumerate(lines):
    if "fmtLink != null" in line and "insertFormatTag" in line and "href" in line and "target" not in line:
        lines[i] = '        if (fmtLink != null) fmtLink.setOnClickListener(v -> insertFormatTag("<a href=\'\'>", "</a>"));'
    if "fmtLink" in line and "target" in line and "href" in line and "insertFormatTag" in line:
        lines[i] = '    View l = root.findViewById(R.id.fmtLink); if (l != null) l.setOnClickListener(x -> insertFormatTag(target, "<a href=\'\'>", "</a>"));'

with open(path, "w", encoding="utf-8") as f:
    f.write("\n".join(lines))
print("OK")
