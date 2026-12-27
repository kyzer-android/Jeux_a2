"""Outils communs des décors 3D de « Jeux à 2 » (Blender Cycles)."""
import bpy, math, sys, numpy as np
from mathutils import Vector
S = C = None; rng = None
def start(seed):
    global S, C, rng
    bpy.ops.wm.read_factory_settings(use_empty=True); S = bpy.context.scene; C = bpy.context.collection; rng = np.random.default_rng(seed); MATS.clear()
    return rng
def lin(h): v = np.array([int(h[i:i+2], 16)/255 for i in (0, 2, 4)]); return np.where(v <= .04045, v/12.92, ((v+.055)/1.055)**2.4)
def rgb(h, k=1): return (*(lin(h)*k), 1)
smooth = lambda a, b, x: (lambda t: t*t*(3-2*t))(np.clip((x-a)/(b-a), 0, 1))
def noise(x, y, seed, octaves=6, ridge=False):
    x = np.asarray(x, float); y = np.asarray(y, float); r = np.random.default_rng(seed); tab = r.random((256, 256)); tot = 0; amp = 1; norm = 0
    for o in range(octaves):
        X, Y = x*2**o+17.3*o, y*2**o+9.1*o; i, j = np.floor(X).astype(int), np.floor(Y).astype(int); u, v = X-i, Y-j
        u, v = u*u*(3-2*u), v*v*(3-2*v); g = lambda a, b: tab[(i+a) % 256, (j+b) % 256]
        n = (g(0, 0)*(1-u)+g(1, 0)*u)*(1-v)+(g(0, 1)*(1-u)+g(1, 1)*u)*v
        if ridge: n = 1-abs(2*n-1)
        tot = tot+amp*n; norm += amp; amp *= .5
    return tot/norm
bosse = lambda x, y, cx, cy, r, h, p=2: h*np.exp(-(((x-cx)**2+(y-cy)**2)/r**2)**(p/2))
def mix(a, b, k): return a*(1-k)+b*k
def pick(*hs): return [lin(h) for h in hs]

# ---------------------------------------------------------------- Matières
MATS = {}
def mat(h, rough=.9, emit=0, spec=.15, metal=0, name=None):
    k = (h, rough, emit, spec, metal)
    if k in MATS: return MATS[k]
    m = bpy.data.materials.new(name or "m"+h); m.use_nodes = True; b = m.node_tree.nodes["Principled BSDF"]
    for a, v in {"Base Color": rgb(h), "Roughness": rough, "Specular IOR Level": spec, "Metallic": metal, "Emission Color": rgb(h), "Emission Strength": emit}.items(): b.inputs[a].default_value = v
    MATS[k] = m; return m
def ramp(t, stops):
    r = t.nodes.new("ShaderNodeValToRGB"); e = r.color_ramp.elements
    while len(e) > 1: e.remove(e[-1])
    for i, (p, c) in enumerate(stops):
        q = e[0] if i == 0 else e.new(p); q.position = p; q.color = rgb(c) if isinstance(c, str) else c
    return r
def terrain(height, colour, far=330, half=24, spread=1.05, n=620, y0=-3, rough=1, power=2.1):
    xs = np.linspace(-1, 1, n); ys = np.linspace(0, 1, n)**power*far+y0; Y, T = np.meshgrid(ys, xs, indexing="ij"); X = T*(half+np.maximum(Y, 0)*spread); Z = height(X, Y)
    gy, gx = np.gradient(Z); sl = np.hypot(gx/np.gradient(X, axis=1), gy/np.gradient(Y, axis=0)); idx = np.arange(n*n).reshape(n, n)
    f = np.stack([idx[:-1, :-1], idx[:-1, 1:], idx[1:, 1:], idx[1:, :-1]], -1).reshape(-1, 4)
    me = bpy.data.meshes.new("terrain"); me.from_pydata(np.stack([X, Y, Z], -1).reshape(-1, 3).tolist(), [], f.tolist()); me.shade_smooth()
    col = colour(X[..., None], Y[..., None], Z[..., None], sl[..., None]); col = np.broadcast_to(col, (n, n, 3))
    a = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT"); a.data.foreach_set("color", np.concatenate([col, np.ones((n, n, 1))], -1).reshape(-1).astype("f4"))
    m = bpy.data.materials.new("terrain"); m.use_nodes = True; t = m.node_tree; b = t.nodes["Principled BSDF"]; b.inputs["Roughness"].default_value = rough; b.inputs["Specular IOR Level"].default_value = .1
    c = t.nodes.new("ShaderNodeVertexColor"); c.layer_name = "Col"; t.links.new(c.outputs[0], b.inputs["Base Color"]); me.materials.append(m)
    o = bpy.data.objects.new("terrain", me); C.objects.link(o); return o
