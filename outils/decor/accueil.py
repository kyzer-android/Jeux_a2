"""Décor de l'accueil, rendus avec Blender Cycles. Usage : accueil.py pieces port|land sortie.png grand_cote echantillons"""
import os, sys; ICI = os.path.dirname(os.path.abspath(__file__)); RES = ICI+"/../../app/src/main/res/"; sys.path.insert(0, ICI)
from base import *
import base
from mathutils import Euler
nom, sens, out, G_, SPP = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5]); PORT = sens == "port"; W, H = (round(G_*.45), G_) if PORT else (G_, round(G_*.45)); rad = math.radians
def link(o): bpy.context.collection.objects.link(o); return o
def tex(f, rough=.6, coat=0):
    m = bpy.data.materials.new(f); m.use_nodes = True; t = m.node_tree; b = t.nodes["Principled BSDF"]; i = t.nodes.new("ShaderNodeTexImage"); i.image = bpy.data.images.load(f"{ICI}/textures/{f}.png"); t.links.new(i.outputs[0], b.inputs["Base Color"]); b.inputs["Roughness"].default_value = rough; b.inputs["Coat Weight"].default_value = coat; return m
def gloss(h, rough=.28, coat=.5, metal=0, emit=0):
    m = bpy.data.materials.new(h); m.use_nodes = True; b = m.node_tree.nodes["Principled BSDF"]
    for a, v in {"Base Color": rgb(h), "Roughness": rough, "Coat Weight": coat, "Metallic": metal, "Emission Color": rgb(h), "Emission Strength": emit}.items(): b.inputs[a].default_value = v
    return m
def place(o, loc, rot=(0, 0, 0), k=1): o.location = loc; o.rotation_euler = [rad(a) for a in rot]; o.scale = (k, k, k); return o
def rbox(d, r, m, seg=5, loc=(0, 0, 0), rot=(0, 0, 0), parent=None):
    bpy.ops.mesh.primitive_cube_add(size=1); o = bpy.context.object; o.scale = d; bpy.ops.object.transform_apply(location=False, rotation=False, scale=True); b = o.modifiers.new("b", "BEVEL"); b.width = r; b.segments = seg; b.limit_method = "NONE"; o.data.materials.append(m); bpy.ops.object.shade_smooth(); place(o, loc, rot)
    if parent: o.parent = parent
    return o
def vide(loc, rot=(0, 0, 0), k=1): return link(place(bpy.data.objects.new("e", None), loc, rot, k))
def tour(prof, m, k=64, loc=(0, 0, 0), rot=(0, 0, 0), parent=None):
    o = link(bpy.data.objects.new("t", Objet(m).lathe(prof, 0, k).mesh())); place(o, loc, rot)
    if parent: o.parent = parent
    return o
def rondrect(w, h, r, n=8):
    return [(sx*(w/2-r)+r*math.cos(rad(a+90*i/n)), sy*(h/2-r)+r*math.sin(rad(a+90*i/n))) for sx, sy, a in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)) for i in range(n+1)]
def carte(face, dos, loc, rot, k=1, ep=.028):
    """Carte debout, face vers -y, haute de 1.417."""
    P = rondrect(1, 1.417, .13); n = len(P); vs = [(x, -ep/2, z) for x, z in P]+[(x, ep/2, z) for x, z in P]; me = bpy.data.meshes.new("c"); me.from_pydata(vs, [], [tuple(range(n)), tuple(range(2*n-1, n-1, -1))]+[(i, n+i, n+(i+1) % n, (i+1) % n) for i in range(n)])
    for m in (face, dos, gloss("F4F1FA", .5, 0)): me.materials.append(m)
    uv = me.uv_layers.new()
    for p in me.polygons:
        p.material_index = 0 if p.index == 0 else 1 if p.index == 1 else 2
        for l in p.loop_indices: v = me.vertices[me.loops[l].vertex_index].co; uv.data[l].uv = ((v.x if p.index != 1 else -v.x)+.5, v.z/1.417+.5)
    me.update(); return link(place(bpy.data.objects.new("c", me), loc, rot, k))
