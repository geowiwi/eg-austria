import sys
# Builds the adaptive-icon foreground: house + bolt, diagonal band with "INOFFIZIELL" as stroked paths.
H, W, S, GAP = 6.4, 3.6, 1.3, 2.1   # cap height, letter width, stroke, gap
def letter(c, x, y):
    w = W
    if c == 'I': return f"M{x+0.4:.2f},{y:.2f}V{y+H:.2f}", 0.8
    if c == 'O':
        w = W*1.3; cx = x+w/2; rx, ry = w/2, H/2
        return f"M{cx:.2f},{y:.2f}A{rx:.2f},{ry:.2f} 0 1,1 {cx:.2f},{y+H:.2f}A{rx:.2f},{ry:.2f} 0 1,1 {cx:.2f},{y:.2f}Z", w
    if c == 'N': return f"M{x:.2f},{y+H:.2f}V{y:.2f}L{x+w:.2f},{y+H:.2f}V{y:.2f}", w
    if c == 'F': return f"M{x+w:.2f},{y:.2f}H{x:.2f}V{y+H:.2f}M{x:.2f},{y+H/2:.2f}H{x+w*0.8:.2f}", w
    if c == 'E': return f"M{x+w:.2f},{y:.2f}H{x:.2f}V{y+H:.2f}H{x+w:.2f}M{x:.2f},{y+H/2:.2f}H{x+w*0.8:.2f}", w
    if c == 'Z': return f"M{x:.2f},{y:.2f}H{x+w:.2f}L{x:.2f},{y+H:.2f}H{x+w:.2f}", w
    if c == 'L': return f"M{x:.2f},{y:.2f}V{y+H:.2f}H{x+w:.2f}", w
def text(t, cx, cy):
    widths = [letter(c, 0, 0)[1] for c in t]
    total = sum(widths) + GAP*(len(t)-1)
    x = cx - total/2; y = cy - H/2; out = []
    for c, w in zip(t, widths):
        out.append(letter(c, x, y)[0]); x += w + GAP
    return "".join(out)

band_y, band_h = 72.0, 11.5           # band centre (before rotation) and height
txt = text("INOFFIZIELL", 54, band_y)
band = sys.argv[1] if len(sys.argv) > 1 else "#FFFFFF"
ink = sys.argv[2] if len(sys.argv) > 2 else "#2E6F00"
print(f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <!-- House with a lightning bolt, moved up to make room for the band -->
    <group android:translateY="-7">
        <path android:fillColor="#FFFFFF"
            android:pathData="M54,28 L80,50 L74,50 L74,78 L34,78 L34,50 L28,50 Z" />
        <path android:fillColor="#FBC02D"
            android:pathData="M57,46 L46,63 L53,63 L50,74 L62,56 L55,56 Z" />
    </group>
    <!-- Diagonal band "INOFFIZIELL": this is not the official app -->
    <group android:pivotX="54" android:pivotY="54" android:rotation="-20">
        <path android:fillColor="{band}"
            android:pathData="M-10,{band_y-band_h/2:.2f}H118V{band_y+band_h/2:.2f}H-10Z" />
        <path android:strokeColor="{ink}" android:strokeWidth="{S}"
            android:strokeLineCap="square" android:strokeLineJoin="miter"
            android:pathData="{txt}" />
    </group>
</vector>''')
