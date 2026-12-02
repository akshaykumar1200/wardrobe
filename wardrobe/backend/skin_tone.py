"""Skin tone analysis and deterministic clothing colour suggestions."""

from __future__ import annotations

import math
import os
import tempfile


class NoFaceError(Exception):
    """Raised when the classifier finds no face in an image."""


# CIELAB hue boundaries in degrees, kept together so the classification is easy
# to tune without changing the colour conversion.
WARM_HUE_MIN = 60.0
COOL_HUE_MAX = 45.0
LIGHT_L_MIN = 65.0
MEDIUM_L_MIN = 45.0


# Each table has 10 flattering colours, 5 colours to use sparingly, and four
# neutrals. Colours are intentionally named and fixed for repeatable results.
_PALETTES = {
    ("warm", "light"): {
        "best": [("#D9826B", "Soft coral"), ("#E8A87C", "Peach"), ("#D6A85F", "Soft gold"), ("#B8B86A", "Light olive"), ("#7F9B70", "Sage"), ("#78A69A", "Soft teal"), ("#C77C5B", "Terracotta"), ("#B98662", "Warm camel"), ("#E7C7A5", "Cream"), ("#D49A8A", "Warm rose")],
        "avoid": [("#D9D9E3", "Icy lavender"), ("#8A9AB8", "Cool slate blue"), ("#AEB9C9", "Blue grey"), ("#F7F7F7", "Stark white"), ("#4B5070", "Blue violet")],
        "neutrals": [("#F1E2C8", "Ivory"), ("#C9A77C", "Warm taupe"), ("#8C7057", "Camel"), ("#514338", "Soft espresso")],
    },
    ("warm", "medium"): {
        "best": [("#C65D3B", "Rust"), ("#D88932", "Golden ochre"), ("#B88A22", "Mustard"), ("#78852E", "Olive"), ("#3F806B", "Deep teal"), ("#A84439", "Tomato red"), ("#C67952", "Terracotta"), ("#B57A4E", "Caramel"), ("#E1C59A", "Warm cream"), ("#A95867", "Warm berry")],
        "avoid": [("#D8DCE8", "Icy blue"), ("#8496B3", "Cool blue grey"), ("#F8F8F8", "Stark white"), ("#7A7694", "Cool lavender"), ("#BFC6D1", "Silver grey")],
        "neutrals": [("#EAD7B5", "Cream"), ("#B99A72", "Warm taupe"), ("#80634A", "Cognac"), ("#46382D", "Deep brown")],
    },
    ("warm", "deep"): {
        "best": [("#F05B37", "Vivid coral"), ("#E5A522", "Marigold"), ("#C7A51A", "Golden yellow"), ("#667A12", "Rich olive"), ("#087C67", "Jade teal"), ("#C43D2F", "Warm red"), ("#A64724", "Burnt sienna"), ("#D17B35", "Copper"), ("#F0D5A7", "Rich cream"), ("#C04469", "Warm fuchsia")],
        "avoid": [("#DCE8F2", "Icy blue"), ("#BFCADD", "Pale cool grey"), ("#F9FAFC", "Stark white"), ("#777EAB", "Cool periwinkle"), ("#AAB6C6", "Silver blue")],
        "neutrals": [("#F1D9B4", "Ivory"), ("#B98A58", "Caramel"), ("#70452E", "Rich brown"), ("#28221D", "Soft black")],
    },
    ("cool", "light"): {
        "best": [("#D96D82", "Soft rose"), ("#C95770", "Blue red"), ("#9B82B5", "Soft violet"), ("#7C9FC1", "Periwinkle blue"), ("#70A9A2", "Cool teal"), ("#6E8EBA", "Cornflower"), ("#A85D7A", "Berry"), ("#8D9EAD", "Soft slate"), ("#F3F3F2", "Pure white"), ("#D8C6D8", "Lilac")],
        "avoid": [("#E7AF57", "Golden orange"), ("#C87536", "Rust"), ("#B99A58", "Mustard"), ("#DABF9C", "Yellow beige"), ("#9E6A3F", "Camel")],
        "neutrals": [("#F4F4F2", "Soft white"), ("#B9B8C1", "Cool taupe"), ("#7C8493", "Dove grey"), ("#424957", "Charcoal")],
    },
    ("cool", "medium"): {
        "best": [("#B32645", "Blue red"), ("#8A3156", "Raspberry"), ("#573D82", "Amethyst"), ("#22588C", "Sapphire blue"), ("#147D82", "Cool teal"), ("#315B87", "Denim blue"), ("#9A4665", "Berry"), ("#74869A", "Steel blue"), ("#F7F7F5", "Pure white"), ("#7793B5", "Cornflower")],
        "avoid": [("#E2A64C", "Golden orange"), ("#B96732", "Rust"), ("#A78B36", "Mustard"), ("#D6BD9A", "Yellow beige"), ("#805638", "Camel")],
        "neutrals": [("#F5F5F3", "White"), ("#B8B8BE", "Cool taupe"), ("#727783", "Slate grey"), ("#343945", "Charcoal")],
    },
    ("cool", "deep"): {
        "best": [("#F21F51", "Vivid blue red"), ("#B41454", "Raspberry"), ("#7436A5", "Bright violet"), ("#075BBD", "Cobalt blue"), ("#008A92", "Jewel teal"), ("#153A70", "Navy"), ("#D02D70", "Fuchsia"), ("#7896B8", "Steel blue"), ("#FFFFFF", "Pure white"), ("#5E64B5", "Iris")],
        "avoid": [("#E8A84A", "Golden orange"), ("#B65D2E", "Rust"), ("#9E812A", "Mustard"), ("#D7B995", "Yellow beige"), ("#795235", "Camel")],
        "neutrals": [("#FFFFFF", "Pure white"), ("#AEB5C3", "Cool stone"), ("#5A6475", "Slate"), ("#171C27", "Ink navy")],
    },
    ("neutral", "light"): {
        "best": [("#D47872", "Soft rose coral"), ("#CD6F54", "Soft terracotta"), ("#C19B55", "Muted gold"), ("#849363", "Soft olive"), ("#558F88", "Sea teal"), ("#7D8EB3", "Soft blue"), ("#A56D86", "Muted berry"), ("#B79678", "Soft camel"), ("#F2EBDD", "Soft ivory"), ("#A68BB3", "Dusty lilac")],
        "avoid": [("#E5B13F", "Neon yellow"), ("#ED4A36", "Neon orange red"), ("#DCE6F4", "Icy blue"), ("#FDFDFD", "Optic white"), ("#525A74", "Harsh navy")],
        "neutrals": [("#F2EBDD", "Soft ivory"), ("#C5B6A5", "Stone"), ("#918477", "Mushroom"), ("#55515A", "Soft charcoal")],
    },
    ("neutral", "medium"): {
        "best": [("#C34E52", "Soft ruby"), ("#B95F49", "Muted coral"), ("#B28C35", "Antique gold"), ("#687D3F", "Moss"), ("#267C78", "Balanced teal"), ("#426C99", "Muted blue"), ("#8B4568", "Plum"), ("#A98259", "Camel"), ("#E9E0D1", "Soft cream"), ("#807AA4", "Muted iris")],
        "avoid": [("#FFE900", "Neon yellow"), ("#FF3A31", "Neon red"), ("#DDE8F6", "Icy blue"), ("#FFFFFF", "Optic white"), ("#181D35", "Harsh navy")],
        "neutrals": [("#E9E0D1", "Soft cream"), ("#B5A895", "Greige"), ("#7B7269", "Mushroom"), ("#46434A", "Soft charcoal")],
    },
    ("neutral", "deep"): {
        "best": [("#EB3E57", "Clear rose red"), ("#E05D43", "Vivid coral"), ("#D0A323", "Rich gold"), ("#70841E", "Olive green"), ("#008B83", "Bright teal"), ("#286BB0", "Clear blue"), ("#BE3675", "Berry"), ("#C47B3D", "Warm camel"), ("#F0E1C7", "Rich ivory"), ("#7656A8", "Violet")],
        "avoid": [("#F6E500", "Neon yellow"), ("#FF3828", "Neon orange red"), ("#DCE7F3", "Icy blue"), ("#FFFFFF", "Optic white"), ("#1A1C39", "Harsh navy")],
        "neutrals": [("#F0E1C7", "Ivory"), ("#A88C70", "Balanced taupe"), ("#645448", "Brown"), ("#25242A", "Soft black")],
    },
}


