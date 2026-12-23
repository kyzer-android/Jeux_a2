"""Paysage de montagne, rendu avec Blender Cycles. Usage : paysage.py sortie.png largeur hauteur echantillons horizon(0-1 depuis le haut)"""
import bpy, math, sys, numpy as np
out, W, H, SPP, HZ = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), float(sys.argv[5])
bpy.ops.wm.read_factory_settings(use_empty=True); S = bpy.context.scene; C = bpy.context.collection
rng = np.random.default_rng(11)
def lin(h): v = np.array([int(h[i:i+2], 16)/255 for i in (0, 2, 4)]); return np.where(v <= .04045, v/12.92, ((v+.055)/1.055)**2.4)
def rgb(h): return (*lin(h), 1)

def noise(x, y, seed, octaves=6, ridge=False):
    """Bruit de valeur fractal, lisse."""
    r = np.random.default_rng(seed); tab = r.random((256, 256)); tot = 0; amp = 1; norm = 0
    for o in range(octaves):
        X, Y = x*2**o+17.3*o, y*2**o+9.1*o; i, j = np.floor(X).astype(int), np.floor(Y).astype(int); u, v = X-i, Y-j
        u, v = u*u*(3-2*u), v*v*(3-2*v); g = lambda a, b: tab[(i+a) % 256, (j+b) % 256]
        n = (g(0, 0)*(1-u)+g(1, 0)*u)*(1-v)+(g(0, 1)*(1-u)+g(1, 1)*u)*v
        if ridge: n = 1-abs(2*n-1)
        tot = tot+amp*n; norm += amp; amp *= .5
    return tot/norm
smooth = lambda a, b, x: (lambda t: t*t*(3-2*t))(np.clip((x-a)/(b-a), 0, 1))

def height(x, y):
    d = y+6*np.sin(x/38)                                  # distance, rives ondulees
    near = 1.4*(1-smooth(10, 30, d))-1.6*smooth(24, 34, d)+.5*noise(x/9, y/9, 3, 4)*(1-smooth(20, 34, d))
    side = 9*smooth(26, 75, abs(x)+.12*d)*noise(x/24+5, y/24, 5, 5)
    hills = 15*smooth(95, 150, d)*(.25+noise(x/46, y/46, 7, 5))
    peaks = 66*smooth(150, 270, d)*noise(x/92+3.2, y/92+1.7, 9, 7, True)**2.1*(1.15-.35*np.exp(-(x/60)**2))
    return near+side*smooth(18, 60, d)+hills+peaks

nx, ny = 620, 620; xs = np.linspace(-1, 1, nx); ys = np.linspace(0, 1, ny)**2.1*330-3
Y, T = np.meshgrid(ys, xs, indexing="ij"); X = T*(24+Y*1.05); Z = height(X, Y)
gy, gx = np.gradient(Z); dX = np.gradient(X, axis=1); dY = np.gradient(Y, axis=0); slope = np.hypot(gx/dX, gy/dY)
v = np.stack([X, Y, Z], -1).reshape(-1, 3); idx = np.arange(nx*ny).reshape(ny, nx)
f = np.stack([idx[:-1, :-1], idx[:-1, 1:], idx[1:, 1:], idx[1:, :-1]], -1).reshape(-1, 4)
me = bpy.data.meshes.new("terrain"); me.from_pydata(v.tolist(), [], f.tolist()); me.shade_smooth()
n1 = noise(X/7, Y/7, 21, 5)[..., None]; n2 = noise(X/1.3, Y/1.3, 22, 4)[..., None]
grass = lin("6FBF3A")*(1-n1)+lin("B4D94E")*n1; grass = grass*(.7+.6*n2)
forest = lin("2F7A45")*(.7+.7*n2); rock = lin("8C8FA6")*(1-n1)+lin("B9A99B")*n1; snow = lin("FFFFFF")
s = slope[..., None]; z = Z[..., None]; y3 = Y[..., None]
col = grass*(1-smooth(40, 110, y3))+(forest*.55+grass*.45)*smooth(40, 110, y3)
col = col*(1-smooth(16, 26, z+6*n1))+rock*smooth(16, 26, z+6*n1); k = smooth(26, 34, z+12*(n1-.5)-4*s); col = col*(1-k)+snow*k
sand = smooth(-.55, -.2, z)*(1-smooth(-.2, .25, z))*(y3 > 14); col = col*(1-sand)+lin("EBD9A6")*sand
a = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT"); a.data.foreach_set("color", np.concatenate([col, np.ones_like(z)], -1).reshape(-1).astype("f4"))
m = bpy.data.materials.new("terrain"); m.use_nodes = True; t = m.node_tree; b = t.nodes["Principled BSDF"]; b.inputs["Roughness"].default_value = 1; b.inputs["Specular IOR Level"].default_value = .1
c = t.nodes.new("ShaderNodeVertexColor"); c.layer_name = "Col"; t.links.new(c.outputs[0], b.inputs["Base Color"]); me.materials.append(m)
C.objects.link(bpy.data.objects.new("terrain", me))

