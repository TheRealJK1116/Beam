import math, pathlib, re

RES = pathlib.Path("app/src/main/res")
BOLT = [(60, 26), (40, 56), (52, 56), (48, 82), (68, 52), (56, 52)]   # the current bolt outline

def scale_pt(p, c, s):
    return (c[0] + s * (p[0] - c[0]), c[1] + s * (p[1] - c[1]))

def fmt(pts):
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"

def cookie(cx, cy, r, lobes=9, amp=0.05, n=180):
    pts = []
    for i in range(n):
        t = 2 * math.pi * i / n
        rr = r * (1 + amp * math.cos(lobes * t))
        pts.append((cx + rr * math.cos(t), cy + rr * math.sin(t)))
    return fmt(pts)

def bolt_path(c, s):
    return fmt([scale_pt(p, c, s) for p in BOLT])

HEADER = '<?xml version="1.0" encoding="utf-8"?>\n'

# 1. Adaptive foreground: the full logo (cookie + bolt) in the 72/108 safe zone.
c = (54, 54); S = 0.7
fg = HEADER + f'''<!-- Beam logo, full: the bolt on a tonal cookie. Scaled into the adaptive-icon safe zone. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#3F2A06"
        android:pathData="{cookie(54, 54, 30 * 1.0)}" />
    <path
        android:fillColor="#FFB31A"
        android:pathData="{bolt_path(c, S)}"
        android:strokeColor="#FFB31A"
        android:strokeWidth="2.1"
        android:strokeLineJoin="round" />
</vector>
'''
(RES / "drawable/ic_launcher_foreground.xml").write_text(fg, encoding="utf-8")

# 2. Monochrome: the same silhouette, cookie with the bolt cut out (even-odd).
mono = HEADER + f'''<!-- Beam logo for themed icons: a cookie with the bolt cut out. The system supplies the colour. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FF000000"
        android:fillType="evenOdd"
        android:pathData="{cookie(54, 54, 30)} {bolt_path(c, S)}" />
</vector>
'''
(RES / "drawable/ic_launcher_monochrome.xml").write_text(mono, encoding="utf-8")

for name in ["mipmap-anydpi-v26/ic_launcher.xml", "mipmap-anydpi-v26/ic_launcher_round.xml"]:
    p = RES / name
    s = p.read_text(encoding="utf-8")
    new = s.replace('<monochrome android:drawable="@drawable/ic_launcher_foreground" />',
                    '<monochrome android:drawable="@drawable/ic_launcher_monochrome" />')
    assert new != s or "ic_launcher_monochrome" in s, name
    p.write_text(new, encoding="utf-8")

# 3. Notification small icon: the same full-logo silhouette at 24dp, tinted by the system.
n_c = (12, 12); n_f = 12 / 56   # bolt height 56 in 108 units -> 13 in 24 units
notif = HEADER + f'''<!-- Beam logo, notification size: a cookie with the bolt cut out. Tinted by the system. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/colorControlNormal">
    <path
        android:fillColor="@android:color/white"
        android:fillType="evenOdd"
        android:pathData="{cookie(12, 12, 9.5)} {fmt([(12 + (x - 54) * n_f, 12 + (y - 54) * n_f) for x, y in BOLT])}" />
</vector>
'''
(RES / "drawable/ic_beam_notification.xml").write_text(notif, encoding="utf-8")

# 4. Quick Settings tile: the logo's bolt (same outline, rounded by a round-join stroke),
#    at the enlarged size the tile already had. Bolt height 56 units -> 22.4 in the 24dp tile.
t_c = (12, 12); t_f = 22.4 / 56
tile_pts = [((12 + (x - 54) * t_f), (12 + (y - 54) * t_f)) for x, y in BOLT]
tile = HEADER + f'''<!-- The Beam bolt on its own, at the logo's proportions with rounded corners. Quick Settings tints it to match the tile state. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FF000000"
        android:pathData="{fmt(tile_pts)}"
        android:strokeColor="#FF000000"
        android:strokeWidth="{2.1 * t_f:.2f}"
        android:strokeLineJoin="round" />
</vector>
'''
(RES / "drawable/ic_tile_receiving.xml").write_text(tile, encoding="utf-8")
print("ok")