def _lab(hex_color: str) -> tuple[float, float, float]:
    """Convert an sRGB hex colour to CIELAB (D65)."""
    rgb = [int(hex_color[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    linear = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in rgb]
    x = (linear[0] * 0.4124564 + linear[1] * 0.3575761 + linear[2] * 0.1804375) / 0.95047
    y = linear[0] * 0.2126729 + linear[1] * 0.7151522 + linear[2] * 0.0721750
    z = (linear[0] * 0.0193339 + linear[1] * 0.1191920 + linear[2] * 0.9503041) / 1.08883

    def f(t: float) -> float:
        return t ** (1 / 3) if t > 0.008856451679 else 7.787037037 * t + 16 / 116

    fx, fy, fz = f(x), f(y), f(z)
    return 116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)


def palette_for(skin_hex: str) -> dict:
    """Return depth, undertone, and named clothing colour suggestions."""
    if not isinstance(skin_hex, str) or len(skin_hex) != 7 or skin_hex[0] != "#":
        raise ValueError("skin_hex must be a #rrggbb colour")
    try:
        int(skin_hex[1:], 16)
    except ValueError as exc:
        raise ValueError("skin_hex must be a #rrggbb colour") from exc
    skin_hex = skin_hex.lower()
    lightness, a, b = _lab(skin_hex)
    depth = "light" if lightness >= LIGHT_L_MIN else "medium" if lightness >= MEDIUM_L_MIN else "deep"
    hue = math.degrees(math.atan2(b, a))
    undertone = "warm" if hue > WARM_HUE_MIN else "cool" if hue < COOL_HUE_MAX else "neutral"
    colors = _PALETTES[(undertone, depth)]
    values = {section: [{"hex": hex_value, "name": name} for hex_value, name in pairs]
              for section, pairs in colors.items()}
    sentence = {
        "warm": "earthy and golden shades",
        "cool": "jewel and blue-based shades",
        "neutral": "soft balanced shades",
    }[undertone]
    return {"skin_hex": skin_hex, "depth": depth, "undertone": undertone,
            **values, "summary": f"{undertone.capitalize()} undertone, {depth} depth: {sentence} flatter you most."}


def analyze(image_bytes: bytes) -> dict:
    """Run SkinToneClassifier on a temporary in-memory upload and return its first face."""
    import stone

    suffix = ".jpg"
    if image_bytes.startswith(b"\x89PNG\r\n\x1a\n"):
        suffix = ".png"
    elif image_bytes.startswith(b"RIFF") and image_bytes[8:12] == b"WEBP":
        suffix = ".webp"
    with tempfile.TemporaryDirectory(prefix="skin-tone-") as temp_dir:
        temp_path = os.path.join(temp_dir, "upload" + suffix)
        with open(temp_path, "wb") as temp:
            temp.write(image_bytes)
        # default new_width=250 misses faces in full-body photos; 1000 finds them in ~3-8 s
        result = stone.process(temp_path, image_type="color", new_width=1000, return_report_image=False)
        faces = result.get("faces") or []
        # with no face found, stone measures the whole photo and labels it face_id "NA"
        if not faces or str(faces[0].get("face_id")) == "NA":
            raise NoFaceError()
        face = faces[0]
        skin_hex = face.get("skin_tone")
        if not skin_hex:
            raise NoFaceError()
        return {"skin_hex": skin_hex, "tone_label": face.get("tone_label")}