# Lac
w = bpy.data.materials.new("eau"); w.use_nodes = True; t = w.node_tree; b = t.nodes["Principled BSDF"]; b.inputs["Base Color"].default_value = rgb("1C93B8"); b.inputs["Roughness"].default_value = .06
co = t.nodes.new("ShaderNodeTexCoord"); mp = t.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (.35, 1.3, 1); n = t.nodes.new("ShaderNodeTexNoise"); n.inputs["Scale"].default_value = 1.6; n.inputs["Detail"].default_value = 5
bp = t.nodes.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = .10; bp.inputs["Distance"].default_value = .3
t.links.new(co.outputs["Object"], mp.inputs[0]); t.links.new(mp.outputs[0], n.inputs["Vector"]); t.links.new(n.outputs[0], bp.inputs["Height"]); t.links.new(bp.outputs[0], b.inputs["Normal"])
bpy.ops.mesh.primitive_plane_add(size=900, location=(0, 200, -.35)); bpy.context.object.data.materials.append(w)

def mat(name, h, rough=.9):
    m = bpy.data.materials.new(name); m.use_nodes = True; b = m.node_tree.nodes["Principled BSDF"]; b.inputs["Base Color"].default_value = rgb(h); b.inputs["Roughness"].default_value = rough; b.inputs["Specular IOR Level"].default_value = .15; return m
trunk = mat("tronc", "6E4A32")
def fir(name, h):
    vs, fs, mi = [], [], []; k = 14
    def cone(z0, z1, r0, r1, m):
        o = len(vs)
        for i in range(k):
            a = 2*math.pi*i/k; j = 1+.16*math.cos(5*a+z0*9)*(m == 0); vs.append((r0*j*math.cos(a), r0*j*math.sin(a), z0)); vs.append((r1*math.cos(a), r1*math.sin(a), z1))
        for i in range(k): p, q = o+2*i, o+2*((i+1) % k); fs.append((p, q, q+1, p+1)); mi.append(m)
    cone(0, .3, .05, .05, 1)
    for i in range(6): cone(.14+i*.135, .42+i*.135, .30*(1-i*.15), .02, 0)
    me = bpy.data.meshes.new(name); me.from_pydata(vs, [], fs); me.materials.append(mat(name, h)); me.materials.append(trunk); me.polygons.foreach_set("material_index", mi); return me
firs = [fir("sapin1", "2C7A46"), fir("sapin2", "3E8F4A"), fir("sapin3", "24663F")]
count = 0
while count < 2600:
    y = rng.uniform(20, 190)**1; x = rng.uniform(-1, 1)*(20+y*1.0); z = float(height(np.array(x), np.array(y)))
    if z < .1 or z > 24 or (y < 60 and abs(x) < 15+y*.25) or noise(np.array(x/16), np.array(y/16), 31, 3) < .42: continue
    o = bpy.data.objects.new("s", firs[count % 3]); h = rng.uniform(2.4, 4.6); o.scale = (h*.95, h*.95, h); o.location = (x, y, z-.1); o.rotation_euler[2] = rng.uniform(0, 6); C.objects.link(o); count += 1
