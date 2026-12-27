"""Décors des jeux, rendus avec Blender Cycles. Usage : fonds.py nom sortie.png largeur echantillons (nom : plage, dunes, automne, aurore, cerisiers, savane, lavande, iles, ocean, grece)"""
import os, sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from base import *
import base
nom, out, W, SPP = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); H = round(W*.62); R = lambda **k: render(out, W, H, SPP, **k)
def herbe(X, Y, a, b, s1=21): n1 = noise(X[..., 0]/7, Y[..., 0]/7, s1, 5)[..., None]; n2 = noise(X[..., 0]/1.3, Y[..., 0]/1.3, 22, 4)[..., None]; return mix(lin(a), lin(b), n1)*(.72+.56*n2)

def plage():
    rng = start(3)
    def h(x, y):
        d = y+5*np.sin(x/26+1.2); z = 1.5*(1-smooth(14, 34, d))-2.2*smooth(28, 60, d)+.25*noise(x/7, y/7, 3, 4)*(1-smooth(24, 34, d))
        return z+bosse(x, y, -105, 175, 34, 26)*(.6+.8*noise(x/14, y/14, 5, 5))+bosse(x, y, 125, 215, 44, 40)*(.6+.8*noise(x/16, y/16, 6, 5))+bosse(x, y, 20, 330, 60, 30)*(.6+.8*noise(x/20, y/20, 8, 5))
    def col(X, Y, Z, s):
        n = noise(X[..., 0]/2, Y[..., 0]/2, 9, 5)[..., None]; sand = mix(lin("E8BE74"), lin("F8DC9C"), n); g = herbe(X, Y, "2C8A3C", "5FB244")
        c = mix(sand, g, smooth(1.2, 3.5, Z)*(Y > 90)); return mix(c, lin("8D8478"), smooth(1.1, 1.8, s)*(Z > 3))
    terrain(h, col); water("1FD3C6", "0A6FC0", 24, 85, -.3, .06, .09, .35)
    P = [palmier(1, .28), palmier(2, .15), palmier(3, .4)]
    for x, y, k, a, i in ((-14.5, 25, 10.5, .3, 0), (-19, 31, 12, 3.4, 1), (-11.5, 34, 9.5, 2.6, 2), (14.2, 23, 10, 2.9, 0), (18.5, 30, 12.5, .2, 1), (12.5, 35, 9, 3.6, 2), (24, 38, 12, 2.2, 0)): put(P[i], x, y, float(h(x, y))-.2, k, a)
    scatter(P, 90, h, 120, 260, (6, 9), lambda x, y, z: 1 < z < 26, spread=1)
    T = [touffe("4FAE4E", i) for i in range(3)]; scatter(T, 60, h, 16, 30, (.5, 1.1), lambda x, y, z: abs(x) > 8 and z > .5)
    st = Objet(mat("FF7A59")); st.add([(math.cos(i*math.pi/5)*(1 if i % 2 == 0 else .42), math.sin(i*math.pi/5)*(1 if i % 2 == 0 else .42), 0) for i in range(10)]+[(0, 0, .25)], [(i, (i+1) % 10, 10) for i in range(10)]); st = st.mesh(False)
    for x, y in ((-6, 17), (4, 19), (10.4, 17.5), (-1, 21)): put(st, x, y, float(h(x, y))+.04, .38)
    G = [rocher(c, i, .35) for i, c in enumerate(("E9E2D3", "CFC3B0", "FFFFFF"))]; scatter(G, 90, h, 14, 30, (.05, .16), lambda x, y, z: z > 0)
    pa = Objet(mat("FF5A5F"), mat("FFFFFF"), mat("C9A06A")); pa.lathe([(1.5, 2.1), (1.15, 2.42), (.6, 2.62), (.01, 2.7)], k=16, sector=lambda j: (j//2) % 2); pa.tube([(0, 0, 0), (0, 0, 2.7)], .045, 2); put(pa.mesh(), 11.2, 20.5, float(h(11.2, 20.5)), 1, 0, .12)
    ch = Objet(mat("2FA8E0"), mat("C9A06A")); ch.box((0, 0, .45), (.8, 1.5, .08), 0).box((0, .95, .8), (.8, .08, .95), 0, rx=-.5)
    for a in (-.35, .35):
        for b in (-.6, .6): ch.box((a, b, .2), (.07, .07, .45), 1)
    for x in (10.3, 12): put(ch.mesh(False), x, 19.6, float(h(x, 19.6)), 1, math.pi+.15)
    bo = Objet(mat("FFFFFF", .5), mat("E4572E")); bo.blob((0, 0, .2), (2.4, .7, .6), 1, 3, 0).tube([(0, 0, .4), (0, 0, 6)], .06, 0); bo.add([(.15, 0, .9), (2.3, 0, 1.0), (.15, 0, 5.8), (-.15, 0, 1.1), (-1.9, 0, 1.1), (-.15, 0, 5)], [(0, 1, 2), (3, 4, 5)], 0); b = bo.mesh(); put(b, 45, 88, -.3, 1.5, .3); put(b, -52, 105, -.3, 1.5, 2.9); put(b, 4, 130, -.3, 1.4, .1)
    sky([(0, "E8F6F4"), (.07, "7FD0F7"), (.34, "0F6FDE")], "FFFFFF", .55, .67); sunlight(50, 48, "FFE9C0", 3.7); haze("A9DDF3", 130, 520, .42); R(exposure=.05)

def dunes():
    rng = start(5)
    def h(x, y):
        a = noise(x/60+y/200, y/34, 13, 3, True)**1.6*8*smooth(20, 80, y)+noise(x/18, y/14, 14, 3, True)*1.6
        mesa = 0
        for cx, cy, r, z in ((-140, 235, 34, 40), (-95, 285, 24, 52), (150, 250, 40, 46), (95, 300, 20, 58), (30, 320, 30, 26)):
            d = np.hypot(x-cx, (y-cy)*.9)/r+.25*noise(x/9, y/9, 15, 4); mesa = np.maximum(mesa, z*(1-smooth(.86, 1.06, d))+z*.35*(1-smooth(1, 1.7, d)))
        return a+mesa-3.4*np.exp(-(((x-19)/9)**2+((y-39)/6)**2)*1.0)
    def col(X, Y, Z, s):
        n = noise(X[..., 0]/3, Y[..., 0]/3, 9, 5)[..., None]; sa = mix(lin("F2AE4E"), lin("FFD98A"), n); st = .5+.5*np.sin(Z*1.5+3*n); ro = mix(lin("B5502F"), lin("DE8150"), st); k = smooth(.5, 1.0, s)*(Y > 150); return mix(sa, ro, np.maximum(k, (Z > 17)*1.))
    terrain(h, col, n=700)
    water("2FA7A0", "2FA7A0", 0, 1, float(h(19, 39))+1.5, .04, .05) if False else None
    P = [palmier(1, .22), palmier(2, .1), palmier(4, .3)]
    for x, y, k, a, i in ((15.5, 27, 9.5, 2.8, 0), (19, 31, 11.5, .3, 1), (13.4, 33, 8, 3.8, 2), (22, 36, 10, 1, 0), (-15.5, 27, 9.5, .4, 2), (-19.5, 33, 11, 3.3, 1), (-30, 60, 10, 1, 0), (-26, 57, 8.5, 3, 1), (36, 70, 10, 2, 2)): put(P[i], x, y, float(h(x, y))-.2, k, a)
    ca = Objet(mat("5E8C4A")); ca.tube([(0, 0, -.1), (0, 0, 1.75), (0, 0, 1.95)], [.2, .19, .08], 0, 10).tube([(0, 0, .8), (.45, 0, .85), (.5, 0, 1.0), (.5, 0, 1.5)], [.11, .12, .12, .07], 0, 9).tube([(0, 0, 1.05), (-.38, 0, 1.1), (-.42, 0, 1.2), (-.42, 0, 1.6)], [.1, .11, .11, .06], 0, 9); ca = ca.mesh()
    for x, y, k in ((10.8, 20, 1.5), (-11.6, 19.5, 1.7), (-8, 25, 1.3), (3, 28, 1.4), (26, 48, 2), (-40, 80, 2.4), (52, 95, 2.4)): put(ca, x, y, float(h(x, y)), k, rng.uniform(-.4, .4))
    T = [touffe("B58A3C", i, 12) for i in range(3)]; scatter(T, 130, h, 13, 60, (.35, .9)); G = [rocher(c, i, .6) for i, c in enumerate(("B8693F", "9C5434", "D08A55"))]; scatter(G, 90, h, 14, 90, (.12, .7), power=1.4)
    te = Objet(mat("F4E3C3"), mat("C2334A"), mat("6B4425")); te.lathe([(1.7, 0), (1.55, 1.1), (.05, 2.9)], k=16, sector=lambda j: 1 if j % 4 == 0 else 0); te = te.mesh(False); put(te, 24, 45, float(h(24, 45)), 1.4, .2); put(te, -34, 66, float(h(-34, 66)), 1.5, .2)
    sky([(0, "FFD08A"), (.10, "FF9E6B"), (.28, "D97BA6"), (.65, "4B4FA8")], "FFD9B0", .56, .72, (2, 2, 11), sun=((.19, 1, .055), "FFF3C8", 3.0, "FF9A3D", .6)); sunlight(24, 122, "FFCF8A", 3.6); sunlight(40, 20, "D9C2FF", .9); haze("FFB88A", 110, 480, .5); R(exposure=.22)

def automne():
    rng = start(7)
    def h(x, y):
        d = y+6*np.sin(x/34+.6); near = 1.3*(1-smooth(12, 28, d))-1.6*smooth(24, 34, d)+.4*noise(x/8, y/8, 3, 4)*(1-smooth(20, 32, d)); far = 14*smooth(70, 130, d)*(.35+noise(x/40, y/40, 7, 5)); side = 7*smooth(24, 60, abs(x)+.1*d)*smooth(18, 60, d)*noise(x/20+5, y/20, 5, 4)
        return near+side+far+44*smooth(170, 280, d)*noise(x/80+3, y/80, 9, 6, True)**1.6
    def col(X, Y, Z, s):
        n = noise(X[..., 0]/4, Y[..., 0]/4, 9, 5)[..., None]; g = herbe(X, Y, "A8A33A", "D9B24A"); l = mix(lin("C4622D"), lin("E8A33D"), n); c = mix(g, l, smooth(.45, .7, n)); return mix(c, mix(lin("8C6B86"), lin("B58AA0"), n), smooth(150, 230, Y))
    terrain(h, col); water("3D7C8C", "2B5F86", 30, 90, -.35, .04, .07)
    A = [feuillu(a, b, i) for i, (a, b) in enumerate((("E8662A", "F08A2E"), ("D93A2B", "E85A2F"), ("F2B02E", "F6C94A"), ("C24A26", "E07A2C"), ("F09A2C", "E8662A")))]; F = [sapin("3B7048"), sapin("2F6244")]
    dry = lambda x, y, z: z > .15 and not (y < 62 and abs(x) < 13+y*.25)
    scatter(A, 1500, h, 34, 190, (5.5, 9), dry, spread=.95, power=1.1); scatter(F, 260, h, 40, 190, (7, 11), dry, spread=.95)
    A = [feuillu(a, b, i, fin=True) for i, (a, b) in enumerate((("DE5A22", "F39A35"), ("C8301F", "EC6A35"), ("E8A020", "FBD45E"), ("B8431F", "E8862F"), ("E88A20", "F6B84A")))]
    for x, y, k, i in ((-14, 21, 8, 0), (-19, 27, 10, 2), (14.5, 21, 8.5, 1), (19.5, 28, 10.5, 4), (24, 36, 10, 2), (-26, 37, 10, 1)): put(A[i], x, y, float(h(x, y)), k)
    L = [Objet(mat(c)).add([(0, -1, 0), (.7, 0, .25), (0, 1, 0), (-.7, 0, .25)], [(0, 1, 2, 3)]).mesh(False) for c in ("E8662A", "D93A2B", "F2B02E", "F6C94A", "B8481F")]; scatter(L, 11000, h, 3, 27, (.05, .13), lambda x, y, z: z > 0, sink=-.3, margin=5)
    T = [touffe("BFA23E", i) for i in range(3)]; scatter(T, 420, h, 4, 27, (.25, .6), lambda x, y, z: z > .1)
    po = Objet(mat("8B5E3C"), mat("6B4425"))
    for i in range(16): po.box((0, i*.62, 1.0), (2.2, .54, .12), i % 2)
    for i in range(5):
        for a in (-1.05, 1.05): po.tube([(a, i*2.3+.2, -2), (a, i*2.3+.2, 1.7)], .1, 1, 8)
    put(po.mesh(False), 9.5, 21, -.25, 1, -.32)
    ba = Objet(mat("B23A2E"), mat("F0DDB8")); ba.blob((0, 0, .1), (1.0, 2.2, .55), 0, 3, 0, cut=-.9); pass
    sky([(0, "FFE0A8"), (.07, "F6D9BC"), (.17, "8FC3EE"), (.4, "2F78D2")], "FFF6E8", .54, .68); sunlight(34, 62, "FFDCA0", 4); haze("E9CDB8", 110, 440, .5); R(exposure=.22)

def aurore():
    rng = start(9)
    def h(x, y):
        d = y+6*np.sin(x/38); near = 1.2*(1-smooth(12, 30, d))-1.4*smooth(24, 34, d)+.5*noise(x/9, y/9, 3, 4)*(1-smooth(20, 34, d)); side = 9*smooth(26, 75, abs(x)+.12*d)*noise(x/24+5, y/24, 5, 5)*smooth(18, 60, d)
        return near+side+12*smooth(95, 150, d)*(.25+noise(x/46, y/46, 7, 5))+38*smooth(150, 270, d)*noise(x/92+6.2, y/92+1.7, 9, 7, True)**2.1
    def col(X, Y, Z, s): n = noise(X[..., 0]/5, Y[..., 0]/5, 9, 5)[..., None]; return mix(mix(lin("DCE9FA"), lin("FFFFFF"), n), lin("6F7FA8"), smooth(.9, 1.5, s)*.7)
    terrain(h, col); water("274E86", "2B5C9A", 30, 90, -.35, .10, .03)
    F = [sapin("1F5A4C", "EAF3FF"), sapin("276651", "FFFFFF"), sapin("1A4F48", "DDEBFF")]; ok = lambda x, y, z: z > .1 and not (y < 60 and abs(x) < 15+y*.25) and noise(x/16, y/16, 31, 3) > .4
    scatter(F, 1500, h, 24, 190, (4.5, 8), ok, spread=1)
    for x, y, k in ((-13.5, 21, 8), (-17, 25, 10.5), (-21, 32, 11), (13.8, 21, 8.5), (18, 26, 11), (22, 34, 11)): put(F[int(k*2) % 3], x, y, float(h(x, y))-.1, k)
    ch = Objet(mat("7A4A2C"), mat("FFFFFF"), mat("FFC861", emit=14), mat("5A3520")); ch.box((0, 0, 1.1), (4, 3, 2.2), 0).roof((0, 0, 2.2), (4, 3, 1.6), 1, .35).box((-.95, -1.52, 1.2), (.8, .06, .8), 2).box((.95, -1.52, 1.2), (.8, .06, .8), 2).box((0, -1.52, .8), (.75, .05, 1.6), 3).box((1.3, .4, 3.5), (.5, .5, 1.2), 3)
    c = ch.mesh(False)
    for x, y, a in ((20.5, 50, -.35), (-27, 66, .4), (6, 78, 0)): z = float(h(x, y)); put(c, x, y, z-.1, 1.5, a); lamp(x-1.5*math.sin(-a), y-4.5, z+2, "FFB650", 900, .5)
    G = [rocher(c, i, .5) for i, c in enumerate(("F4F9FF", "E3EEFC"))]; scatter(G, 260, h, 10, 28, (.1, .5), lambda x, y, z: z > 0)
    # Aurore : des rideaux lumineux, plus denses en bas
    m = bpy.data.materials.new("aurore"); m.use_nodes = True; m["sansbrume"] = 1; t = m.node_tree; t.nodes.clear(); L = t.links.new; o = t.nodes.new("ShaderNodeOutputMaterial"); uv = t.nodes.new("ShaderNodeVertexColor"); uv.layer_name = "Col"; se = t.nodes.new("ShaderNodeSeparateColor"); L(uv.outputs[0], se.inputs[0])
    cr = ramp(t, [(0, "3BFFB0"), (.45, "35E0C8"), (1, "9A5BFF")]); L(se.outputs[0], cr.inputs[0]); em = t.nodes.new("ShaderNodeEmission"); em.inputs[1].default_value = 1.35; L(cr.outputs[0], em.inputs[0]); tr = t.nodes.new("ShaderNodeBsdfTransparent"); mx = t.nodes.new("ShaderNodeMixShader"); L(se.outputs[1], mx.inputs[0]); L(tr.outputs[0], mx.inputs[1]); L(em.outputs[0], mx.inputs[2]); L(mx.outputs[0], o.inputs[0])
    for q, (y0, a, base_z, hh, ph, wide) in enumerate(((560, 60, 62, 170, .3, 1), (640, 80, 100, 210, 2.1, 1), (720, 60, 150, 260, 4.4, 1))):
        nx, nz = 420, 26; vs = []; cs = []; fs = []
        for i in range(nx):
            u = i/(nx-1); x = (u-.5)*1500*wide; yy = y0+a*math.sin(u*9+ph)+a*.5*math.sin(u*21+ph*2); ray = .35+.65*float(noise(np.array(u*46+q*9), np.array(.5), 41, 3)); en = float(smooth(0, .12, u)*(1-smooth(.88, 1, u)))*float(smooth(.25, .6, noise(np.array(u*5+q*3), np.array(.2), 43, 2)))
            for j in range(nz): v = j/(nz-1); vs.append((x, yy, base_z+24*math.sin(u*7+ph)+v*hh)); cs.append((v, min(1, 1.25*en*ray*float(smooth(0, .07, v))*(1-v)**1.5), 0, 1))
        for i in range(nx-1): fs += [(i*nz+j, (i+1)*nz+j, (i+1)*nz+j+1, i*nz+j+1) for j in range(nz-1)]
        me = bpy.data.meshes.new("a"); me.from_pydata(vs, [], fs); k = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT"); k.data.foreach_set("color", np.array(cs, "f4").reshape(-1)); me.materials.append(m); C_ = bpy.data.objects.new("a", me); bpy.context.collection.objects.link(C_)
    sky([(0, "3E5FA8"), (.2, "1E3A86"), (.7, "0B1B52")], strength=1.0, stars=1.0); sunlight(42, 45, "BFD4FF", 1.5); haze("3A5CA6", 100, 420, .55); S = bpy.context.scene; S.cycles.transparent_max_bounces = 12; R(exposure=.55, look="AgX - Medium High Contrast", bounces=6)

def cerisiers():
    rng = start(11)
    def h(x, y):
        d = y+6*np.sin(x/30+2); near = 1.4*(1-smooth(12, 30, d))-1.6*smooth(25, 36, d)+.4*noise(x/9, y/9, 3, 4)*(1-smooth(20, 34, d)); hill = 12*smooth(75, 130, d)*(.3+noise(x/40, y/40, 7, 5))
        r = np.hypot(x-70, y-420); fuji = 118*np.maximum(0, 1-(r/250))**1.75; return near+hill+np.minimum(fuji, 96+3*noise(x/8, y/8, 4, 3))+1.5*noise(x/10, y/10, 5, 4)*smooth(200, 260, y)
    def col(X, Y, Z, s):
        n = noise(X[..., 0]/7, Y[..., 0]/22, 9, 5)[..., None]; g = herbe(X, Y, "6DB84A", "A9D65A"); c = mix(g, mix(lin("5A7FB0"), lin("7D9CC8"), n), smooth(170, 230, Y)); return mix(c, lin("FFFFFF"), smooth(54, 66, Z+34*(n-.5)))
    terrain(h, col, far=520, n=680); water("4FB0C9", "3F8FC4", 30, 100, -.35, .05, .06)
    A = [feuillu(a, b, i+3, "5B3B33") for i, (a, b) in enumerate((("FB86B4", "FFB0CE"), ("FF9DC4", "FFC8DC"), ("F0709F", "FF9DC0")))]; F = [sapin("4E8F55"), sapin("3F7F50")]
    dry = lambda x, y, z: z > .15 and not (y < 60 and abs(x) < 14+y*.25); scatter(A, 420, h, 36, 150, (5.5, 9), dry, spread=.95); scatter(F, 420, h, 60, 170, (5, 9), dry, spread=.95)
    A = [feuillu(a, b, i+3, "4A2E28", True) for i, (a, b) in enumerate((("F77FB0", "FFC0D8"), ("FF9AC2", "FFD6E6"), ("EE6BA2", "FFABCB")))]
    for x, y, k, i in ((-14, 21, 9, 0), (-19.5, 28, 11, 1), (14.8, 21.5, 9.5, 2), (20, 29, 11.5, 1), (25, 38, 11, 0), (-27, 39, 11, 2)): put(A[i], x, y, float(h(x, y))-.1, k)
    to = Objet(mat("E03A2A", .5), mat("2A2430")); w = 2.6
    for a in (-1, 1): to.tube([(a*w, 0, -1.5), (a*w*.94, 0, 5.4)], [.26, .22], 0, 14).box((a*w, 0, 0), (.75, .75, .5), 1)
    to.box((0, 0, 4.1), (6.6, .3, .36), 0).box((0, 0, 4.8), (.4, .3, 1.1), 0)
    n = 12; vs = []; fs = []
    for i in range(n+1): x = (i/n-.5)*8.4; z = 5.45+.5*(abs(x)/4.2)**2.4; vs += [(x, -.32, z), (x, .32, z), (x, .38, z+.42), (x, -.38, z+.42)]
    for i in range(n): fs += [(i*4+j, i*4+(j+1) % 4, i*4+4+(j+1) % 4, i*4+4+j) for j in range(4)]
    to.add(vs, fs, 0).add([(x, y, z+.45) for x, y, z in vs[::1]], fs, 1) if False else to.add(vs, fs+[(0, 3, 2, 1), (n*4, n*4+1, n*4+2, n*4+3)], 0)
    T = to.mesh(False); put(T, 21, 47, -.4, 1.5, -.2); put(T, -5, 62, -.4, 1.25, .1)
    la = Objet(mat("C9C6BE"), mat("FFE3A0", emit=4)); la.box((0, 0, .1), (.9, .9, .2), 0).tube([(0, 0, .2), (0, 0, 1.2)], .17, 0).box((0, 0, 1.3), (.8, .8, .15), 0).box((0, 0, 1.62), (.5, .5, .5), 1).lathe([(.75, 1.87), (.35, 2.15), (.08, 2.25), (.02, 2.45)], 0, 4)
    for x, y in ((-10.6, 18.5), (10.8, 18.2), (-9.5, 26)): put(la.mesh(False), x, y, float(h(x, y)), .95, .6)
    fl = [boule("FFC2D8", 1), boule("FFE3EE", 1), boule("7CC24E", 1), boule("9AD45A", 1)]; scatter(fl[2:], 7000, h, 5, 27, (.05, .12), lambda x, y, z: z > 0, sink=0, margin=5); scatter(fl[:2], 3500, h, 5, 27, (.03, .06), lambda x, y, z: z > 0, sink=-2, margin=5)
    pe = Objet(mat("FFC2D8")).add([(0, -1, 0), (.6, 0, .2), (0, 1, 0), (-.6, 0, .2)], [(0, 1, 2, 3)]).mesh(False)
    for i in range(150): y = rng.uniform(16, 60); put(pe, rng.uniform(-.7, .7)*y, y, rng.uniform(1, 14), .11, tilt=3)
    sky([(0, "FFE9E6"), (.08, "BFDDF8"), (.36, "2F84E2")], "FFFFFF", .54, .67); sunlight(46, 52, "FFEACB", 3.7); haze("C3D8F2", 130, 640, .45); R(exposure=.08)

def savane():
    rng = start(13)
    def h(x, y): return .8*noise(x/16, y/16, 3, 4)*smooth(4, 18, y)+7*smooth(70, 170, y)*(.2+noise(x/50, y/50, 7, 4))+bosse(x, y, -85, 330, 70, 60, 1.6)*(.8+.4*noise(x/16, y/16, 5, 5))+bosse(x, y, 60, 360, 120, 34)
    def col(X, Y, Z, s): n = noise(X[..., 0]/4, Y[..., 0]/4, 9, 5)[..., None]; c = mix(lin("DDB24A"), lin("F5DC7C"), n); c = mix(c, lin("B9743A"), smooth(.62, .74, n)); c = mix(c, lin("8A5A70"), smooth(200, 300, Y)); return mix(c, lin("FFF1E0"), smooth(44, 52, Z+8*(n-.5)))
    terrain(h, col, far=420)
    A = [acacia(i, a, b) for i, (a, b) in enumerate((("6FA03E", "4C7F34"), ("82AE48", "5B8C3A"), ("5E9438", "427530")))]
    for x, y, k, i in ((-15.5, 24, 9.5, 0), (15.8, 23, 9, 1), (23, 40, 13, 2), (-27, 44, 13, 1), (-8, 58, 11, 2), (7, 80, 12, 0)): put(A[i], x, y, float(h(x, y))-.1, k)
    scatter(A, 130, h, 60, 240, (8, 13), lambda x, y, z: True, spread=.9)
    T = [touffe(c, i, 18, .42, .3) for i, c in enumerate(("E6C255", "F6DC7E", "CDA444", "B9B24C"))]; scatter(T, 5200, h, 8, 60, (.5, 1.15), spread=.75, power=1.7, margin=5); scatter(T, 2500, h, 50, 130, (1, 1.7), spread=.8)
    # Girafes et éléphants, au loin
    g = Objet(mat("E0A04A"), mat("8A4B22")); g.blob((0, 0, 2.6), (1.15, .5, .62), 0, 2, 0)
    for a in (-.75, .75):
        for b in (-.22, .22): g.tube([(a, b, 0), (a, b, 2.4)], [.09, .13], 0, 7)
    g.tube([(.9, 0, 2.9), (1.5, 0, 4.2), (1.75, 0, 5.3)], [.3, .2, .15], 0, 9).blob((2.05, 0, 5.4), (.42, .17, .2), 0, 2, 0).tube([(1.8, .08, 5.5), (1.78, .1, 5.85)], .035, 1, 5).tube([(1.8, -.08, 5.5), (1.78, -.1, 5.85)], .035, 1, 5).tube([(-1.1, 0, 2.8), (-1.3, 0, 1.7)], .04, 1, 5)
    q = np.random.default_rng(2)
    for i in range(26): a = q.uniform(0, 6.28); u = q.uniform(-.85, .85); g.blob((1.08*u, .49*math.cos(a)*math.sqrt(1-u*u), 2.6+.6*math.sin(a)*math.sqrt(1-u*u)), (.14, .1, .13), 1, 1, .2, i)
    for i in range(9): t = i/9; g.blob((.95+.7*t, -.22+.08*t, 3.1+2.1*t), (.09, .06, .12), 1, 1, .2, i)
    G = g.mesh()
    for x, y, k, a in ((24.5, 47, 1.25, 2.7), (29, 52, 1.0, .4), (-30, 62, 1.3, .3), (2, 66, 1.2, .2)): put(G, x, y, float(h(x, y)), k, a)
    e = Objet(mat("8F8A94"), mat("FFF6E6")); e.blob((0, 0, 2), (1.7, 1.05, 1.15), 0, 2, .04).blob((1.75, 0, 2.55), (.75, .65, .75), 0, 2, 0).tube([(2.3, 0, 2.4), (2.75, 0, 1.6), (2.8, 0, .7), (3.05, 0, .5)], [.28, .2, .14, .1], 0, 9)
    for a in (-1, 1): e.blob((1.4, a*.85, 2.6), (.5, .14, .7), 0, 2, 0).tube([(2.25, a*.28, 2.15), (2.75, a*.34, 1.85), (3.1, a*.34, 2.05)], [.08, .06, .02], 1, 7)
    for a in (-1, 1):
        for b in (-.5, .5): e.tube([(a, b, 0), (a, b, 1.7)], [.3, .33], 0, 10)
    E_ = e.mesh(); put(E_, -21, 50, float(h(-21, 50)), 1.1, .5); put(E_, -24.5, 53, float(h(-24.5, 53)), .75, .4); put(E_, 40, 82, float(h(40, 82)), 1.3, 3)
    sky([(0, "FFE59A"), (.06, "FFC25E"), (.16, "FF8B62"), (.30, "C8649A"), (.6, "5B4BA8")], "FFD0B0", .57, .72, (2, 2, 12), sun=((.30, 1, .115), "FFF6D0", 4.2, "FFB23D", .45)); sunlight(26, 128, "FFD28A", 3.4); sunlight(45, 20, "FFE2C8", 1.6); haze("FFC27C", 100, 480, .48); R(exposure=.12)

def lavande():
    rng = start(17)
    def h(x, y): return .5*noise(x/20, y/20, 3, 3)+16*smooth(80, 180, y)*(.2+noise(x/60, y/60, 7, 4))+60*smooth(210, 330, y)*noise(x/110+1.2, y/110+.4, 9, 6, True)**1.5
    def col(X, Y, Z, s):
        n = noise(X[..., 0]/5, Y[..., 0]/5, 9, 5)[..., None]; soil = mix(lin("C9A46A"), lin("B0C25A"), smooth(.4, .6, n)); g = herbe(X, Y, "8DB04A", "C6CC62"); p = noise(X[..., 0]/26, Y[..., 0]/16, 12, 2)[..., None]; g = mix(g, lin("E3C75A"), smooth(.55, .6, p)); c = mix(soil, g, smooth(70, 80, Y)); return mix(c, mix(lin("9C93B8"), lin("D9D2E2"), n), smooth(200, 280, Y))
    terrain(h, col, far=400)
    L = []
    for i, (a, b) in enumerate((("8A5BD6", "6F8F4A"), ("9D6FE6", "7C9A50"), ("7B4CC8", "6F8F4A"))):
        r = np.random.default_rng(i); o = Objet(mat(a), mat(b)); o.blob((0, 0, .16), (.36, .36, .2), 1, 1, .1, i)
        for j in range(26): q = r.uniform(0, 6.28); w = r.uniform(.05, .42); z = .62-.35*w; o.tube([(w*.5*math.cos(q), w*.5*math.sin(q), .2), (w*math.cos(q), w*math.sin(q), z), (w*1.08*math.cos(q), w*1.08*math.sin(q), z+.2)], [.012, .035, .02], 0, 4)
        L.append(o.mesh(False))
    # Les rangs fuient vers un point de l'horizon
    for r in range(-46, 47):
        y = 8.0
        while y < 78:
            x = r*1.55+.0*y
            if abs(x) < 5+y*.76: put(L[rng.integers(3)], x+rng.uniform(-.06, .06), y, float(h(x, y))-.03, rng.uniform(.95, 1.25))
            y += .62+y*.006
    Y_ = cypres(); O = [feuillu("8FA66A", "A8BC80", 5), feuillu("7C9A5A", "93AE6C", 6)]
    for x, y, k in ((17.5, 27, 10), (20, 30, 11.5), (23, 34, 12), (-18.5, 28, 11), (-22, 33, 12.5), (-26, 39, 12)): put(Y_, x, y, float(h(x, y)), k)
    scatter([Y_], 60, h, 82, 190, (9, 14), spread=.9); scatter(O, 260, h, 82, 200, (5, 9), spread=.95)
    ma = Objet(mat("EAD3A6"), mat("C9653A"), mat("7FA6C9"), mat("8A6A48")); ma.box((0, 0, 2), (8, 5, 4), 0).roof((0, 0, 4), (8, 5, 1.7), 1, .3).box((-5.4, .3, 1.4), (3.2, 4, 2.8), 0).roof((-5.4, .3, 2.8), (3.2, 4, 1.2), 1, .25).box((0, -2.53, 1.1), (1.1, .08, 2.2), 3)
    for x in (-2.6, 2.6): ma.box((x, -2.53, 1.5), (.9, .08, 1.3), 2).box((x, -2.53, 3.2), (.8, .08, .9), 2)
    ma.box((0, -2.53, 3.2), (.8, .08, .9), 2); M = ma.mesh(False); put(M, 37, 66, float(h(37, 66)), 1.35, -.35); put(M, -52, 96, float(h(-52, 96)), 1.4, .4); put(M, 8, 100, float(h(8, 100)), 1.2, .1)
    for x, y in ((29, 60), (46, 68), (-43, 92)): put(Y_, x, y, float(h(x, y)), 12)
    put(O[0], 31, 58, float(h(31, 58)), 8)
    sky([(0, "FFEBCB"), (.07, "BFE0F8"), (.34, "1F78DE")], "FFFFFF", .56, .68); sunlight(40, 58, "FFE6B8", 4.2); haze("CFD8F0", 130, 520, .5); R(exposure=.18)

def iles():
    rng = start(19)
    A = [feuillu("5DB84E", "8AD15A", 1), feuillu("3F9F4F", "6FC455", 2), feuillu("FF9EC2", "FFC2D8", 3, "5B3B33")]; F = [sapin("2F8650"), sapin("46A058")]; Fl = [boule(c, 1) for c in ("FFFFFF", "FFD84A", "FF8FB0")]
    def ile(x, y, z, r, seed, n=9, house=None, fall=False):
        q = np.random.default_rng(seed); o = Objet(mat("6CC24A"), mat("A07A5A"), mat("7E5F4A")); k = 26; w = 1+.25*(np.array([noise(math.cos(2*math.pi*j/k)*1.3+5, math.sin(2*math.pi*j/k)*1.3+5, seed, 3) for j in range(k)])-.5)*2
        def ring(rr, zz, jit=0): return [(rr*w[j]*math.cos(2*math.pi*j/k)*(1+q.uniform(-jit, jit)), rr*w[j]*math.sin(2*math.pi*j/k)*(1+q.uniform(-jit, jit)), zz+q.uniform(-jit, jit)*rr) for j in range(k)]
        levels = [(0.02, .10, 0, 0), (.5, .085, 0, 0), (.85, .04, 0, 0), (1, -.02, 0, 0), (1.0, -.10, 0, 1), (.90, -.26, .05, 1), (.68, -.5, .08, 2), (.45, -.78, .1, 1), (.24, -1.08, .12, 2), (.03, -1.4, 0, 2)]
        vs = []; [vs.extend(ring(a, b, c)) for a, b, c, _ in levels]; o.v = [tuple(map(float, p)) for p in vs]
        for i in range(len(levels)-1): o.f += [(i*k+j, (i+1)*k+j, (i+1)*k+(j+1) % k, i*k+(j+1) % k) for j in range(k)]; o.m += [levels[i+1][3]]*k
        put(o.mesh(False), x, y, z, r, 0)
        for i in range(n):
            a = q.uniform(0, 6.28); d = math.sqrt(q.uniform())*.74; M = (F if i % 3 == 0 else A[:2] if i % 5 else A)[0 if i % 3 == 0 else q.integers(2)] if i % 4 else A[2]
            put(M, x+r*d*math.cos(a), y+r*d*math.sin(a), z+r*(.09-.06*d), r*q.uniform(.38, .6)*(.9 if r > 9 else 1)*(.62 if r > 9 else 1))
        for i in range(int(40+r*8)): a = q.uniform(0, 6.28); d = math.sqrt(q.uniform())*.9; put(Fl[i % 3], x+r*d*math.cos(a), y+r*d*math.sin(a), z+r*(.1-.075*d), r*.012)
        if house:
            m = Objet(mat("FFF3DC"), mat("E4572E"), mat("6B4425"), mat("8FD3F4")); m.box((0, 0, .5), (1.5, 1.2, 1), 0).roof((0, 0, 1), (1.5, 1.2, .8), 1, .18).box((0, -.61, .4), (.35, .04, .75), 2).box((.48, -.61, .55), (.28, .04, .3), 3).box((-.48, -.61, .55), (.28, .04, .3), 3); put(m.mesh(False), x+house[0]*r, y-r*.35, z+r*.06, r*.24, house[1])
        if fall:
            f = Objet(mat("DFF6FF", .3, .5)); n_ = 12; f.add([(a*(.09+.05*i/n_), -.1*math.sin(min(1, i/3)*1.57), .02-1.9*(i/n_)**1.2) for i in range(n_+1) for a in (-1, 1)], [(2*i, 2*i+1, 2*i+3, 2*i+2) for i in range(n_)]); put(f.mesh(), x+fall*r, y-r*.92, z, r, 0)
    ile(18.5, 31, 2.2, 6.6, 1, 6, (-.1, .3), -.35); ile(-19.5, 34, 5.0, 6.2, 2, 8); ile(38, 72, 17, 9, 3, 9, None, .3); ile(-40, 80, 20, 11, 4, 10, (.2, -.2), .3); ile(2, 95, 11, 13, 5, 13, (0, 0), .45); ile(-14, 19.5, -4, 3.6, 6, 4); ile(74, 150, 8, 15, 7, 12); ile(-90, 170, 10, 18, 8, 13); ile(30, 190, 42, 14, 9, 9); ile(-32, 230, 52, 14, 10, 8); ile(9, 24, -5, 3.2, 12, 4)
    # Mer de nuages
    N_ = [Objet(mat("FFFFFF", 1, .06)).blob((0, 0, 0), (1, .8, .55), 0, 3, .16, i).blob((.7, .1, -.1), (.7, .6, .42), 0, 3, .16, i+3).blob((-.75, 0, -.12), (.65, .6, .4), 0, 3, .16, i+6).mesh() for i in range(3)]
    for i in range(520): y = rng.uniform(26, 420); put(N_[i % 3], rng.uniform(-1, 1)*(14+y*.85), y, -9-y*.012+rng.uniform(-2, 1.5), rng.uniform(4, 8)*(1+y/170))
    for x, y, z, k in ((-26, 60, 20, 3), (30, 100, 33, 5), (-60, 140, 45, 8), (60, 170, 58, 9), (5, 200, 70, 9)): put(N_[int(k) % 3], x, y, z, (k*1.5, k, k*.7), 0)
    b = ballon(("E4572E", "FFC04A", "FFFFFF")); put(b, 27, 62, 15.5, 5, .3) if False else put(b, -9, 60, 17, 5.5, .3)
    sky([(0, "FFE9D0"), (.07, "A9DBFF"), (.34, "1F7CEC"), (1, "1450C0")], "FFFFFF", .57, .68); sunlight(44, 50, "FFECC8", 3.7); haze("BFE0FF", 110, 560, .62); R(exposure=.1, horizon=.44)

def ocean():
    rng = start(23)
    def h(x, y): return .7*noise(x/6, y/6, 3, 4)+3*smooth(14, 40, abs(x)-y*.18)*noise(x/8, y/8, 5, 4)+9*smooth(50, 110, y)*noise(x/26, y/26, 7, 4)**1.5
    def col(X, Y, Z, s): n = noise(X[..., 0]/1.2, Y[..., 0]/.6, 9, 4)[..., None]; return mix(lin("E6D9A8"), lin("FFF3CC"), n)
    terrain(h, col, far=200)
    def branche(h1, seed):
        r = np.random.default_rng(seed); o = Objet(mat(h1, .6))
        def pousse(p, d, L, w, k):
            q = p+d*L; o.tube([p, (p+q)/2+Vector(r.uniform(-.04, .04, 3)), q], [w, w*.9, w*.72], 0, 7); o.blob(q, w*.8, 0, 1, 0)
            if k:
                for _ in range(3): pousse(q, (d+Vector((r.uniform(-.8, .8), r.uniform(-.6, .6), r.uniform(-.1, .4)))).normalized(), L*.74, w*.72, k-1)
        for i in range(3): pousse(Vector((0, 0, 0)), Vector((r.uniform(-.6, .6), r.uniform(-.5, .5), 1)).normalized(), .34, .075, 3)
        return o.mesh()
    def cerveau(h1, seed): return Objet(mat(h1, .8)).blob((0, 0, .1), (.8, .8, .62), 0, 3, .22, seed).mesh()
    def tubes(h1, h2, seed):
        r = np.random.default_rng(seed); o = Objet(mat(h1, .7), mat(h2, .7))
        for i in range(8): a = r.uniform(0, 6.28); d = r.uniform(0, .35); L = r.uniform(.5, 1.2); w = r.uniform(.08, .14); x, y = d*math.cos(a), d*math.sin(a); o.lathe([(w*.7, 0), (w, L*.7), (w*1.25, L), (w*.8, L-.01), (w*.6, L-.2)], 0, 12, (x, y, 0))
        return o.mesh()
    def algue(h1, seed):
        r = np.random.default_rng(seed); o = Objet(mat(h1, .7))
        for i in range(7):
            a = r.uniform(0, 6.28); x, y = .22*math.cos(a), .22*math.sin(a); L = r.uniform(.7, 1.1); ph = r.uniform(0, 6); P = [(x+.09*math.sin(t*1.1+ph)*t/9, y+.04*math.cos(t+ph), L*t/11) for t in range(12)]
            o.add([(p[0]+s*.045*math.sin(math.pi*min(1, (j+2)/13)), p[1], p[2]) for j, p in enumerate(P) for s in (-1, 1)], [(2*j, 2*j+1, 2*j+3, 2*j+2) for j in range(11)])
        return o.mesh()
    K = [branche("FF6F61", 1), branche("FF9F45", 2), branche("E85D9E", 3), branche("FFD166", 4)]; B = [cerveau("C77DFF", 1), cerveau("FFB36B", 2), cerveau("7BD389", 3)]; U = [tubes("4CC9F0", "3A86FF", 1), tubes("F72585", "B5179E", 2), tubes("FFD23F", "F4A300", 3)]; V = [algue("2FBF71", 1), algue("56C596", 2), algue("1E9E6A", 3)]; G = [rocher(c, i, .8) for i, c in enumerate(("6D7B8D", "8A7F8D", "5B6C80"))]
    for s in (-1, 1):
        for i in range(34):
            y = rng.uniform(18, 34); x = s*(y*.49+rng.uniform(-1.5, 6)); z = float(h(x, y)); M = (K, B, U, V, K)[i % 5]; put(M[rng.integers(3)], x, y, z-.1, rng.uniform(1.6, 3.4)*(1.5 if M is V else 1))
        for x, y, k in ((13, 25, 3), (17, 30, 4.5), (22, 37, 6)): put(G[int(k) % 3], s*x, y, float(h(s*x, y)), k)
        put(K[0 if s < 0 else 2], s*12.8, 21, float(h(s*12.8, 21)), 5); put(V[0], s*15.5, 24, 1, 9); put(V[1], s*18.5, 29, 1, 11); put(K[1], s*17, 27, 3, 5)
    A_ = K+B+U+V+G; scatter(A_, 420, h, 20, 110, (1.2, 3.6), lambda x, y, z: abs(x) > y*.12 or y > 45, spread=.8, power=1.3); scatter(G+B, 160, h, 12, 30, (.12, .4))
    def poisson(a, b, c="FFFFFF"):
        o = Objet(mat(a, .5), mat(b, .5), mat("141820", .3), mat(c, .5)); o.blob((0, 0, 0), (.6, .2, .38), 0, 3, 0)
        for x, w in ((.2, .06), (-.12, .07)): o.lathe([(math.sqrt(max(0, 1-(q/.6)**2)), q) for q in (x-w, x+w)], 1, 20); n = 40; o.v[-n:] = [(p[2], p[1]*.21, p[0]*.395) for p in o.v[-n:]]
        o.add([(-.5, 0, 0), (-.95, .02, .36), (-.8, 0, 0), (-.95, -.02, -.36)], [(0, 1, 2), (0, 2, 3)], 1).add([(.15, 0, .33), (-.3, 0, .62), (-.35, 0, .26)], [(0, 1, 2)], 1).blob((.36, -.15, .08), .055, 3, 1, 0).blob((.38, -.19, .08), .032, 2, 1, 0).blob((.36, .15, .08), .055, 3, 1, 0); return o.mesh()
    Q = [poisson("FF8A2A", "FFFFFF"), poisson("FFD23F", "2A6FD8"), poisson("3A86FF", "FFD23F"), poisson("E85D9E", "FFE3EE")]
    for x, y, z, k, a, i in ((13.6, 23, 8.2, 1.7, 2.9, 0), (15.6, 25, 9.8, 1.3, 2.9, 0), (-12.8, 22, 9.6, 1.5, .2, 1), (-15.2, 25, 11.2, 1.3, .1, 1), (18.5, 32, 13, 2, .3, 2), (-19, 33, 7.6, 1.7, 3, 3), (0, 40, 10, 2, .2, 2), (5, 36, 13.5, 1.6, .2, 1), (-6, 38, 14.5, 1.7, 3, 0), (14.4, 21, 5.9, 1.2, 3, 3)): put(Q[i], x, y, z, k, a)
    for i in range(60): t = rng.uniform(0, 6.28); put(Q[1 if i < 30 else 2], (-20 if i < 30 else 24)+7*math.cos(t)*rng.uniform(.2, 1), 58+5*math.sin(t), (20 if i < 30 else 17)+3.5*rng.uniform(-1, 1), .8, .15+rng.uniform(-.15, .15))
    bu = Objet(mat("E8FBFF", .05, .25, .8)).blob((0, 0, 0), 1, 0, 2, 0).mesh()
    for i in range(150): y = rng.uniform(18, 60); x = rng.choice([-11.5, 11.8, 15.5, -17, 3])/22*y+rng.uniform(-.5, .5); put(bu, x, y, rng.uniform(2, 24), rng.uniform(.05, .2))
    # Rayons de lumière
    m = bpy.data.materials.new("rayon"); m.use_nodes = True; m["sansbrume"] = 1; t = m.node_tree; t.nodes.clear(); L = t.links.new; o = t.nodes.new("ShaderNodeOutputMaterial"); vc = t.nodes.new("ShaderNodeVertexColor"); vc.layer_name = "Col"; em = t.nodes.new("ShaderNodeEmission"); em.inputs[0].default_value = rgb("BFF6FF"); tr = t.nodes.new("ShaderNodeBsdfTransparent"); ad = t.nodes.new("ShaderNodeAddShader"); se = t.nodes.new("ShaderNodeSeparateColor"); L(vc.outputs[0], se.inputs[0]); L(se.outputs[0], em.inputs[1]); L(tr.outputs[0], ad.inputs[0]); L(em.outputs[0], ad.inputs[1]); L(ad.outputs[0], o.inputs[0])
    for i in range(16):
        x = rng.uniform(-60, 60); y = rng.uniform(55, 80); w = rng.uniform(1.2, 4); f = rng.uniform(.1, .26); vs = []; cs = []
        for z, g in ((62, 1), (30, .6), (2, 0)):
            for q, e in ((-1, 0), (0, 1), (1, 0)): vs.append((x+(62-z)*.35+q*w*(1+(62-z)/40), y, z)); cs.append((f*g*e, 0, 0, 1))
        me = bpy.data.meshes.new("r"); me.from_pydata(vs, [], [(0, 1, 4, 3), (1, 2, 5, 4), (3, 4, 7, 6), (4, 5, 8, 7)]); k = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT"); k.data.foreach_set("color", np.array(cs, "f4").reshape(-1)); me.materials.append(m); bpy.context.collection.objects.link(bpy.data.objects.new("r", me))
    sky([(0, "1478B8"), (.12, "1E97CF"), (.35, "4FD0EA"), (.7, "D6FBFF")], strength=1.0); sunlight(66, 40, "E8FBFF", 3.2, .3); haze("1A86C4", 22, 95, .93); bpy.context.scene.cycles.transparent_max_bounces = 20; R(exposure=.3, horizon=.46, focus=30, fstop=1.4, bounces=5)

def grece():
    rng = start(29)
    def h(x, y):
        cote = lambda s, e: smooth(e, e+16, s*x-y*.30)*(1-smooth(66, 92, y)); z = 1.2*(1-smooth(19, 22, y))-3*smooth(19, 24, y)
        return z+cote(1, 4.5)*(11*smooth(24, 52, y)+3+4*noise(x/9, y/9, 3, 4))+cote(-1, 5.5)*(9*smooth(24, 52, y)+3+4*noise(x/9+4, y/9, 4, 4))+bosse(x, y, -70, 260, 60, 24)*(.6+.8*noise(x/20, y/20, 5, 5))+bosse(x, y, 60, 330, 80, 34)*(.6+.8*noise(x/20, y/20, 6, 5))
    def col(X, Y, Z, s): n = noise(X[..., 0]/3, Y[..., 0]/3, 9, 5)[..., None]; r = mix(lin("C79F78"), lin("E2C7A0"), n); g = mix(lin("8FA35A"), lin("B9B56A"), n); c = mix(g, r, smooth(.35, .8, s)); c = mix(lin("F0DDB4"), c, smooth(.8, 2, Z)); return mix(c, lin("8C93B8"), smooth(180, 260, Y))
    terrain(h, col, far=420, n=700); water("1FB6CF", "0F4FB4", 18, 80, -.3, .06, .09, .35)
    W_, B_, D_ = mat("FFFFFF", .8), mat("2468D8", .45), mat("3A7BE0", .6)
    def maison(seed, dome=False):
        r = np.random.default_rng(seed); o = Objet(W_, B_, D_, mat("F2E8DA"), mat("CDAA82")); a, b, c = r.uniform(2.2, 3.4), r.uniform(2, 2.8), r.uniform(1.8, 3); o.box((0, 0, c/2), (a, b, c), 0).box((0, 0, -1.4), (a*.97, b*.97, 2.8), 4).box((0, 0, c+.06), (a+.12, b+.12, .16), 3)
        o.box((r.uniform(-.5, .5), -b/2-.02, .75), (.6, .08, 1.4), 1)
        for q in (-1, 1): o.box((q*a*.32, -b/2-.02, c*.68), (.42, .08, .55), 2)
        if dome: o.lathe([(a*.36, c), (a*.36, c+.5)], 0, 20).lathe([(a*.37*math.cos(t), c+.5+a*.37*math.sin(t)) for t in np.linspace(0, 1.55, 8)], 1, 20).tube([(0, 0, c+.5+a*.36), (0, 0, c+1.2+a*.36)], .04, 0, 5).box((0, 0, c+1.0+a*.36), (.36, .06, .06), 0)
        elif r.uniform() < .5: o.box((a*.2, .2, c+.8), (a*.5, b*.6, 1.6), 0)
        return o.mesh(False)
    M = [maison(i, i % 4 == 0) for i in range(12)]; pos = []
    for s in (1, -1):
        t = 0
        while t < 2600 and len(pos) < (95 if s > 0 else 165):
            t += 1; y = rng.uniform(26, 74); x = s*rng.uniform(y*.30+7, y*.86+6); z = float(h(x, y))
            if z < 3 or any((x-a)**2+(y-b)**2 < 5.6 for a, b in pos): continue
            pos.append((x, y)); put(M[rng.integers(12)], x, y, z, rng.uniform(.95, 1.25), -s*.35+rng.choice([0, 0, .3, -.3]))
    mo = Objet(W_, mat("8A6238"), mat("F4EAD8")); mo.lathe([(1.5, -1), (1.3, 3.2), (1.35, 3.3)], 0, 24).lathe([(1.6, 3.25), (.02, 4.7)], 1, 24)
    for i in range(8): a = i*math.pi/4; d = Vector((math.cos(a), 0, math.sin(a))); w = Vector((-d.z, 0, d.x))*.42; c = Vector((0, -1.6, 3.3)); mo.tube([c, c+d*2.6], .05, 1, 5).add([c+d*.7, c+d*2.5, c+d*2.5+w*1.3, c+d*.7+w], [(0, 1, 2, 3)], 2)
    put(mo.mesh(), 21.5, 37.5, float(h(21.5, 37.5)), 1.35, -.3); put(mo.mesh(), -41, 62, float(h(-41, 62)), 1.4, .3)
    def bougain(c1, c2, seed):
        r = np.random.default_rng(seed); o = Objet(mat("3F8A42"), mat(c1), mat(c2)); o.blob((0, 0, .3), (.42, .4, .3), 0, 2, .2, seed)
        for i in range(120): u = r.uniform(-.3, 1); a = r.uniform(0, 6.28); w = math.sqrt(1-u*u); q = r.uniform(.045, .085); o.blob((.47*w*math.cos(a), .45*w*math.sin(a), .3+.34*u), q, r.choice([0, 1, 1, 2]), 1, .2, i)
        return o.mesh(False)
    Fb = [bougain("E0348C", "F774B4", 1), bougain("C9287A", "F0589E", 2), bougain("E84C9A", "FF9ACB", 3)]
    for x, y, k in ((-9.6, 17.2, 2.0), (-12.2, 17.8, 3), (9.9, 17.2, 2.1), (12.6, 17.8, 3), (-15, 18, 3.2), (15.4, 18, 3.2)): put(Fb[int(k*3) % 3], x, y, 1.2, k)
    pot = Objet(mat("C8683E"), mat("8A4A2C")); pot.lathe([(.28, 0), (.42, .5), (.47, .75), (.5, .76), (.5, .9), (.42, .9), (.4, .8), (.01, .8)], 0, 20); O_ = [feuillu("7FA05A", "A3BC78", 5, fin=True)]
    for x in (-7.2, -3.6, 0, 3.6, 7.2): put(pot.mesh(), x, 17.9, 1.2, 1.05, 0); put(O_[0] if abs(x) in (7.2, 0) else Fb[1], x, 17.9, 2.0, 2.6 if abs(x) in (7.2, 0) else 1.2)
    ba = Objet(W_, mat("F4EDE0")); prof = [(.09, 0), (.13, .12), (.17, .3), (.08, .55), (.13, .68), (.1, .8)]
    for i in range(80): ba.lathe(prof, 0, 10, ((i-39.5)*.46, 0, .16))
    ba.box((0, 0, .08), (37, .5, .16), 0).box((0, 0, 1.02), (37, .5, .15), 0)
    for i in range(9): ba.box(((i-4)*4.6, 0, .6), (.55, .62, 1.25), 0)
    put(ba.mesh(False), 0, 18.7, 1.1, 1, 0)
    sol = Objet(mat("F3EBDD", .6), mat("DCEBF4", .6), mat("D9CDB8"))
    for i in range(-22, 22):
        for j in range(18): sol.box((i*1.0+.5, 1.5+j, -.05), (.95, .95, .1), (i+j) % 2)
    put(sol.mesh(False), 0, 0, 1.24, 1, 0)
    scatter(Fb, 60, h, 26, 74, (.9, 1.6), lambda x, y, z: z > 3, spread=.8); scatter([cypres("3F7044")], 26, h, 28, 78, (5, 7.5), lambda x, y, z: z > 4, spread=.85)
    bo = Objet(mat("FFFFFF", .5), mat("2468D8")); bo.blob((0, 0, .2), (2.0, .7, .6), 1, 3, 0, cut=-.8).blob((0, 0, .32), (1.8, .6, .42), 0, 3, 0).tube([(0, 0, .4), (0, 0, 5)], .05, 0).add([(.12, 0, .9), (2, 0, 1), (.12, 0, 4.8)], [(0, 1, 2)], 0); b = bo.mesh(); put(b, 6, 60, -.3, 1.3, .4); put(b, -9, 90, -.3, 1.4, 2.8); put(b, 18, 140, -.3, 1.6, .2)
    sky([(0, "FFF0DA"), (.07, "A6D9FA"), (.34, "1168DA")], "FFFFFF", .58, .69); sunlight(42, 52, "FFEAC4", 3.5); haze("BBD9F3", 130, 540, .45); R(exposure=.0)

globals()[nom]()
