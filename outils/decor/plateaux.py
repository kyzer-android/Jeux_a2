"""Plateaux vides et pions des jeux de table, rendus avec Blender Cycles.
Usage : plateaux.py scene sortie.png largeur echantillons
Scenes : awale othello backgammon jaipur skipbo phase10 cribbage, ou un pion (noir, ivoire, de3...).
L'image d'un plateau couvre 1000 x 620, soit la scene de 844 x 390 et ses bords ; la camera est celle de scene/Scene.kt.
Ensuite : plateaux_webp.py range les images dans l'app."""
import bpy, math, random, sys, json
from bpy_extras.object_utils import world_to_camera_view as wv
from mathutils import Vector
import numpy as np
scene, out, W, SPP = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
bpy.ops.wm.read_factory_settings(use_empty=True)
S = bpy.context.scene; C = bpy.context.collection; random.seed(4)
POS = {}
FONT = None

def rgb(h, k=1):
    v = [int(h[i:i+2], 16)/255 for i in (0, 2, 4)]
    return tuple(((c/12.92) if c <= .04045 else ((c+.055)/1.055)**2.4)*k for c in v) + (1,)
def mat(name, color, rough=.5, metal=0, coat=0, sheen=0, emit=0, spec=.5):
    m = bpy.data.materials.new(name); m.use_nodes = True; b = m.node_tree.nodes["Principled BSDF"]
    for k, v in {"Base Color": rgb(color), "Roughness": rough, "Metallic": metal, "Coat Weight": coat, "Coat Roughness": .08, "Specular IOR Level": spec,
                 "Sheen Weight": sheen, "Emission Color": rgb(color), "Emission Strength": emit}.items(): b.inputs[k].default_value = v
    return m
def bump(m, scale, strength, kind="ShaderNodeTexNoise", dist=.02):
    t = m.node_tree; b = t.nodes["Principled BSDF"]
    co = t.nodes.new("ShaderNodeTexCoord"); n = t.nodes.new(kind); n.inputs["Scale"].default_value = scale
    bp = t.nodes.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = strength; bp.inputs["Distance"].default_value = dist
    t.links.new(co.outputs["Object"], n.inputs["Vector"]); t.links.new(n.outputs["Distance" if "Voronoi" in kind else 0], bp.inputs["Height"]); t.links.new(bp.outputs[0], b.inputs["Normal"])
    return m
def wood(name, dark, light, rough=.32, coat=.5, stretch=(1, 9, 9), scale=1.6):
    m = mat(name, light, rough, 0, coat); t = m.node_tree; b = t.nodes["Principled BSDF"]
    w = t.nodes.new("ShaderNodeTexNoise"); w.inputs["Scale"].default_value = scale; w.inputs["Detail"].default_value = 9; w.inputs["Distortion"].default_value = .7
    mp = t.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = stretch; co = t.nodes.new("ShaderNodeTexCoord")
    r = t.nodes.new("ShaderNodeValToRGB"); e = r.color_ramp.elements; e[0].color = rgb(dark); e[0].position = .32; e[1].color = rgb(light); e[1].position = .66
    for a, z in ((co.outputs["Object"], mp.inputs[0]), (mp.outputs[0], w.inputs["Vector"]), (w.outputs[0], r.inputs[0]), (r.outputs[0], b.inputs["Base Color"])): t.links.new(a, z)
    return m
def mesh(name, vs, fs, m, smooth=True):
    me = bpy.data.meshes.new(name); me.from_pydata(vs, [], fs); me.update()
    if smooth: me.shade_smooth()
    o = bpy.data.objects.new(name, me); o.data.materials.append(m); C.objects.link(o); return o
