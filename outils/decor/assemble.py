from PIL import Image, ImageDraw, ImageFilter
p=Image.open("P.png").convert("RGBA"); t=Image.open("T.png").resize(p.size, Image.LANCZOS); k=p.width/1000
o=Image.new("L",p.size,0); ImageDraw.Draw(o).ellipse([140*k,455*k,860*k,590*k],fill=120); o=o.filter(ImageFilter.GaussianBlur(22*k))
n=Image.new("RGBA",p.size,(10,40,12,255)); n.putalpha(o); p.alpha_composite(n); R="app/src/main/res/drawable-nodpi/"
import os; os.makedirs(R,exist_ok=True); q=Image.open("P.png").convert("RGB"); q.resize((1600,992),Image.LANCZOS).save(R+"paysage.webp",quality=82,method=6)
p.alpha_composite(t); p.convert("RGB").save(R+"table.webp",quality=88,method=6); p.convert("RGB").resize((1000,620)).save("c.png"); print("OK")
