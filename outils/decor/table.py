"""Table de jeu et salle, rendues avec Blender Cycles. Usage : table.py sortie.png largeur echantillons"""
import bpy, math, random, sys
out, W, SPP = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
bpy.ops.wm.read_factory_settings(use_empty=True)
S = bpy.context.scene; C = bpy.context.collection; random.seed(4)

def rgb(h, k=1):
    v = [int(h[i:i+2], 16)/255 for i in (0, 2, 4)]
    return tuple(((c/12.92) if c <= .04045 else ((c+.055)/1.055)**2.4)*k for c in v) + (1,)

def mat(name, color, rough=.5, metal=0, coat=0, sheen=0, emit=0):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    for k, v in {"Base Color": rgb(color), "Roughness": rough, "Metallic": metal, "Coat Weight": coat, "Coat Roughness": .08,
                 "Sheen Weight": sheen, "Emission Color": rgb(color), "Emission Strength": emit}.items(): b.inputs[k].default_value = v
    return m, m.node_tree, b

def bump(t, b, scale, strength, kind="ShaderNodeTexNoise", dist=.02):
    co = t.nodes.new("ShaderNodeTexCoord"); n = t.nodes.new(kind); n.inputs["Scale"].default_value = scale
    bp = t.nodes.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = strength; bp.inputs["Distance"].default_value = dist
    t.links.new(co.outputs["Object"], n.inputs["Vector"])
    t.links.new(n.outputs["Distance" if "Voronoi" in kind else 0], bp.inputs["Height"]); t.links.new(bp.outputs[0], b.inputs["Normal"])

felt, t, b = mat("tapis", "0A47C2", .95, sheen=.04); b.inputs["Specular IOR Level"].default_value = .15; bump(t, b, 200, .5)
leather, t, b = mat("cuir", "5E0C24", .42, coat=.18); bump(t, b, 30, .55, "ShaderNodeTexVoronoi", .02)
brass, _, _ = mat("laiton", "F0B24A", .16, 1)
wood, t, b = mat("bois", "6B2A16", .28, coat=.8)
w = t.nodes.new("ShaderNodeTexNoise"); w.inputs["Scale"].default_value = 2.2; w.inputs["Detail"].default_value = 8
mp = t.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (1, 1, 14); co = t.nodes.new("ShaderNodeTexCoord")
r = t.nodes.new("ShaderNodeValToRGB"); r.color_ramp.elements[0].color = rgb("3A130B"); r.color_ramp.elements[0].position = .3
r.color_ramp.elements[1].color = rgb("A4502A"); r.color_ramp.elements[1].position = .7
t.links.new(co.outputs["Object"], mp.inputs[0]); t.links.new(mp.outputs[0], w.inputs["Vector"]); t.links.new(w.outputs[0], r.inputs[0]); t.links.new(r.outputs[0], b.inputs["Base Color"])
line, _, _ = mat("trait", "8FC3FF", .8, emit=.25)
gold_print, _, _ = mat("trait_or", "FFCE6B", .7, emit=.25)
floor, t, b = mat("sol", "241046", .16, coat=.5)

# ---------------------------------------------------------------- Forme de la table : rectangle tres arrondi
HX, HY, R = 4.35, 2.15, 1.95
def outline(d=0, n=40):
    hx, hy, r = HX+d, HY+d, R+d; p = []
    for cx, cy, a0 in ((hx-r, hy-r, 0), (-hx+r, hy-r, 90), (-hx+r, -hy+r, 180), (hx-r, -hy+r, 270)):
        for i in range(n+1):
            a = math.radians(a0+90*i/n); p.append((cx+r*math.cos(a), cy+r*math.sin(a)))
    return p

def sweep(name, d, z, profile, m):
    """Fait glisser un profil (decalage vers l'exterieur, hauteur) le long du contour."""
    vs, fs = [], []; k = len(profile); rings = [outline(d+o) for o, _ in profile]; n = len(rings[0])
    for i in range(n):
        for j in range(k): vs.append((*rings[j][i], z+profile[j][1]))
    for i in range(n):
        for j in range(k):
            a, c = i*k+j, ((i+1) % n)*k+j; fs.append((a, c, ((i+1) % n)*k+(j+1) % k, i*k+(j+1) % k))
    me = bpy.data.meshes.new(name); me.from_pydata(vs, [], fs); me.update()
    for f in me.polygons: f.use_smooth = True
    o = bpy.data.objects.new(name, me); o.data.materials.append(m); C.objects.link(o); return o

def oval(rx, rz, n=40, p=2.4):
    f = lambda v: math.copysign(abs(v)**(2/p), v)
    return [(rx*f(math.cos(2*math.pi*i/n)), rz*f(math.sin(2*math.pi*i/n))) for i in range(n)]

me = bpy.data.meshes.new("tapis"); pts = outline(.05); me.from_pydata([(x, y, 0) for x, y in pts], [], [tuple(range(len(pts)))])
o = bpy.data.objects.new("tapis", me); o.data.materials.append(felt); C.objects.link(o)
sweep("filet", .07, .05, oval(.055, .055, 16, 2), brass)
sweep("boudin", .43, .11, oval(.34, .23), leather)
sweep("couture", .43, .345, oval(.012, .008, 8, 2), mat("fil", "FFC983", .6)[0])
sweep("jonc", .80, .0, oval(.06, .06, 16, 2), brass)
sweep("caisse", .70, -.42, [(-.4, .40), (.10, .40), (.12, .30), (.02, .05), (-.02, -.25), (-.12, -.42), (-.4, -.42)], wood)
sweep("jonc_bas", .64, -.80, oval(.045, .045, 16, 2), brass)
sweep("liseret", -.42, .004, [(-.012, 0), (.012, 0), (.012, .003), (-.012, .003)], line)