def outline(HX, HY, R, d=0, n=16):
    hx, hy, r = HX+d, HY+d, max(R+d, .001); p = []
    for cx, cy, a0 in ((hx-r, hy-r, 0), (-hx+r, hy-r, 90), (-hx+r, -hy+r, 180), (hx-r, -hy+r, 270)):
        for i in range(n+1):
            a = math.radians(a0+90*i/n); p.append((cx+r*math.cos(a), cy+r*math.sin(a)))
    return p
def sweep(box, d, z, profile, m, at=(0, 0)):
    vs, fs = [], []; k = len(profile); rings = [outline(*box, d+o) for o, _ in profile]; n = len(rings[0])
    for i in range(n):
        for j in range(k): vs.append((rings[j][i][0]+at[0], rings[j][i][1]+at[1], z+profile[j][1]))
    for i in range(n):
        for j in range(k): fs.append((i*k+j, ((i+1) % n)*k+j, ((i+1) % n)*k+(j+1) % k, i*k+(j+1) % k))
    return mesh("tour", vs, fs, m)
def slab(box, z, m, at=(0, 0)):
    p = outline(*box); return mesh("plan", [(x+at[0], y+at[1], z) for x, y in p], [tuple(range(len(p)))], m, False)
def oval(rx, rz, n=24, p=2.4):
    f = lambda v: math.copysign(abs(v)**(2/p), v); return [(rx*f(math.cos(2*math.pi*i/n)), rz*f(math.sin(2*math.pi*i/n))) for i in range(n)]
def edge(r, drop, inner):
    """Profil d'un chant arrondi : du plat interieur jusqu'au bas du cote."""
    arc = [(-r+r*math.sin(a), -r+r*math.cos(a)) for a in np.linspace(0, math.pi/2, 9)]
    return [(inner, 0)]+arc+[(0, -drop), (inner, -drop)]