def water(near, far, y0, y1, level=-.35, rough=.06, bump=.1, spec=.5):
    m = bpy.data.materials.new("eau"); m.use_nodes = True; t = m.node_tree; b = t.nodes["Principled BSDF"]; b.inputs["Roughness"].default_value = rough; b.inputs["Specular IOR Level"].default_value = spec
    ge = t.nodes.new("ShaderNodeNewGeometry"); sp = t.nodes.new("ShaderNodeSeparateXYZ"); mr = t.nodes.new("ShaderNodeMapRange"); mr.inputs[1].default_value = y0; mr.inputs[2].default_value = y1
    r = ramp(t, [(0, near), (1, far)]); L = t.links.new; L(ge.outputs["Position"], sp.inputs[0]); L(sp.outputs[1], mr.inputs[0]); L(mr.outputs[0], r.inputs[0]); L(r.outputs[0], b.inputs["Base Color"])
    mp = t.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (.35, 1.3, 1); n = t.nodes.new("ShaderNodeTexNoise"); n.inputs["Scale"].default_value = 1.6; n.inputs["Detail"].default_value = 5
    bp = t.nodes.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = bump; bp.inputs["Distance"].default_value = .3
    L(ge.outputs["Position"], mp.inputs[0]); L(mp.outputs[0], n.inputs["Vector"]); L(n.outputs[0], bp.inputs["Height"]); L(bp.outputs[0], b.inputs["Normal"])
    bpy.ops.mesh.primitive_plane_add(size=1600, location=(0, 500, level)); bpy.context.object.data.materials.append(m)

# ---------------------------------------------------------------- Objets faits de morceaux
_ico = {}
def ico(sub):
    if sub not in _ico:
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=sub, radius=1); o = bpy.context.object
        _ico[sub] = (np.array([v.co[:] for v in o.data.vertices]), [tuple(p.vertices) for p in o.data.polygons]); bpy.data.objects.remove(o)
    return _ico[sub]
