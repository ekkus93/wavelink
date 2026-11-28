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
