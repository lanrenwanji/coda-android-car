from pathlib import Path


def must_replace(text: str, old: str, new: str, name: str) -> str:
    if old not in text:
        raise SystemExit(f"patch target not found: {name}")
    return text.replace(old, new, 1)


# 1. 放大车机侧栏设置按钮
p = Path("CodaAndroid/app/src/main/java/com/coda/music/ui/CarShell.kt")
lines = p.read_text(encoding="utf-8").splitlines()
patched = False
for i, line in enumerate(lines):
    if 'Icon(Sf.gear, "设置", tint = palette.accent, modifier = Modifier.size(16.dp))' in line:
        lines[i] = line.replace("Modifier.size(16.dp)", "Modifier.size(26.dp)")
        for j in range(i - 1, max(-1, i - 10), -1):
            if ".size(44.dp)" in lines[j]:
                lines[j] = lines[j].replace(".size(44.dp)", ".size(52.dp)")
                patched = True
                break
        break
if not patched:
    raise SystemExit("CarShell gear target not found")
p.write_text("\n".join(lines) + "\n", encoding="utf-8")

# 2. 滑动卡顿：液态玻璃背景改为静止后再抓图
p = Path("CodaAndroid/app/src/main/java/com/coda/music/ui/CodaRoot.kt")
lines = p.read_text(encoding="utf-8").splitlines()
out = []
i = 0
patched = False
while i < len(lines):
    line = lines[i]
    if (
        i + 3 < len(lines)
        and line.strip() == "delay(80)"
        and lines[i + 1].strip() == "if (!chromeBackdrop.dirty) continue"
        and lines[i + 2].strip() == "chromeBackdrop.dirty = false"
        and lines[i + 3].strip() == "delay(70)"
    ):
        ind = line[: len(line) - len(line.lstrip())]
        out.extend(
            [
                ind + "delay(90)",
                ind + "if (!chromeBackdrop.dirty) continue",
                ind + "// 滚动/动画期间不抓图：等画面静止约 210ms 后再做一次，避免每帧软件渲染整页导致滑动卡顿。",
                ind + "var quiet = 0",
                ind + "while (quiet < 3) {",
                ind + "    delay(70)",
                ind + "    if (chromeBackdrop.dirty) {",
                ind + "        chromeBackdrop.dirty = false",
                ind + "        quiet = 0",
                ind + "    } else {",
                ind + "        quiet++",
                ind + "    }",
                ind + "}",
                ind + "chromeBackdrop.dirty = false",
            ]
        )
        i += 4
        patched = True
        continue
    out.append(line)
    i += 1
if not patched:
    raise SystemExit("CodaRoot backdrop target not found")
p.write_text("\n".join(out) + "\n", encoding="utf-8")

# 3. 版本号 1.0.11
p = Path("CodaAndroid/app/src/main/java/com/coda/music/CodaApp.kt")
p.write_text(
    must_replace(
        p.read_text(encoding="utf-8"),
        'VERSION_NAME = "1.0.10"',
        'VERSION_NAME = "1.0.11"',
        "CodaApp version",
    ),
    encoding="utf-8",
)

p = Path("CodaAndroid/app/build.gradle.kts")
s = p.read_text(encoding="utf-8")
s = must_replace(s, "versionCode = 11", "versionCode = 12", "versionCode")
s = must_replace(s, 'versionName = "1.0.10"', 'versionName = "1.0.11"', "versionName")
p.write_text(s, encoding="utf-8")

p = Path("CodaAndroid/app/src/main/java/com/coda/music/ui/screens/SettingsScreens.kt")
p.write_text(
    must_replace(
        p.read_text(encoding="utf-8"),
        '"关于 Coda", "1.0.10"',
        '"关于 Coda", "1.0.11"',
        "Settings about version",
    ),
    encoding="utf-8",
)

print("patched v1.0.11")