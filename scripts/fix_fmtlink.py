path = "app/src/main/java/com/haligali/messenger/ui/ChatKitChatActivity.java"
with open(path, "r", encoding="utf-8") as f:
    lines = f.readlines()

broken = '    View l = root.findViewById(R.id.fmtLink); if (l != null) l.setOnClickListener(x -> insertFormatTag(target, "<a href=\'\'>", "</a>"));\n'
fixed1 = '        View fmtLink = findViewById(R.id.fmtLink);\n'
fixed2 = '        if (fmtLink != null) fmtLink.setOnClickListener(v -> insertFormatTag("<a href=\'\'>", "</a>"));\n'

count = 0
new_lines = []
for line in lines:
    if line == broken and count < 2:
        if count == 0:
            new_lines.append(fixed1)
        else:
            new_lines.append(fixed2)
        count += 1
    else:
        new_lines.append(line)

with open(path, "w", encoding="utf-8") as f:
    f.writelines(new_lines)
print(f"Replaced {count} lines")