def texte(s, h, m, loc, rot=(90, 0, 0), parent=None, ep=.004):
    c = bpy.data.curves.new("t", "FONT"); c.body = s; c.font = bpy.data.fonts.load(RES+"font/fredoka_700.ttf", check_existing=True); c.size = h; c.align_x = "CENTER"; c.align_y = "CENTER"; c.extrude = ep; c.materials.append(m); o = link(place(bpy.data.objects.new("t", c), loc, rot))
    if parent: o.parent = parent
    return o
def de(loc, rot, k=1, corps="FFF7E6", pts="C2203A"):
    e = vide(loc, rot, k); rbox((1, 1, 1), .16, gloss(corps, .18), 6, parent=e); q = gloss(pts, .3); d = .26
    F = {1: [(0, 0)], 2: [(-d, -d), (d, d)], 3: [(-d, -d), (0, 0), (d, d)], 5: [(-d, -d), (-d, d), (0, 0), (d, -d), (d, d)], 6: [(-d, -d), (-d, 0), (-d, d), (d, -d), (d, 0), (d, d)]}
    for v, f in ((5, lambda a, b: ((a, -.5, b), (90, 0, 0))), (3, lambda a, b: ((.5, a, b), (0, 90, 0))), (6, lambda a, b: ((a, b, .5), (0, 0, 0))), (2, lambda a, b: ((-.5, a, b), (0, 90, 0))), (1, lambda a, b: ((a, b, -.5), (0, 0, 0)))):
        for a, b in F[v]: l, r = f(a, b); tour([(.001, .012), (.09, .012), (.1, .004), (.1, -.02), (.001, -.02)], q, 24, l, r, e)
    return e
def pion_othello(loc, rot, k=1):
    e = vide(loc, rot, k); pr = [(.001, .13), (.40, .13), (.47, .10), (.5, .05), (.5, 0)]; tour(pr, gloss("F6F4EE", .2), 64, parent=e); tour([(r, -z) for r, z in pr[::-1]], gloss("15181F", .16), 64, parent=e); return e
def dame(loc, rot, k, h):
    pr = [(.001, .09), (.16, .09), (.19, .12), (.22, .12), (.25, .085), (.34, .085), (.37, .13), (.45, .13), (.5, .08), (.5, -.08), (.45, -.13), (.001, -.13)]; o = tour(pr, gloss(h, .16), 72); return place(o, loc, rot, k)
def tuile(n, h, loc, rot, k=1):
    e = vide(loc, rot, k); rbox((.8, .2, 1.05), .07, gloss("FFF6E2", .22), 5, parent=e); m = gloss(h, .3); texte(str(n), .62, m, (0, -.101, .14), parent=e); tour([(.001, .01), (.13, .01), (.13, -.02)], m, 32, (0, -.1, -.33), (90, 0, 0), e); return e
def graine(loc, k, h="7FB5A0"): o = link(bpy.data.objects.new("g", Objet(gloss(h, .12)).blob((0, 0, 0), (1, .9, .8), 0, 3, .05, 3).mesh())); return place(o, loc, (20, 30, 10), k)
def gemme(loc, rot, k):
    o = link(bpy.data.objects.new("d", Objet(gloss("4CC3FF", .03, 1)).lathe([(.001, .28), (.30, .28), (.5, .08), (.001, -.52)], 0, 8).mesh(False))); return place(o, loc, rot, k)
def anneau(loc, R, r, m, rot=(90, 0, 0)):
    bpy.ops.mesh.primitive_torus_add(major_radius=R, minor_radius=r, major_segments=160, minor_segments=24); o = bpy.context.object; bpy.ops.object.shade_smooth(); o.data.materials.append(m); return place(o, loc, rot)
