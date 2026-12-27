"""Range les images de plateaux.py dans l'app. Usage : plateaux_webp.py dossier (qui contient awale.png, noir.png...)"""
import sys, os
from PIL import Image, ImageFilter
D = sys.argv[1]; R = os.path.join(os.path.dirname(__file__), "../../app/src/main/res/drawable-nodpi/")
for n in "awale othello backgammon jaipur skipbo phase10 cribbage".split():
    p = Image.open(f"{D}/{n}.png").convert("RGBA"); k = p.width/1000
    # Ombre douce sous le plateau
    a = p.getchannel("A").filter(ImageFilter.GaussianBlur(15*k)).point(lambda v: int(v*.42)); s = Image.new("RGBA", p.size, (4, 14, 20, 0)); s.putalpha(a)
    o = Image.new("RGBA", p.size, (4, 14, 20, 0)); o.paste(s, (0, int(11*k))); o.alpha_composite(p); o.save(f"{R}plateau_{n}.webp", quality=86, method=6, alpha_quality=90)
for n in "noir blanc ivoire bordeaux graine1 graine2 graine3 fiche_bleue fiche_rouge de1 de2 de3 de4 de5 de6".split():
    Image.open(f"{D}/{n}.png").convert("RGBA").save(f"{R}pion_{n}.webp", quality=92, method=6)
print(sum(os.path.getsize(R+f) for f in os.listdir(R) if f.startswith(("plateau_", "pion_")))//1024, "Ko")