def lathe(profile, mats, n=72):
    """Revolution d'un profil (rayon, z). Une matiere par troncon."""
    vs = [(r*math.cos(2*math.pi*i/n), r*math.sin(2*math.pi*i/n), z) for r, z in profile for i in range(n)]
    fs = [(j*n+i, j*n+(i+1) % n, (j+1)*n+(i+1) % n, (j+1)*n+i) for j in range(len(profile)-1) for i in range(n)]
    me = bpy.data.meshes.new("tour"); me.from_pydata(vs, [], fs); me.update(); me.shade_smooth_by_angle(angle=.7) if hasattr(me, "shade_smooth_by_angle") else me.shade_smooth()
    ms = [m for m in dict.fromkeys(mats)]
    for m in ms: me.materials.append(m)
    for q, f in enumerate(me.polygons): f.material_index = ms.index(mats[q//n])
    return me
def put(me, at, rot=(0, 0, 0), scale=1):
    o = bpy.data.objects.new("piece", me); o.location = at; o.rotation_euler = rot; o.scale = (scale,)*3; C.objects.link(o); return o
def text(s, at, size, m, rot=(0, 0, 0)):
    c = bpy.data.curves.new("t", "FONT"); c.body = s; c.font = FONT; c.size = size; c.align_x = "CENTER"; c.align_y = "CENTER"; c.extrude = .004
    o = bpy.data.objects.new("t", c); o.data.materials.append(m); o.location = at; o.rotation_euler = rot; C.objects.link(o); return o

brass = mat("laiton", "F0B24A", .18, 1)
leather = bump(mat("cuir", "5E0C24", .42, coat=.18), 30, .5, "ShaderNodeTexVoronoi")

def table(felt, HX=3.6, HY=2.1):
    f = bump(mat("tapis", felt, .95, sheen=.04, spec=.15), 200, .5); box = (HX, HY, .55)
    slab((HX+.05, HY+.05, .6), 0, f)
    sweep(box, .05, .04, oval(.04, .04, 16, 2), brass); sweep(box, .24, .08, oval(.19, .16), leather)
    sweep(box, .24, .243, oval(.009, .006, 8, 2), mat("fil", "FFC983", .6)); sweep(box, .45, .0, oval(.045, .045, 16, 2), brass)
    sweep(box, .36, -.45, [(-.3, .42), (.08, .42), (.08, .1), (-.02, -.1), (-.3, -.1)], wood("caisse", "3A130B", "A4502A"))
    sweep(box, -.13, .003, [(-.008, 0), (.008, 0), (.008, .003), (-.008, .003)], mat("trait", "FFFFFF", .8, emit=.05))

# ------------------------------------------------------------------ Awale
def awale():
    HX, HY = 3.7, 1.78; box = (HX, HY, .62); w = wood("iroko", "6E3A1A", "B0703A", .36, .4, (1, 16, 16), 1.3)
    px = [(-2.5+i)*.90 for i in range(6)]; R, D = .415, .33; GX = 3.09; gr, gl, gd = .335, .66, .33
    n, k = 1500, 720; xs = np.linspace(-HX+.1, HX-.1, n); ys = np.linspace(-HY+.1, HY-.1, k); X, Y = np.meshgrid(xs, ys); Z = np.zeros_like(X)
    lip = .05
    def bowl(d, r, depth):
        # Creux arrondi, avec une levre douce qui rejoint le plat.
        t = np.clip(d/r, 0, 1); z = -depth*(1-t**2.6); s = np.clip((d-r+lip)/(2*lip), 0, 1); return np.where(d < r+lip, z*(1-s*s*(3-2*s))-0*s, 0)
    for y in (-.64, .64):
        for x in px: Z = np.minimum(Z, bowl(np.hypot(X-x, Y-y), R, D))
    for x in (-GX, GX): Z = np.minimum(Z, bowl(np.hypot(X-x, np.maximum(abs(Y)-gl, 0)), gr, gd))
    # Filets graves autour du plateau et entre les deux camps.
    q = np.maximum(abs(X)-2.5, 0); Z -= .018*np.exp(-((Y/.014)**2))*(abs(X) < 2.52)
    inside = np.hypot(np.maximum(abs(X)-(HX-.62), 0), np.maximum(abs(Y)-(HY-.62), 0)) < .62-.1
    idx = np.arange(n*k).reshape(k, n); ok = inside[:-1, :-1] & inside[1:, 1:] & inside[:-1, 1:] & inside[1:, :-1]
    f = np.stack([idx[:-1, :-1], idx[:-1, 1:], idx[1:, 1:], idx[1:, :-1]], -1)[ok]
    mesh("plateau", np.stack([X, Y, Z], -1).reshape(-1, 3).tolist(), f.tolist(), w)
    sweep(box, 0, -.0005, edge(.09, .5, -.2), w); sweep(box, .0, -.5, oval(.03, .03, 12, 2), brass)

# ------------------------------------------------------------------ Reversi
def reversi():
    c = .485; H = 4*c; frame = wood("cadre", "3B160C", "8E4524", .3, .6)
    felt = bump(mat("vert", "14774F", .8, spec=.25), 160, .35); slab((H+.02, H+.02, .02), 0, felt)
    line = mat("ligne", "06301F", .8)
    for i in range(9):
        for v in (0, 1):
            a = -H+i*c; s = .011; p = [(a-s, -H), (a+s, -H), (a+s, H), (a-s, H)]
            mesh("l", [((x, y, .002) if v == 0 else (y, -x, .002)) for x, y in p], [(0, 1, 2, 3)], line, False)
    for x in (-2, 2):
        for y in (-2, 2): put(lathe([(.045, .001), (.045, .004), (0, .004)], [line]*2, 24), (x*c, y*c, 0))
    box = (H, H, .05); sweep(box, .03, .02, oval(.028, .028, 12, 2), brass)
    p = [(.05, -.1), (.05, .05)]+[(.09+.04*math.sin(a)-.04, .05+.04*math.cos(a)) for a in np.linspace(-1.57, 0, 5)]+[(.24+.05*math.sin(a), .04+.05*math.cos(a)) for a in np.linspace(0, 1.57, 7)]+[(.29, -.42), (.05, -.42)]
    sweep((H, H, .12), 0, .0, p, frame)

# ------------------------------------------------------------------ Backgammon
def backgammon():
    w = wood("noyer", "33170D", "8A4A26", .3, .55); bar, tray, rim = .36, .5, .16; P = .47; half = 6*P; H = 2.12
    x0 = -(2*half+bar)/2-tray/2-.02; full = 2*half+bar+.12+tray
    felt = bump(mat("fond", "1B4F72", .85, spec=.2), 180, .35)
    L, Rr = x0, x0+2*half+bar; T0 = Rr+.12; cx = (L+T0+tray)/2; HX = (T0+tray-L)/2
    slab((HX, H, .03), 0, felt, (cx, 0)); box = (HX, H, .06)
    sweep(box, 0, .0, [(-.02, -.05), (-.02, .13), (.01, .16), (rim-.05, .16), (rim-.01, .145), (rim, .1), (rim, -.4), (-.02, -.4)], w, (cx, 0)); sweep(box, .0, .155, oval(.013, .013, 10, 2), brass, (cx, 0))
    def beam(x, wd, h=.14):
        me = [(x-wd/2, -H, -.01), (x+wd/2, -H, -.01), (x+wd/2, H, -.01), (x-wd/2, H, -.01), (x-wd/2+.02, -H, h), (x+wd/2-.02, -H, h), (x+wd/2-.02, H, h), (x-wd/2+.02, H, h)]
        mesh("b", me, [(4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (3, 0, 4, 7)], w, False)
    bx = L+half+bar/2; beam(bx, bar-.03); beam(Rr+.06, .12); mesh("s", [(T0, -.05, .14), (T0+tray, -.05, .14), (T0+tray, .05, .14), (T0, .05, .14), (T0, -.05, 0), (T0+tray, -.05, 0)], [(0, 1, 2, 3), (4, 5, 1, 0)], w, False)
    a, b2 = mat("pointe1", "F0DDB4", .7), mat("pointe2", "B4472E", .7)
    def px(p):
        i = p-1 if p <= 12 else 24-p   # rang depuis la droite
        return (Rr-(i+.5)*P) if i < 6 else (L+half-(i-6+.5)*P)
    for p in range(1, 25):
        s = -1 if p <= 12 else 1; x = px(p); mesh("t", [(x-P*.46, s*H, .002), (x+P*.46, s*H, .002), (x, s*.42, .002)], [(0, 1, 2)], a if p % 2 else b2, False)
        POS[f"p{p}"] = (x, s*(H-.25), 0); POS[f"f{p}"] = (x, s*(H-1.05), 0); POS[f"e{p}"] = (x, s*(H+.08), .16)

# ------------------------------------------------------------------ Cribbage : tapis et planche a trous
def cribbage():
    table("146A4A"); w = wood("erable", "A9713A", "E3B777", .32, .5, (1, 9, 9), 1.8); cx, cy = 0, 1.32; HX, HY, T = 3.3, .42, .16
    slab((HX-.05, HY-.05, .15), T+.0006, w, (cx, cy)); sweep((HX, HY, .2), 0, T, edge(.05, T, -.1), w, (cx, cy))
    hole = lathe([(.026, .0), (.024, .0015), (0, .0015)], [mat("trou", "2A1408", .9)]*2, 20); ink = [mat("piste1", "1E7FC4", .6), mat("piste2", "C2334A", .6)]
    # Deux allers-retours de 60 par joueur : la rangee exterieure a l'aller, l'interieure au retour, puis on recommence.
    pitch, gap = .176, .11
    X = lambda i: cx-2.72+i*pitch+(i//5)*gap
    rows = {0: (.29, .16), 1: (-.29, -.16)}
    for pl in (0, 1):
        for q, yy in enumerate(rows[pl]):
            for i in range(30): put(hole, (X(i), cy+yy, T+.0012), scale=1.25)
            for g in range(6): mesh("r", [(X(g*5)-.05, cy+yy-.045, T+.0012), (X(g*5+4)+.05, cy+yy-.045, T+.0012), (X(g*5+4)+.05, cy+yy+.045, T+.0012), (X(g*5)-.05, cy+yy+.045, T+.0012)], [(0, 1, 2, 3)], ink[pl], False)
    put(hole, (X(0)-.24, cy, T+.0012), scale=1.7)
    def spot(pl, n):
        n = (n-1) % 60; q = n >= 30; return (X(59-n if q else n), cy+rows[pl][q], T)

# ------------------------------------------------------------------ Pions
def piece(name):
    """Pose un pion au centre. Renvoie (largeur cadree, hauteur / largeur, z du centre, inclinaison de la camera)."""
    black = lambda: mat("noir", "15181F", .26, coat=.7); white = lambda: mat("blanc", "F6F1E4", .3, coat=.5)
    if name in ("noir", "blanc"):
        R, h = .195, .036; a, b = (black(), white()) if name == "noir" else (white(), black())
        put(lathe([(0, h), (R-.03, h), (R-.012, h-.005), (R, h-.018), (R, 0), (R, -h+.018), (R-.012, -h+.005), (R-.03, -h), (0, -h)], [a]*4+[b]*4), (0, 0, 0))
        return 2*R*1.02, 1, 0, 21
    if name in ("ivoire", "bordeaux"):
        R, h = .213, .085; m = mat("ivoire", "F7EFDC", .28, coat=.6) if name == "ivoire" else mat("bordeaux", "7E1730", .24, coat=.7)
        put(lathe([(0, h*.86), (R*.45, h*.86), (R*.5, h), (R*.58, h), (R*.63, h*.88), (R*.74, h*.88), (R*.79, h), (R-.025, h), (R-.006, h-.008), (R, h-.025), (R, .02), (R-.015, 0)], [m]*11), (0, 0, 0))
        return 2*R*1.03, 1, h/2, 21
    if name.startswith("graine"):
        r = .122; bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, radius=r); o = bpy.context.object; o.scale = (1, .96, .9); bpy.ops.object.shade_smooth()
        o.data.materials.append(mat("g", {"1": "7F8F7A", "2": "A8AE97", "3": "62745F"}[name[-1]], .22, coat=.6)); return 2*r*1.03, 1, 0, 21
    if name.startswith("fiche"):
        m = mat("f", "2A9DF4" if name == "fiche_bleue" else "E8364F", .2, coat=.8)
        put(lathe([(.02, -.02), (.026, .1), (.045, .2), (.075, .25), (.085, .30), (.075, .35), (.045, .385), (0, .395)], [m]*7, 36), (0, 0, 0)); return .21, 1.9, .185, 52
    v = int(name[-1]); s = .19; bpy.ops.mesh.primitive_cube_add(size=2*s, location=(0, 0, s)); o = bpy.context.object; o.data.materials.append(mat("de", "FFFDF6", .2, coat=.8))
    bv = o.modifiers.new("b", "BEVEL"); bv.width = .055; bv.segments = 6; bpy.ops.object.shade_smooth(); g = .095; dot = mat("dot", "171B27", .4)
    pat = {1: [(0, 0)], 2: [(-1, 1), (1, -1)], 3: [(-1, 1), (0, 0), (1, -1)], 4: [(-1, -1), (-1, 1), (1, -1), (1, 1)], 6: [(-1, -1), (-1, 0), (-1, 1), (1, -1), (1, 0), (1, 1)]}; pat[5] = pat[4]+[(0, 0)]
    pip = lathe([(.038, 0), (.036, .003), (0, .003)], [dot]*2, 24)
    for i, j in pat[v]: put(pip, (i*g, j*g, 2*s-.001))
    for i, j in pat[{1: 2, 2: 3, 3: 5, 4: 6, 5: 1, 6: 4}[v]]: put(pip, (i*g, -s-.0005, s+j*g), (math.pi/2, 0, 0))
    return .54, 1, s, 21

BOARDS = {"awale": awale, "othello": reversi, "backgammon": backgammon, "cribbage": cribbage, "jaipur": lambda: table("A97C4C"), "skipbo": lambda: table("1A4FB0"), "phase10": lambda: table("4A3A9C")}
if scene in BOARDS: BOARDS[scene]()
else: shot = piece(scene)

def area(loc, size, col, power, target=(0, 0, 0)):
    l = bpy.data.lights.new("l", "AREA"); l.size = size; l.color = rgb(col)[:3]; l.energy = power; q = bpy.data.objects.new("l", l); q.location = loc; C.objects.link(q)
    q.rotation_euler = (Vector(target)-Vector(loc)).to_track_quat("-Z", "Y").to_euler()
sky = bpy.data.worlds.new("w"); S.world = sky; sky.use_nodes = True; n = sky.node_tree; bg = n.nodes["Background"]; bg.inputs[1].default_value = .8
co = n.nodes.new("ShaderNodeTexCoord"); sp = n.nodes.new("ShaderNodeSeparateXYZ"); r = n.nodes.new("ShaderNodeValToRGB"); e = r.color_ramp.elements
e[0].position = .42; e[0].color = rgb("5E9A3C"); e[1].position = 1; e[1].color = rgb("6FB2F2"); q = e.new(.50); q.color = rgb("FFF3DA"); q = e.new(.62); q.color = rgb("CFE8FA")
m = n.nodes.new("ShaderNodeMath"); m.operation = "MULTIPLY_ADD"; m.inputs[1].default_value = .5; m.inputs[2].default_value = .5
for a, z in ((co.outputs["Generated"], sp.inputs[0]), (sp.outputs[2], m.inputs[0]), (m.outputs[0], r.inputs[0]), (r.outputs[0], bg.inputs[0])): n.links.new(a, z)
sun = bpy.data.lights.new("soleil", "SUN"); sun.energy = 2.7; sun.angle = .06; sun.color = rgb("FFE9C4")[:3]; q = bpy.data.objects.new("soleil", sun); q.rotation_euler = (math.radians(38), 0, math.radians(-48)); C.objects.link(q)
area((0, 6, 5), 5, "FFFFFF", 230)
cam = bpy.data.cameras.new("c"); q = bpy.data.objects.new("c", cam); C.objects.link(q); S.camera = q
tilt = math.radians(21); d = 16.1; q.location = (0, -d*math.sin(tilt), d*math.cos(tilt)); q.rotation_euler = (tilt, 0, 0); cam.lens = 60*844/1000; cam.sensor_width = 36
S.render.engine = "CYCLES"; S.cycles.samples = SPP; S.cycles.use_denoising = True; S.cycles.max_bounces = 5; S.cycles.sample_clamp_indirect = 6; S.cycles.use_adaptive_sampling = True; S.cycles.adaptive_threshold = .03
S.render.resolution_x = W; S.render.resolution_y = round(W*.62); S.render.film_transparent = True; S.render.image_settings.color_mode = 'RGBA'; S.render.use_persistent_data = False
S.view_settings.view_transform = "AgX"; S.view_settings.look = "AgX - High Contrast"; S.view_settings.exposure = .25
bpy.context.view_layer.update()
if scene not in BOARDS:
    wide, ratio, z, deg = shot; tilt = math.radians(deg); q.location = (0, -d*math.sin(tilt), z+d*math.cos(tilt)); q.rotation_euler = (tilt, 0, 0)
    S.render.resolution_y = round(W*ratio); cam.sensor_fit = "HORIZONTAL"; cam.lens = 36*d/wide
S.render.filepath = out; bpy.ops.render.render(write_still=True)