def zone(loc, cible, size, h, p):
    l = bpy.data.lights.new("a", "AREA"); l.size = size; l.color = lin(h); l.energy = p; q = link(bpy.data.objects.new("a", l)); q.location = loc; q.rotation_euler = (Vector(cible)-Vector(loc)).to_track_quat("-Z", "Y").to_euler(); return q
def rendu(loc, lens, hz=.5, focus=None, fstop=2, expo=0, look="AgX - High Contrast", tilt=0, bounces=7):
    S = bpy.context.scene; cam = bpy.data.cameras.new("c"); q = link(bpy.data.objects.new("c", cam)); S.camera = q; q.location = loc; q.rotation_euler = (rad(90+tilt), 0, 0); cam.lens = lens; cam.sensor_width = 36; cam.sensor_fit = "AUTO"; cam.clip_end = 3000; cam.shift_y = -(H/2-hz*H)/max(W, H)
    if focus: cam.dof.use_dof = True; cam.dof.focus_distance = focus; cam.dof.aperture_fstop = fstop
    S.render.engine = "CYCLES"; S.cycles.samples = SPP; S.cycles.use_denoising = True; S.cycles.max_bounces = bounces; S.cycles.sample_clamp_indirect = 5; S.render.resolution_x = W; S.render.resolution_y = H; S.view_settings.view_transform = "AgX"; S.view_settings.look = look; S.view_settings.exposure = expo; S.render.filepath = out; bpy.ops.render.render(write_still=True)