class Objet:
    def __init__(s, *mats): s.v = []; s.f = []; s.m = []; s.mats = list(mats); s.flat = set()
    def add(s, vs, fs, m=0):
        o = len(s.v); s.v += [tuple(map(float, p)) for p in vs]; s.f += [tuple(i+o for i in f) for f in fs]; s.m += [m]*len(fs); return s
    def tube(s, pts, rad, m=0, k=9):
        pts = [Vector(p) for p in pts]; vs = []; fs = []; up = Vector((.13, .97, .2))
        for i, p in enumerate(pts):
            d = (pts[min(i+1, len(pts)-1)]-pts[max(i-1, 0)]).normalized(); a = d.cross(up).normalized(); b = d.cross(a); r = rad[i] if hasattr(rad, "__len__") else rad
            vs += [p+(a*math.cos(2*math.pi*j/k)+b*math.sin(2*math.pi*j/k))*r for j in range(k)]
        for i in range(len(pts)-1): fs += [(i*k+j, i*k+(j+1) % k, (i+1)*k+(j+1) % k, (i+1)*k+j) for j in range(k)]
        fs.append(tuple(range((len(pts)-1)*k, len(pts)*k))); return s.add(vs, fs, m)
    def blob(s, c, r, m=0, sub=2, wobble=.12, seed=0, cut=None):
        V, F = ico(sub); n = 1+wobble*(2*noise(V[:, 0]*1.7+V[:, 2]+seed*3.1+9, V[:, 1]*1.7-V[:, 2]*.6+seed*1.7+9, 77, 3)-1)[:, None]*2
        P = V*n
        if cut is not None: P[:, 2] = np.maximum(P[:, 2], cut)
        return s.add(P*np.array(r if hasattr(r, "__len__") else (r, r, r))+np.array(c), F, m)
    def lathe(s, prof, m=0, k=20, c=(0, 0, 0), wob=0, seed=0, sector=None):
        vs = []; fs = []; w = np.random.default_rng(seed).uniform(1-wob, 1+wob, (len(prof), k))
        for i, (r, z) in enumerate(prof): vs += [(c[0]+r*w[i, j]*math.cos(2*math.pi*j/k), c[1]+r*w[i, j]*math.sin(2*math.pi*j/k), c[2]+z) for j in range(k)]
        for j in range(k):
            part = [(i*k+j, i*k+(j+1) % k, (i+1)*k+(j+1) % k, (i+1)*k+j) for i in range(len(prof)-1)]; o = len(s.v)
            s.f += [tuple(q+o for q in f) for f in part]; s.m += [sector(j) if sector else m]*len(part)
        s.v += [tuple(map(float, p)) for p in vs]; return s
    def box(s, c, d, m=0, rz=0, rx=0):
        x, y, z = (q/2 for q in d); P = [Vector((a*x, b*y, e*z)) for a in (-1, 1) for b in (-1, 1) for e in (-1, 1)]
        for p in P: p.rotate(__import__("mathutils").Euler((rx, 0, rz)))
        return s.add([p+Vector(c) for p in P], [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)], m)
    def roof(s, c, d, m=0, over=.15):
        x, y, z = d[0]/2+over, d[1]/2+over, d[2]; a, b, e = c
        return s.add([(a-x, b-y, e), (a+x, b-y, e), (a+x, b+y, e), (a-x, b+y, e), (a-x, b, e+z), (a+x, b, e+z)], [(0, 1, 5, 4), (2, 3, 4, 5), (0, 4, 3), (1, 2, 5), (0, 3, 2, 1)], m)
    def mesh(s, soft=True):
        me = bpy.data.meshes.new("o"); me.from_pydata(s.v, [], s.f); [me.materials.append(q) for q in s.mats]; me.polygons.foreach_set("material_index", s.m); me.polygons.foreach_set("use_smooth", [soft]*len(s.f)); me.update(); return me
def put(me, x, y, z, k=1, rz=None, tilt=0):
    o = bpy.data.objects.new("i", me); o.location = (x, y, z); o.scale = k if hasattr(k, "__len__") else (k, k, k); o.rotation_euler = (tilt*rng.uniform(-1, 1), tilt*rng.uniform(-1, 1), rng.uniform(0, 6.28) if rz is None else rz); C.objects.link(o); return o
def scatter(meshes, n, height, y0, y1, k, ok=lambda x, y, z: True, sink=.05, spread=.78, margin=4, power=1, tilt=0):
    c = t = 0
    while c < n and t < n*40:
        t += 1; y = y0+(y1-y0)*rng.uniform()**power; x = rng.uniform(-1, 1)*(margin+y*spread); z = float(height(np.array(x), np.array(y)))
        if not ok(x, y, z): continue
        q = rng.uniform(*k); put(meshes[rng.integers(len(meshes))], x, y, z-sink*q, q, tilt=tilt); c += 1
    return c

# ---------------------------------------------------------------- Végétation et constructions
def sapin(h, snow=None):
    o = Objet(mat(h), mat("6E4A32"), mat(snow or h)); o.tube([(0, 0, 0), (0, 0, .3)], .05, 1)
    for i in range(6):
        a, b, r = .14+i*.135, .42+i*.135, .30*(1-i*.15)
        o.lathe([(r, a), (.02, b)], 0, 14, wob=.09, seed=i)
        if snow: o.lathe([(r*.80, a+.075), (.018, b+.03)], 2, 14, wob=.16, seed=i+20)
    return o.mesh(False)