def ring(x, y, r, th, z, m):
    bpy.ops.mesh.primitive_torus_add(major_radius=r, minor_radius=th, major_segments=160, minor_segments=8, location=(x, y, z)); q = bpy.context.object
    q.scale.z = .15; q.data.materials.append(m); bpy.ops.object.shade_smooth()
# Les deux anneaux croises de « Jeux a 2 » : un pour le talon, un pour la defausse
ring(-.62, .38, 1.02, .026, .004, gold_print); ring(.62, .38, 1.02, .026, .005, line)

# Porte-verres encastres
for x, y in ((-3.98, 1.80), (3.98, 1.80), (-4.62, -.55), (4.62, -.55)):
    bpy.ops.mesh.primitive_torus_add(major_radius=.20, minor_radius=.04, major_segments=64, minor_segments=16, location=(x, y, .335)); q = bpy.context.object
    q.data.materials.append(brass); bpy.ops.object.shade_smooth()
    bpy.ops.mesh.primitive_cylinder_add(radius=.19, depth=.02, location=(x, y, .335), vertices=64); bpy.context.object.data.materials.append(mat("fond", "0A0610", .3, .6)[0])

# Pied
bpy.ops.mesh.primitive_cylinder_add(radius=1.5, depth=2.2, location=(0, 0, -1.9), vertices=96); q = bpy.context.object; q.scale.x = 1.8; q.data.materials.append(wood); bpy.ops.object.shade_smooth()

def area(loc, size, col, power, target=(0, 0, 0)):
    l = bpy.data.lights.new("l", "AREA"); l.size = size; l.color = rgb(col)[:3]; l.energy = power
    q = bpy.data.objects.new("l", l); q.location = loc; C.objects.link(q)
    c = q.constraints.new("TRACK_TO"); e = bpy.data.objects.new("e", None); e.location = target; C.objects.link(e); c.target = e; c.track_axis = "TRACK_NEGATIVE_Z"; c.up_axis = "UP_Y"

sky = bpy.data.worlds.new("w"); S.world = sky; sky.use_nodes = True; n = sky.node_tree; bg = n.nodes["Background"]; bg.inputs[1].default_value = .85
co = n.nodes.new("ShaderNodeTexCoord"); sp = n.nodes.new("ShaderNodeSeparateXYZ"); r = n.nodes.new("ShaderNodeValToRGB"); e = r.color_ramp.elements
e[0].position = .42; e[0].color = rgb("5E9A3C"); e[1].position = 1; e[1].color = rgb("4A9BEE"); q = e.new(.50); q.color = rgb("FFF3DA"); q = e.new(.62); q.color = rgb("BFE3FA")
m = n.nodes.new("ShaderNodeMath"); m.operation = "MULTIPLY_ADD"; m.inputs[1].default_value = .5; m.inputs[2].default_value = .5
n.links.new(co.outputs["Generated"], sp.inputs[0]); n.links.new(sp.outputs[2], m.inputs[0]); n.links.new(m.outputs[0], r.inputs[0]); n.links.new(r.outputs[0], bg.inputs[0])
sun = bpy.data.lights.new("soleil", "SUN"); sun.energy = 2.6; sun.angle = .05; sun.color = rgb("FFE9C4")[:3]; q = bpy.data.objects.new("soleil", sun); q.rotation_euler = (math.radians(50), 0, math.radians(-42)); C.objects.link(q)
area((0, 7, 4), 5, "FFFFFF", 260, (0, 1, 0))
l = bpy.data.lights.new("lampe", "SPOT"); l.energy = 420; l.color = rgb("FFF6E6")[:3]; l.spot_size = math.radians(80); l.spot_blend = 1; q = bpy.data.objects.new("lampe", l); q.location = (0, .4, 4.6); C.objects.link(q)
cam = bpy.data.cameras.new("c"); q = bpy.data.objects.new("c", cam); C.objects.link(q); S.camera = q
q.location = (0, -9.6, 9.4); e = bpy.data.objects.new("cible", None); e.location = (0, .05, -.1); C.objects.link(e)
c = q.constraints.new("TRACK_TO"); c.target = e; c.track_axis = "TRACK_NEGATIVE_Z"; c.up_axis = "UP_Y"
cam.lens = 34.5; cam.shift_y = .012; cam.sensor_width = 36; 
S.render.engine = "CYCLES"; S.cycles.samples = SPP; S.cycles.use_denoising = True; S.cycles.max_bounces = 6
S.cycles.sample_clamp_indirect = 6; S.render.resolution_x = W; S.render.resolution_y = round(W*.62)
S.view_settings.view_transform = "AgX"; S.view_settings.look = "AgX - High Contrast"; S.view_settings.exposure = .25
S.render.film_transparent = True; S.render.image_settings.color_mode = 'RGBA'
from bpy_extras.object_utils import world_to_camera_view as wv
from mathutils import Vector
bpy.context.view_layer.update()
for nom, p in (('talon', (-.62, .38, 0)), ('defausse', (.62, .38, 0)), ('haut', (0, 2.9, .2)), ('tapis_haut', (0, 2.15, 0)), ('tapis_bas', (0, -2.15, 0)), ('gauche', (-5, 0, .2)), ('bas', (0, -2.8, -.8))):
    c = wv(S, S.camera, Vector(p)); print('POS', nom, round(c.x*1000-78), round((1-c.y)*620-115))
S.render.filepath = out; bpy.ops.render.render(write_still=True)