def pieces():
    """Les pièces des neuf jeux, en vol."""
    rng = start(1); T = {f: tex(f) for f in ("as_coeur", "roi", "dame", "sept", "douze", "joker", "phase", "diamant", "chameau", "dos", "dosb", "deux", "valet")}
    # Fond : un mur bleu nuit éclairé par derrière
    bpy.ops.mesh.primitive_plane_add(size=90, location=(0, 9, 0), rotation=(rad(90), 0, 0)); mur = bpy.context.object; m = bpy.data.materials.new("mur"); m.use_nodes = True; t = m.node_tree; b = t.nodes["Principled BSDF"]; b.inputs["Roughness"].default_value = .9
    g = t.nodes.new("ShaderNodeNewGeometry"); v = t.nodes.new("ShaderNodeVectorMath"); v.operation = "DISTANCE"; v.inputs[1].default_value = (0, 9, 1.0 if PORT else .5); r = ramp(t, [(0, "3E8BFF"), (.35, "1C4FC4"), (.75, "2A1E7A"), (1, "150F45")]); mr = t.nodes.new("ShaderNodeMapRange"); mr.inputs[2].default_value = 13; L = t.links.new; L(g.outputs["Position"], v.inputs[0]); L(v.outputs["Value"], mr.inputs[0]); L(mr.outputs[0], r.inputs[0]); L(r.outputs[0], b.inputs["Base Color"]); L(r.outputs[0], b.inputs["Emission Color"]); b.inputs["Emission Strength"].default_value = .42; mur.data.materials.append(m)
    d = .55 if PORT else .6; z = 4.35 if PORT else .3; k = 1.5 if PORT else 2.1; anneau((-d*k, 4, z), 1.15*k, .085*k, gloss("FFC04A", .2, .3, .9, .12)); anneau((d*k, 4.25, z), 1.15*k, .085*k, gloss("6FC3FF", .2, .3, .8, .12))
    if PORT:
        carte(T["as_coeur"], T["dos"], (-1.55, 0, 5.15), (8, 14, -14), 1.75); carte(T["sept"], T["dosb"], (1.75, .4, 5.5), (-6, -16, 16), 1.6); tuile(8, "E8590C", (-.05, -.6, 3.65), (-12, -10, 12), 1.15); de((2.35, -.6, 3.55), (28, 18, 32), .85); pion_othello((-2.55, -.3, 3.3), (62, 24, 0), 1.15); gemme((.35, .3, 6.45), (18, 12, 0), .95); graine((-.5, .2, 6.75), .24); graine((2.9, .8, 6.6), .2, "D9A25F"); dame((-2.9, 1.5, 6.9), (70, -20, 0), 1.0, "9C1F3F")
        carte(T["roi"], T["dos"], (1.35, .1, -5.0), (6, 12, -13), 1.85); carte(T["joker"], T["dosb"], (-1.7, .3, -5.55), (-8, -14, 15), 1.7); dame((-2.45, -.7, -3.75), (58, 22, 0), 1.25, "9C1F3F"); dame((-1.35, -.2, -3.6), (66, -12, 0), 1.0, "F3EBDA"); tuile(3, "1560DC", (-.15, -.9, -6.35), (-10, 12, -14), 1.05); de((2.55, -.9, -6.7), (-24, 30, 20), .8, "E0344C", "FFFFFF"); pion_othello((2.8, .3, -3.55), (-55, 20, 0), 1.0); graine((.2, -.5, -3.75), .3); graine((.75, 0, -3.5), .2, "D9A25F"); gemme((-2.9, .5, -6.9), (-14, 24, 0), .8)
    else:
        carte(T["as_coeur"], T["dos"], (-6.15, 0, .75), (8, 14, -13), 1.75); carte(T["roi"], T["dos"], (-5.0, .7, -.15), (0, -8, 9), 1.6); tuile(8, "E8590C", (-6.35, -.8, -1.75), (-12, -10, 12), 1.05); de((-4.75, -.6, -2.05), (28, 18, 32), .85); pion_othello((-4.55, -.2, 1.95), (62, 24, 0), 1.0); dame((-7.0, .4, 2.55), (66, -12, 0), .9, "F3EBDA"); graine((-5.55, -.3, 2.45), .24); graine((-3.9, .4, -1.2), .2, "D9A25F"); gemme((-3.75, 1.2, .95), (14, 10, 0), .8)
        carte(T["sept"], T["dosb"], (6.1, .1, .8), (-6, -16, 14), 1.75); carte(T["joker"], T["dosb"], (5.05, .8, -.1), (0, 10, -10), 1.6); dame((6.55, -.8, -1.55), (58, 22, 0), 1.15, "9C1F3F"); tuile(3, "1560DC", (5.05, -.7, -2.0), (-10, 12, -12), 1.0); de((4.6, -.4, 1.9), (-24, 30, 20), .75, "E0344C", "FFFFFF"); gemme((7.0, .2, 2.55), (-14, 24, 0), .85); pion_othello((7.1, .6, -2.75), (-55, 20, 0), .9); graine((5.6, -.3, 2.5), .24); graine((4.0, .5, .9), .2, "D9A25F")
    et = [gloss("FFE3A0", .4, 0, 0, 5), gloss("9AD4FF", .4, 0, 0, 5), gloss("FF9AC4", .4, 0, 0, 4)]; ba = Objet(et[0]).blob((0, 0, 0), 1, 0, 2, 0)
    for i in range(70): o = Objet(et[i % 3]).blob((0, 0, 0), 1, 0, 2, 0).mesh(); a, c = (4.2, 8.5) if PORT else (9, 4.4); link(place(bpy.data.objects.new("e", o), (rng.uniform(-a, a), rng.uniform(2, 7), rng.uniform(-c, c)), (0, 0, 0), rng.uniform(.018, .06)))
    zone((-7, -9, 9), (0, 0, 0), 6, "FFF3DC", 1250); zone((9, -6, -3), (0, 0, 0), 5, "7FB8FF", 900); zone((0, 6, 9), (0, 0, 0), 5, "FF8FC8", 700); zone((-8, 4, -7), (0, 0, 0), 5, "4FD0FF", 600); zone((3, -13, -9), (0, 0, -5), 6, "FFF6EA", 1100)
    wd = bpy.data.worlds.new("w"); bpy.context.scene.world = wd; wd.use_nodes = True; wd.node_tree.nodes["Background"].inputs[0].default_value = rgb("2A3F8F"); wd.node_tree.nodes["Background"].inputs[1].default_value = .55; rendu((0, -20, 0), 50, .5, 20, .35, .1)

globals()[nom]()