def feuillu(h1, h2, seed=0, bark="6E4A32", fin=False):
    r = np.random.default_rng(seed); o = Objet(mat(h1), mat(h2), mat(bark)); o.tube([(0, 0, -.05), (.01, 0, .25), (0, .01, .5)], [.055, .04, .025], 2)
    for i in range(3): a = 2.1*i+r.uniform(0, 1); o.tube([(0, 0, .28), (.16*math.cos(a), .16*math.sin(a), .5)], [.025, .012], 2, 6)
    if fin:
        # Arbre de premier plan : beaucoup de petites touffes
        o.blob((0, 0, .72), (.24, .24, .2), 0, seed=seed)
        for i in range(95):
            u = r.uniform(-.75, 1); a = r.uniform(0, 6.28); w = math.sqrt(max(0, 1-u*u)); q = r.uniform(.05, .095); l = 1+.18*math.sin(3*a+seed)
            o.blob((.31*w*l*math.cos(a), .31*w*l*math.sin(a), .7+.23*u), (q, q, q*.85), int(r.uniform() < .45+.3*u), 1, .15, seed+i)
        return o.mesh(False)
    o.blob((0, 0, .72), (.27, .27, .25), 0, seed=seed)
    for i in range(7): a = i*.9+r.uniform(0, .5); q = r.uniform(.13, .2); o.blob((.2*math.cos(a), .2*math.sin(a), r.uniform(.5, .82)), (q, q, q*.9), i % 2, seed=seed+i)
    return o.mesh(False)
def palmier(seed, lean=.25, h=1.0):
    r = np.random.default_rng(seed); o = Objet(mat("8A6238"), mat("3FA34A"), mat("2C8440"), mat("6B4425")); n = 12; tr = [(lean*(i/n)**1.8, .04*math.sin(i*.5), h*i/n) for i in range(n+1)]
    o.tube(tr, [.045-.02*i/n+(.006 if i % 2 else 0) for i in range(n+1)], 0, 9); T = Vector(tr[-1])
    for i in range(13):
        a = i*2.4+r.uniform(-.2, .2); L = r.uniform(.42, .56); up = r.uniform(.05, .5); d = Vector((math.cos(a), math.sin(a), 0)); w = Vector((-d.y, d.x, 0)); P = []
        for j in range(15): t = j/14; P.append(T+d*(L*t*(1-.12*t))+Vector((0, 0, up*L*math.sin(t*2.2)*.8-.62*L*t**2.2)))
        for j in range(1, 14):
            b = .115*math.sin(math.pi*min(1, (j+1.5)/15))**.7; p, q = P[j], P[j+1]
            for g in (1, -1): e = p+(P[j]-P[j-1])*1.5+w*g*b+Vector((0, 0, -b*.45)); o.add([p, q, e], [(0, 1, 2)], 1+(i % 2))
        o.tube(P, [.008*(1-j/15)+.002 for j in range(15)], 2, 4)
    for i in range(4): o.blob(T+Vector((.045*math.cos(i*1.6), .045*math.sin(i*1.6), -.035)), .032, 3, 1, 0)
    return o.mesh(False)
def acacia(seed, h1="7E8B3A", h2="5F7430"):
    r = np.random.default_rng(seed); o = Objet(mat(h1), mat(h2), mat("5A3D2A")); o.tube([(0, 0, -.05), (.02, 0, .2), (.0, 0, .38)], [.045, .032, .028], 2)
    for i in range(6):
        a = i*1.05+r.uniform(-.2, .2); R = r.uniform(.24, .4); z = r.uniform(.68, .78); o.tube([(0, 0, .34), (R*.35*math.cos(a), R*.35*math.sin(a), .54), (R*math.cos(a), R*math.sin(a), z)], [.022, .014, .007], 2, 6)
        o.blob((R*math.cos(a), R*math.sin(a), z+.03), (.25, .25, .065), i % 2, seed=seed+i, cut=-.4)
    o.blob((0, 0, .83), (.3, .3, .075), 0, seed=seed+9, cut=-.4); return o.mesh(False)
def cypres(h="2F5E3A"):
    return Objet(mat(h), mat("6E4A32")).tube([(0, 0, 0), (0, 0, .12)], .03, 1).lathe([(.05, .05), (.105, .16), (.12, .34), (.1, .58), (.06, .82), (.004, 1.02)], 0, 14, wob=.09).mesh(False)
