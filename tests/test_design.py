import json
from pathlib import Path
import unittest
from design.generate import generated

TOKENS=json.loads((Path(__file__).resolve().parents[1]/"design/tokens.json").read_text())
def luminance(color):
    rgb=[int(color[i:i+2],16)/255 for i in (1,3,5)]
    linear=[v/12.92 if v<=0.04045 else ((v+0.055)/1.055)**2.4 for v in rgb]
    return sum(v*k for v,k in zip(linear,(0.2126,0.7152,0.0722)))
def contrast(a,b):
    hi,lo=sorted((luminance(a),luminance(b)),reverse=True)
    return (hi+0.05)/(lo+0.05)

class Design(unittest.TestCase):
    def test_baseline_text_pairs(self):
        for theme in ("light","dark"):
            p=TOKENS[theme]
            for bg,fg in [("primary","onPrimary"),("primaryContainer","onPrimaryContainer"),
                          ("secondary","onSecondary"),("secondaryContainer","onSecondaryContainer"),
                          ("tertiary","onTertiary"),("tertiaryContainer","onTertiaryContainer"),
                          ("surface","onSurface"),("surfaceVariant","onSurfaceVariant"),
                          ("error","onError"),("errorContainer","onErrorContainer"),
                          ("inverseSurface","inverseOnSurface")]:
                with self.subTest(theme=theme,bg=bg):
                    self.assertGreaterEqual(contrast(p[bg],p[fg]),4.5)
    def test_generation(self):
        a=generated()
        self.assertEqual(a,generated())
        for theme in ("light","dark"):
            for role,color in TOKENS[theme].items():
                self.assertIn(f"--wl-{role}: {color};",a["tokens.css"])
                self.assertIn(f'"{role}" to 0xFF{color[1:]}L',a["WaveLinkTokens.kt"])
                self.assertIn(f'"{role}": "{color}"',a["tokens.ts"])

    def test_supplemental_color_roles(self):
        self.assertEqual(set(TOKENS["light"]),set(TOKENS["dark"]))
        for theme in ("light","dark"):
            p=TOKENS[theme]
            for semantic in ("Success","Warning","Info"):
                base=semantic[0].lower()+semantic[1:]
                for suffix in ("","Container"):
                    with self.subTest(theme=theme,role=base+suffix):
                        self.assertGreaterEqual(contrast(p[base+suffix],p["on"+semantic+suffix]),4.5)
            for color in ("Primary","Secondary","Tertiary"):
                base=color[0].lower()+color[1:]
                for suffix in ("Fixed","FixedDim"):
                    for fg in ("Fixed","FixedVariant"):
                        self.assertGreaterEqual(contrast(p[base+suffix],p["on"+color+fg]),4.5)
            for bg in ("surfaceDim","surfaceBright","surfaceContainerLowest","surfaceContainerLow","surfaceContainer","surfaceContainerHigh","surfaceContainerHighest"):
                self.assertGreaterEqual(contrast(p[bg],p["onSurface"]),4.5)
            self.assertGreaterEqual(contrast(p["outline"],p["surface"]),3)
    def test_typography_and_motion_generation(self):
        a=generated()
        for role,spec in TOKENS["typography"].items():
            self.assertIn(f'--wl-{role}-size: {spec["size"]/16:g}rem;',a["tokens.css"])
            self.assertIn(f'"{role}" to TypographyToken',a["WaveLinkTokens.kt"])
        self.assertIn("prefers-reduced-motion",a["tokens.css"])
        for key in ("spacing","radii","cardRadius","motion_ms","accessibility"):
            self.assertIn("export const "+key,a["tokens.ts"])