# Fleurs et touffes au premier plan
bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=2, radius=1); ball = bpy.context.object.data; bpy.data.objects.remove(bpy.context.object)
fl = []
for h in ("FFFFFF", "FFD84A", "FF8FB0", "C08BFF", "7CC242", "9AD452"): q = ball.copy(); q.materials.append(mat("f"+h, h)); fl.append(q)
for i in range(15000):
    y = rng.uniform(1.2, 21); x = rng.uniform(-1, 1)*(4+y*1.1); z = float(height(np.array(x), np.array(y)))
    if z < 0: continue
    k = rng.integers(0, 4) if i % 5 == 0 else rng.integers(4, 6); r = rng.uniform(.035, .07) if k < 4 else rng.uniform(.045, .12)
    o = bpy.data.objects.new("f", fl[k]); o.scale = (r, r, r*(.7 if k < 4 else 1.1)); o.location = (x, y, z+(.17 if k < 4 else .02)); C.objects.link(o)

# Ciel : degrade et nuages
wd = bpy.data.worlds.new("ciel"); S.world = wd; wd.use_nodes = True; t = wd.node_tree; bg = t.nodes["Background"]
co = t.nodes.new("ShaderNodeTexCoord"); sp = t.nodes.new("ShaderNodeSeparateXYZ"); t.links.new(co.outputs["Generated"], sp.inputs[0])
r = t.nodes.new("ShaderNodeValToRGB"); e = r.color_ramp.elements; e[0].position = 0; e[0].color = rgb("FFF1D2"); e[1].position = .6; e[1].color = rgb("1F7FE6"); q = e.new(.14); q.color = rgb("A9DCFA")
t.links.new(sp.outputs[2], r.inputs[0])
mp = t.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (2.6, 2.6, 8); n = t.nodes.new("ShaderNodeTexNoise"); n.inputs["Scale"].default_value = 1.5; n.inputs["Detail"].default_value = 9; n.inputs["Roughness"].default_value = .56
r2 = t.nodes.new("ShaderNodeValToRGB"); r2.color_ramp.elements[0].position = .50; r2.color_ramp.elements[1].position = .64
t.links.new(co.outputs["Generated"], mp.inputs[0]); t.links.new(mp.outputs[0], n.inputs["Vector"]); t.links.new(n.outputs[0], r2.inputs[0])
mx = t.nodes.new("ShaderNodeMixRGB"); mx.inputs[2].default_value = (1.15, 1.12, 1.08, 1); t.links.new(r2.outputs[0], mx.inputs[0]); t.links.new(r.outputs[0], mx.inputs[1]); t.links.new(mx.outputs[0], bg.inputs[0]); bg.inputs[1].default_value = 1
sun = bpy.data.lights.new("soleil", "SUN"); sun.energy = 3.6; sun.angle = .02; sun.color = lin("FFE9C4"); q = bpy.data.objects.new("soleil", sun); q.rotation_euler = (math.radians(50), 0, math.radians(-42)); C.objects.link(q)

cam = bpy.data.cameras.new("c"); q = bpy.data.objects.new("c", cam); C.objects.link(q); S.camera = q; q.location = (0, -2, 6.2); q.rotation_euler = (math.radians(90), 0, 0)
cam.lens = 27; cam.sensor_width = 36; cam.shift_y = -(H/2-HZ*H)/max(W, H); cam.dof.use_dof = True; cam.dof.focus_distance = 120; cam.dof.aperture_fstop = .45
S.render.engine = "CYCLES"; S.cycles.samples = SPP; S.cycles.use_denoising = True; S.cycles.max_bounces = 5; S.render.resolution_x = W; S.render.resolution_y = H
S.view_settings.view_transform = "AgX"; S.view_settings.look = "AgX - High Contrast"; S.view_settings.exposure = .32
# Brume legere vers le lointain
S.render.filepath = out; bpy.ops.render.render(write_still=True)