def rocher(h, seed=0, flat=.7): return Objet(mat(h)).blob((0, 0, 0), (1, .8, flat), 0, 2, .3, seed).mesh(False)
def touffe(h, seed=0, n=16, wide=.5, droop=.35):
    r = np.random.default_rng(seed); o = Objet(mat(h))
    for i in range(n):
        a = r.uniform(0, 6.28); L = r.uniform(.6, 1); d = Vector((math.cos(a), math.sin(a), 0)); w = Vector((-d.y, d.x, 0))*.035
        p = [d*(wide*t**1.3*r.uniform(.8, 1))+Vector((0, 0, L*(t-droop*t*t))) for t in (0, .5, 1)]; o.add([p[0]-w, p[0]+w, p[1]+w*.8, p[1]-w*.8, p[2]], [(0, 1, 2, 3), (3, 2, 4)])
    return o.mesh(False)
def boule(h, sub=2): return Objet(mat(h)).blob((0, 0, 0), 1, 0, sub, .05).mesh()
def ballon(cols, seed=0, k=24):
    o = Objet(*[mat(c, .6) for c in cols], mat("8A5A32"), mat("4A3220")); n = len(cols)
    prof = [(.10, -.62), (.16, -.56), (.38, -.28), (.52, .02), (.55, .2), (.5, .4), (.36, .58), (.18, .67), (.005, .69)]
    fine = [];
    for i in range(len(prof)-1):
        for t in (0, .34, .67): fine.append((prof[i][0]*(1-t)+prof[i+1][0]*t, prof[i][1]*(1-t)+prof[i+1][1]*t))
    o.lathe(fine+[prof[-1]], 0, k*2, sector=lambda j: (j//4) % n); o.box((0, 0, -.88), (.16, .16, .12), n)
    for a in (-1, 1):
        for b in (-1, 1): o.tube([(a*.075, b*.075, -.83), (a*.09, b*.09, -.6)], .005, n+1, 4)
    return o.mesh()

# ---------------------------------------------------------------- Ciel, lumière, caméra
def sky(stops, clouds=None, low=.50, high=.64, scale=(2.6, 2.6, 8), strength=1, sun=None, stars=0):
    """stops : dégradé de l'horizon (0) au zénith (1). sun : (direction, couleur du disque, taille du disque, couleur du halo, force du halo)."""
    wd = bpy.data.worlds.new("ciel"); S.world = wd; wd.use_nodes = True; t = wd.node_tree; bg = t.nodes["Background"]; L = t.links.new; N = t.nodes.new
    co = N("ShaderNodeTexCoord"); sp = N("ShaderNodeSeparateXYZ"); L(co.outputs["Generated"], sp.inputs[0]); r = ramp(t, stops); L(sp.outputs[2], r.inputs[0]); out = r.outputs[0]
    if sun:
        d, disc, size, glow, force = sun; nd = Vector(d).normalized(); vm = N("ShaderNodeVectorMath"); vm.operation = "DOT_PRODUCT"; vm.inputs[1].default_value = nd; nm = N("ShaderNodeVectorMath"); nm.operation = "NORMALIZE"; L(co.outputs["Generated"], nm.inputs[0]); L(nm.outputs[0], vm.inputs[0])
        g = ramp(t, [(0, (0, 0, 0, 1)), (.80, (0, 0, 0, 1)), (1, rgb(glow, force))]); L(vm.outputs["Value"], g.inputs[0]); ad = N("ShaderNodeMixRGB"); ad.blend_type = "ADD"; ad.inputs[0].default_value = 1; L(out, ad.inputs[1]); L(g.outputs[0], ad.inputs[2]); out = ad.outputs[0]
    if clouds:
        mp = N("ShaderNodeMapping"); mp.inputs["Scale"].default_value = scale; n = N("ShaderNodeTexNoise"); n.inputs["Scale"].default_value = 1.5; n.inputs["Detail"].default_value = 9; n.inputs["Roughness"].default_value = .56
        r2 = ramp(t, [(low, (0, 0, 0, 1)), (high, (1, 1, 1, 1))]); L(co.outputs["Generated"], mp.inputs[0]); L(mp.outputs[0], n.inputs["Vector"]); L(n.outputs[0], r2.inputs[0])
        mx = N("ShaderNodeMixRGB"); mx.inputs[2].default_value = rgb(clouds, 1.12); L(r2.outputs[0], mx.inputs[0]); L(out, mx.inputs[1]); out = mx.outputs[0]
    if sun and sun[2]:
        c = N("ShaderNodeMath"); c.operation = "GREATER_THAN"; c.inputs[1].default_value = math.cos(math.radians(sun[2])); L(vm.outputs["Value"], c.inputs[0]); mx = N("ShaderNodeMixRGB"); mx.inputs[2].default_value = rgb(sun[1], 1.6); L(c.outputs[0], mx.inputs[0]); L(out, mx.inputs[1]); out = mx.outputs[0]
    if stars:
        v = N("ShaderNodeTexVoronoi"); v.inputs["Scale"].default_value = 85; L(co.outputs["Generated"], v.inputs["Vector"]); g = ramp(t, [(0, (1, 1, 1, 1)), (.09, (0, 0, 0, 1))]); L(v.outputs["Distance"], g.inputs[0])
        k = N("ShaderNodeMixRGB"); k.blend_type = "ADD"; k.inputs[0].default_value = stars; L(out, k.inputs[1]); L(g.outputs[0], k.inputs[2]); out = k.outputs[0]
    L(out, bg.inputs[0]); bg.inputs[1].default_value = strength
def sunlight(elev, azim, h, energy, soft=.02):
    """azim : 0 derrière la caméra, 90 à gauche, 180 en face."""
    l = bpy.data.lights.new("soleil", "SUN"); l.energy = energy; l.angle = soft; l.color = lin(h); q = bpy.data.objects.new("soleil", l); e, a = math.radians(elev), math.radians(azim)
    d = Vector((-math.sin(a)*math.cos(e), -math.cos(a)*math.cos(e), math.sin(e))); q.rotation_euler = d.to_track_quat("Z", "Y").to_euler(); C.objects.link(q)
def lamp(x, y, z, h, power, size=.3):
    l = bpy.data.lights.new("l", "POINT"); l.energy = power; l.color = lin(h); l.shadow_soft_size = size; q = bpy.data.objects.new("l", l); q.location = (x, y, z); C.objects.link(q)
def haze(h, a, b, most=.8, k=1):
    """Brume : les objets prennent la couleur de l'air avec la distance."""
    for m in bpy.data.materials:
        if not m.use_nodes or m.get("sansbrume"): continue
        t = m.node_tree; o = next((n for n in t.nodes if n.type == "OUTPUT_MATERIAL"), None)
        if not o or not o.inputs[0].links: continue
        src = o.inputs[0].links[0].from_socket; cd = t.nodes.new("ShaderNodeCameraData"); mr = t.nodes.new("ShaderNodeMapRange"); mr.inputs[1].default_value = a; mr.inputs[2].default_value = b; mr.inputs[4].default_value = most
        em = t.nodes.new("ShaderNodeEmission"); em.inputs[0].default_value = rgb(h, k); mx = t.nodes.new("ShaderNodeMixShader"); L = t.links.new; L(cd.outputs["View Distance"], mr.inputs[0]); L(mr.outputs[0], mx.inputs[0]); L(src, mx.inputs[1]); L(em.outputs[0], mx.inputs[2]); L(mx.outputs[0], o.inputs[0])
def render(out, W, H, spp, horizon=.40, z=6.2, lens=27, exposure=.32, look="AgX - High Contrast", focus=110, fstop=.6, y=-2, bounces=5):
    cam = bpy.data.cameras.new("c"); q = bpy.data.objects.new("c", cam); C.objects.link(q); S.camera = q; q.location = (0, y, z); q.rotation_euler = (math.radians(90), 0, 0)
    cam.lens = lens; cam.sensor_width = 36; cam.clip_end = 3000; cam.shift_y = -(H/2-horizon*H)/max(W, H); cam.dof.use_dof = True; cam.dof.focus_distance = focus; cam.dof.aperture_fstop = fstop
    S.render.engine = "CYCLES"; S.cycles.samples = spp; S.cycles.use_denoising = True; S.cycles.max_bounces = bounces; S.cycles.sample_clamp_indirect = 6; S.render.resolution_x = W; S.render.resolution_y = H
    S.view_settings.view_transform = "AgX"; S.view_settings.look = look; S.view_settings.exposure = exposure; S.render.filepath = out; bpy.ops.render.render(write_still=True)
