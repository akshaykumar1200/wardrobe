import sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter

src, layer_out, play_out, preview_out = sys.argv[1:5]
im = Image.open(src).convert("RGB")
w, h = im.size
inset = round(w * 0.10)  # past the white rounded corners
art = im.crop((inset, inset, w - inset, h - inset)).resize((1000, 1000), Image.LANCZOS)


def padded(scale, size):
    inner = round(size * scale)
    a = art.resize((inner, inner), Image.LANCZOS)
    if inner >= size:
        return a
    # Edge: plain background from a corner, the art on top with a feathered border.
    base = art.crop((0, 0, 150, 150)).resize((size, size), Image.LANCZOS)
    base = base.filter(ImageFilter.GaussianBlur(size / 80))
    f = max(4, inner // 14)
    mask = Image.new("L", (inner, inner), 0)
    ImageDraw.Draw(mask).rectangle((f, f, inner - f, inner - f), fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(f / 2))
    # Keep dark strokes (the lettering) solid even where the border fades.
    ink = a.convert("L").point(lambda v: 255 if v < 200 else 0).filter(ImageFilter.MaxFilter(5))
    mask = ImageChops.lighter(mask, ink.filter(ImageFilter.GaussianBlur(1)))
    p = (size - inner) // 2
    base.paste(a, (p, p), mask)
    return base


# Adaptive icon layer: 108dp canvas at 4x; launchers show the middle 72dp, often as a circle.
layer = padded(0.6, 432)
layer.save(layer_out, optimize=True)
# Play Store icon: full-bleed square, Play rounds the corners itself.
padded(0.85, 512).save(play_out, optimize=True)

# Preview: the 72dp middle under square, circle and squircle masks.
big = layer.resize((864, 864), Image.LANCZOS).crop((144, 144, 720, 720))
sheet = Image.new("RGB", (big.width * 3 + 80, big.height + 40), (240, 240, 236))
for i, kind in enumerate(("square", "circle", "squircle")):
    m = Image.new("L", big.size, 0)
    d = ImageDraw.Draw(m)
    box = (0, 0, *big.size)
    if kind == "circle":
        d.ellipse(box, fill=255)
    elif kind == "squircle":
        d.rounded_rectangle(box, radius=170, fill=255)
    else:
        d.rectangle(box, fill=255)
    sheet.paste(big, (20 + i * (big.width + 20), 20), m)
sheet.save(preview_out)
assert layer.size == (432, 432) and Image.open(play_out).size == (512, 512)
print("ok")
