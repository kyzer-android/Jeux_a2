"""Décors de l'accueil, rendus avec Blender Cycles. Usage : accueil.py pieces|salon|terrasse port|land sortie.png grand_cote echantillons"""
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
    """A. Les pièces des neuf jeux, en vol."""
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

def livre_boite(x, z, y, m, d, w, h, a=0): return rbox((w, d, h), .012, m, 3, (x, y, z+h/2), (0, a, 0))
def table_ronde(x, y, z=0, R=.62, h=.74, jeu=True, tapis="1B7A55"):
    bois, clair = gloss("6E3A20", .35, .4), gloss("9A5A32", .35, .4); tour([(.001, h), (R, h), (R+.015, h-.012), (R+.015, h-.04), (R-.01, h-.055), (.001, h-.055)], clair, 96, (x, y, z)); tour([(.001, h+.004), (R*.84, h+.004), (R*.84, h)], gloss(tapis, .95, 0), 96, (x, y, z)); tour([(.05, h-.05), (.045, .4), (.07, .25), (.05, .12), (.26, .045), (.28, .02), (.28, 0)], bois, 48, (x, y, z))
    if not jeu: return
    T = [tex(f) for f in ("as_coeur", "roi", "valet", "dame", "dix")]; dos = tex("dos"); s = .115; H_ = z+h+.009
    for i, (a, b, c) in enumerate(((-.17, -.17, 12), (-.05, -.2, 4), (.07, -.2, -4), (.19, -.17, -12))): carte(T[i], dos, (x+a, y+b, H_+i*.0012), (-90, 0, c), s, .006)
    for i in range(6): carte(dos, dos, (x-.1, y+.1, H_+i*.002), (-90, 0, 5+i), s, .01)
    carte(T[4], dos, (x+.06, y+.1, H_), (-90, 0, -6), s, .006); J = [gloss("E0344C", .3), gloss("FFC04A", .3), gloss("2F7BE0", .3)]
    for q, (a, b) in enumerate(((-.36, .02), (-.33, .12), (.35, .03), (.31, .14))):
        for i in range(4+q % 3): tour([(.001, .012), (.032, .012), (.034, .009), (.034, 0)], J[(q+i // 2) % 3], 32, (x+a, y+b, H_+i*.0125))
    de((x+.22, y+.24, H_+.02), (0, 0, 25), .04); de((x+.29, y+.2, H_+.02), (90, 0, 60), .04)
def fauteuil(x, y, a, h, z=0):
    e = vide((x, y, z), (0, 0, a)); m = gloss(h, .85, 0); p = gloss("5A3520", .4); rbox((.78, .74, .22), .07, m, 5, (0, 0, .34), parent=e); rbox((.62, .6, .14), .06, m, 5, (0, -.05, .50), parent=e); rbox((.78, .2, .72), .09, m, 5, (0, .33, .74), (-10, 0, 0), e)
    for s in (-1, 1): rbox((.17, .74, .36), .075, m, 5, (s*.37, -.02, .52), parent=e)
    for i in (-1, 1):
        for j in (-1, 1): rbox((.05, .05, .24), .01, p, 2, (i*.32, j*.3, .12), parent=e)
def guirlande(pts, n, k=.03, h="FFB84F", force=4.2):
    P = []
    for (a, b) in zip(pts, pts[1:]):
        a, b = Vector(a), Vector(b)
        for i in range(n): t = i/n; P.append(a.lerp(b, t)-Vector((0, 0, (a-b).length*.10*4*t*(1-t))))
    P.append(Vector(pts[-1])); link(bpy.data.objects.new("f", Objet(mat("2A2420")).tube(P, k*.16, 0, 5).mesh())); m = gloss(h, .3, 0, 0, force); me = Objet(m, mat("2A2420")).blob((0, 0, -1.3), (.8, .8, 1), 0, 2, 0).tube([(0, 0, -.5), (0, 0, 0)], .35, 1, 8).mesh()
    for p in P[1:-1:2]: link(place(bpy.data.objects.new("b", me), p, (0, 0, 0), k))
def plante(x, y, z, k, h="3F8A4C"):
    tour([(.001, 0), (.12, 0), (.17, .28), (.18, .3), (.15, .3), (.14, .26), (.001, .26)], gloss("C86A3E", .6, 0), 40, (x, y, z)).scale = (k, k, k); r = np.random.default_rng(4); o = Objet(gloss(h, .5, .1))
    for i in range(22):
        a = r.uniform(0, 6.28); L = r.uniform(.35, .7); d = Vector((math.cos(a), math.sin(a), 0)); w = Vector((-d.y, d.x, 0)); P = [d*(L*.75*t**1.3)+Vector((0, 0, .26+L*(1.25*t-.65*t*t))) for t in np.linspace(0, 1, 8)]; vs = [p+w*s*.055*math.sin(math.pi*min(1, .12+j/7.6)) for j, p in enumerate(P) for s in (-1, 1)]; o.add(vs, [(2*j, 2*j+1, 2*j+3, 2*j+2) for j in range(7)])
    link(place(bpy.data.objects.new("p", o.mesh()), (x, y, z), (0, 0, 0), k))

def salon():
    """B. Un soir au coin du feu."""
    rng = start(2); bois = gloss("5B2F1B", .4, .3); mur = gloss("1F5E63", .8, 0); boise = gloss("184B50", .6, .1); blanc = gloss("F2E8D8", .6, 0); Z = 4.9 if PORT else 4.3; Y = 2.6
    for i in range(76): rbox((.196, 9, .04), .004, gloss(("8A5230", "965B36", "7E4828")[i % 3], .32, .35), 2, (-7.5+i*.2, -1.6+(i % 4)*.3, -.02))
    rbox((16, .1, Z), .001, mur, 1, (0, Y+.05, Z/2)); rbox((16, .06, 1.0), .01, boise, 2, (0, Y-.02, .5)); rbox((16, .1, .07), .015, gloss("C99A4E", .4), 3, (0, Y-.03, 1.03))
    for i in range(-12, 13): rbox((.5, .03, .7), .02, boise, 3, (i*.62, Y-.06, .52))
    rbox((16, 8, .06), .001, gloss("7A4A2C", .6), 1, (0, -1.4, Z+.03))
    for i in range(-5, 6): rbox((.17, 8, .2), .02, bois, 2, (i*1.35, -1.4, Z-.1))
    # Fenêtre sur la neige
    w, h, b = 2.3, 2.3, (1.95 if PORT else 1.35); bpy.ops.mesh.primitive_plane_add(size=1, location=(0, Y-.02, b+h/2), rotation=(rad(90), 0, 0)); o = bpy.context.object; o.scale = (w, h, 1); m = bpy.data.materials.new("nuit"); m.use_nodes = True; t = m.node_tree; i_ = t.nodes.new("ShaderNodeTexImage"); i_.image = bpy.data.images.load(RES+"drawable-nodpi/decor_aurore.webp"); mp = t.nodes.new("ShaderNodeMapping"); tc = t.nodes.new("ShaderNodeTexCoord"); mp.inputs["Scale"].default_value = (.5, .8, 1); mp.inputs["Location"].default_value = (.12, .2, 0); em = t.nodes.new("ShaderNodeEmission"); em.inputs[1].default_value = 1.15; L = t.links.new; L(tc.outputs["UV"], mp.inputs[0]); L(mp.outputs[0], i_.inputs[0]); L(i_.outputs[0], em.inputs[0]); L(em.outputs[0], next(n for n in t.nodes if n.type == "OUTPUT_MATERIAL").inputs[0]); o.data.materials.append(m)
    for x in (-w/2, 0, w/2): rbox((.09, .12, h+.1), .015, blanc, 3, (x, Y-.07, b+h/2))
    for z in (b, b+h*.55, b+h): rbox((w+.1, .12, .08), .015, blanc, 3, (0, Y-.07, z))
    rbox((w+.35, .3, .06), .015, blanc, 3, (0, Y-.15, b-.05))
    for s in (-1, 1):
        r = Objet(gloss("B8323C", .8, 0)); k = 60; vs = [(s*(w/2-.12+.62*i/k), Y-.2+.05*math.sin(i*.95), zz) for zz in (Z-.42, .95) for i in range(k+1)]; r.add(vs, [(i, i+1, k+2+i, k+1+i) for i in range(k)]); link(bpy.data.objects.new("rideau", r.mesh()))
    link(bpy.data.objects.new("tr", Objet(gloss("C99A4E", .25, .3, .9)).tube([(-1.95, Y-.2, Z-.4), (1.95, Y-.2, Z-.4)], .025, 0, 12).mesh())); plante(-.72, Y-.2, b-.02, .75); [tour([(.001, .14), (.03, .14), (.035, .13), (.035, 0)], gloss("FFF3DC", .5), 24, (x, Y-.2, b-.02)) for x in (.55, .72)]; fl = gloss("FFB347", .5, 0, 0, 30); [link(place(bpy.data.objects.new("fl", Objet(fl).lathe([(.001, 0), (.012, .02), (.001, .06)], 0, 12).mesh()), (x, Y-.2, b+.125))) for x in (.55, .72)]
    # Cheminée
    X = -3.35; br = [gloss(c, .85, 0) for c in ("B5674A", "A65A40", "C27A58", "9C4E38")]
    for j in range(37):
        for i in range(8):
            x = X-.92+i*.262+(.13 if j % 2 else 0); z = .06+j*.115
            if abs(x-X) > 1.02 or (abs(x-X) < .58 and z < 1.02): continue
            rbox((.25, .5, .103), .01, br[rng.integers(4)], 2, (x, Y-.28+rng.uniform(-.006, .006), z))
    rbox((2.1, .46, 3.1), .001, gloss("7A4636", .9, 0), 1, (X, Y-.24+.05, 3.1/2+1.05)) if False else None; rbox((1.16, .02, 1.0), .001, gloss("1A0E0A", .9, 0), 1, (X, Y-.05, .5)); rbox((2.4, .72, .12), .02, bois, 3, (X, Y-.34, 1.22)); rbox((2.2, .9, .07), .015, gloss("5E5A5C", .7), 3, (X, Y-.5, .03))
    for a, y in ((14, -.3), (-16, -.36), (2, -.24)): link(place(bpy.data.objects.new("b", Objet(gloss("4A2A18", .9, 0)).tube([(-.36, 0, 0), (.36, 0, 0)], .07, 0, 12).mesh()), (X, Y+y, .16+(.1 if a == 2 else 0)), (0, 0, a)))
    for i in range(16): k = rng.uniform(.6, 1.15); link(place(bpy.data.objects.new("f", Objet(gloss(("FF7A1A", "FFB52E", "FFE27A")[i % 3], 1, 0, 0, (.3, .4, .5)[i % 3])).lathe([(.001, 0), (.07, .08), (.085, .17), (.05, .32), (.001, .52)], 0, 14, wob=.1, seed=i).mesh()), (X+rng.uniform(-.3, .3), Y-.3+rng.uniform(-.06, .06), .2), (rng.uniform(-8, 8), rng.uniform(-10, 10), 0), k*(1-.25*(i % 3)/2)))
    lamp(X, Y-.55, .55, "FF8A3A", 95, .25)
    for x, h_, c in ((X-.85, .26, "FFC04A"), (X-.6, .18, "E0344C"), (X+.78, .3, "2F7BE0")): tour([(.001, 0), (.07, 0), (.1, h_*.45), (.05, h_*.8), (.07, h_)], gloss(c, .2), 32, (x, Y-.34, 1.28))
    carte(tex("as_coeur"), tex("dos"), (X-.13, Y-.42, 2.2), (0, 0, 0), .62); carte(tex("roi"), tex("dos"), (X+.62, Y-.42, 2.2), (0, 0, 0), .001); rbox((.86, .05, 1.12), .02, gloss("C99A4E", .3, .3, .8), 3, (X-.13, Y-.47+.09, 2.2)); 
    # Étagère de jeux
    X = 3.45; bb = gloss("6E3A20", .4, .3)
    for x in (X-1.15, X+1.15): rbox((.06, .42, 3.3), .01, bb, 2, (x, Y-.25, 1.65))
    for j in range(6): rbox((2.36, .42, .05), .01, bb, 2, (X, Y-.25, .1+j*.63))
    rbox((2.3, .03, 3.3), .005, gloss("4A2616", .6), 1, (X, Y-.06, 1.65)); C_ = ("E0344C", "FFC04A", "2F7BE0", "14A06F", "8E5BE8", "F0702E", "F2E8D8", "1FA8C9", "D8427E", "2B3F8F")
    for j in range(5):
        x = X-1.08; z = .128+j*.63
        while x < X+.95:
            if rng.uniform() < .24 and x < X+.45:
                for q in range(rng.integers(2, 5)): h_ = rng.uniform(.07, .11); rbox((.5, .34, h_), .01, gloss(C_[rng.integers(10)], .45), 2, (x+.27, Y-.28, z+h_/2)); z += h_+.002
                z = .128+j*.63; x += .56
            else: w_ = rng.uniform(.05, .13); h_ = rng.uniform(.34, .52); rbox((w_, .3, h_), .008, gloss(C_[rng.integers(10)], .45), 2, (x+w_/2, Y-.28, z+h_/2)); rbox((w_*.7, .01, .03), .002, gloss("FFE9B5", .4), 1, (x+w_/2, Y-.435, z+h_*.75)); x += w_+.006
    plante(X-.7, Y-.25, 3.3, .7); de((X+.2, Y-.28, 3.42), (0, 0, 25), .2, "E0344C", "FFFFFF"); de((X+.5, Y-.25, 3.42), (90, 0, 50), .2)
    guirlande([(-1.75, Y-.3, Z-.28), (0, Y-.3, Z-.2), (1.75, Y-.3, Z-.28)], 14, .038); guirlande([(-4.3, Y-.45, 1.34), (-2.35, Y-.45, 1.34)], 16, .026)
    # Tapis, table, fauteuils
    yt = -2.6 if PORT else -.3
    tour([(.001, .012), (1.05, .012), (1.05, 0)], gloss("E9D2A6", 1, 0), 96, (0, yt+.1, 0)); tour([(1.05, .014), (1.45, .014), (1.45, 0)], gloss("A8323E", 1, 0), 96, (0, yt+.1, 0)); tour([(1.45, .012), (1.62, .012), (1.64, 0)], gloss("E9D2A6", 1, 0), 96, (0, yt+.1, 0)); table_ronde(0, yt, R=.5 if PORT else .62)
    if PORT: fauteuil(-1.0, yt+.95, 40, "E8A92E"); fauteuil(1.0, yt+.95, -40, "C22F45")
    else: fauteuil(-1.95, .55, 38, "E8A92E"); fauteuil(1.95, .55, -38, "C22F45")
    # Suspension
    lx, ly, lz = (0, -.6, 3.75) if PORT else (0, 0, 3.2); tour([(.05, .3), (.1, .27), (.3, .06), (.33, 0), (.31, 0), (.28, .06), (.08, .25)], gloss("E8A92E", .3, .4), 64, (lx, ly, lz)); link(bpy.data.objects.new("fil", Objet(mat("1E1A18")).tube([(lx, ly, lz+.28), (lx, ly, Z)], .012, 0, 6).mesh())); link(place(bpy.data.objects.new("am", Objet(gloss("FFE3A8", .4, 0, 0, 14)).blob((0, 0, 0), .085, 0, 3, 0).mesh()), (lx, ly, lz+.05))); lamp(lx, ly, lz-.12, "FFD08A", 95, .15); chats = None
    zone((-2.5, -5.5, 3.6), (0, .5, 1), 3, "FFCF94", 170); lamp(0, yt+.2, 2.7, "FFD6A0", 38, .5); zone((3.5, -4.5, 3.6), (2.5, 2, 1.4), 2.5, "FFD9A8", 90); zone((0, Y-.5, 3), (0, -2, 0), 2, "6FA8FF", 40)
    if not PORT:
        plante(-5.35, Y-.55, 0, 1.9); plante(5.45, Y-.55, 0, 1.9)
        for x in (-5.3, 5.4): rbox((.12, .1, .2), .02, gloss("C99A4E", .3, .3, .8), 3, (x, Y-.05, 2.35)); tour([(.13, 0), (.09, .24)], gloss("FFE0A8", .6, 0, 0, 2.2), 32, (x, Y-.2, 2.4)); lamp(x, Y-.55, 2.5, "FFC98A", 42, .15)
    wd = bpy.data.worlds.new("w"); bpy.context.scene.world = wd; wd.use_nodes = True; wd.node_tree.nodes["Background"].inputs[0].default_value = rgb("5A4A66"); wd.node_tree.nodes["Background"].inputs[1].default_value = .45
    if PORT: rendu((0, -5.6, 2.15), 32, .37, 4.2, 6, .75)
    else: rendu((0, -5.4, 1.75), 24, .47, 6, 6, 1.05)

def terrasse():
    """C. Une terrasse au bord du lac, au crépuscule."""
    rng = start(6)
    def h(x, y):
        d = y; side = 9*smooth(16, 60, abs(x)+.02*d)*smooth(10, 60, d)*(.4+noise(x/20+5, y/20, 5, 5)); return -3.2+side*1.0+14*smooth(110, 170, d)*(.3+noise(x/46, y/46, 7, 5))+75*smooth(170, 300, d)*noise(x/92+3.2, y/92+1.7, 9, 7, True)**1.9*(1.15-.55*np.exp(-(x/45)**2))
    def col(X, Y, Z, s): n = noise(X[..., 0]/5, Y[..., 0]/5, 9, 5)[..., None]; c = mix(lin("2E5A3C"), lin("4A7A46"), n); c = mix(c, mix(lin("5B5A8C"), lin("7F78A8"), n), smooth(15, 26, Z)); return mix(c, lin("FFE8F0"), smooth(34, 46, Z+16*(n-.5)))
    terrain(h, col, far=420); water("2C5E8C", "3A5C9E", 10, 100, -2.2, .05, .05); F = [sapin("1F5A44"), sapin("276B4C"), sapin("19493A")]; scatter(F, 1500, h, 22, 190, (4, 8), lambda x, y, z: z > -2, spread=1); 
    for x, y, k in ((-6.4, 9.5, 6.5), (-8.2, 13, 9), (6.6, 10, 7), (8.6, 14, 9.5), (-10.5, 17, 9), (11, 18, 10)): put(F[int(k) % 3], x, y, -2.4, k)
    if PORT: put(F[0], -3.6, 8.2, -2.2, 6.2); put(F[1], 3.9, 9, -2.2, 6.6)
    for i in range(60): rbox((.215, 7, .06), .008, gloss(("9A6A42", "A8764A", "8C5E3A")[i % 3], .5, .15), 2, (-6.5+i*.22, 1.0, -.03))
    fer = gloss("3A2A22", .5)
    for x in np.arange(-6.4, 6.5, 1.6): rbox((.1, .1, 1.05), .012, fer, 2, (x, 4.3, .5))
    rbox((13, .13, .07), .02, gloss("8C5E3A", .4), 3, (0, 4.3, 1.05))
    for z in (.25, .5, .75): link(bpy.data.objects.new("c", Objet(mat("1E1A18")).tube([(-6.4, 4.3, z), (6.4, 4.3, z)], .014, 0, 6).mesh()))
    poles = (-1.95, 1.95) if PORT else (-4.3, 4.3)
    for x in poles: rbox((.11, .11, 4.6), .015, fer, 2, (x, 4.1, 2.3)); rbox((.11, .11, 4.6), .015, fer, 2, (x*1.05, -.6, 2.3))
    z = 4.35; a, b = poles
    guirlande([(a, 4.1, z), (b, 4.1, z)], 18, .055); guirlande([(a, 4.1, z-.05), (b*1.05, -.6, z)], 26, .05); guirlande([(b, 4.1, z-.05), (a*1.05, -.6, z)], 26, .05); guirlande([(a, 4.1, z), (a*1.05, -.6, z)], 18, .05); guirlande([(b, 4.1, z), (b*1.05, -.6, z)], 18, .05)
    yt = -1.5 if PORT else .9; tour([(.001, .012), (1.3, .012), (1.32, 0)], gloss("E9D2A6", 1, 0), 96, (0, yt, 0)); tour([(1.0, .014), (1.14, .014), (1.14, .01)], gloss("2F6FB0", 1, 0), 96, (0, yt, 0)); table_ronde(0, yt, R=.5 if PORT else .62, tapis="1C5BB8"); fauteuil(-1.02 if PORT else -1.35, yt+(.95 if PORT else .5), 40 if PORT else 55, "F0B43C"); fauteuil(1.02 if PORT else 1.35, yt+(.95 if PORT else .5), -40 if PORT else -55, "D8405A")
    def lanterne(x, y, k=1, z=0):
        e = vide((x, y, z), (0, 0, 20), k); m = gloss("2A2220", .4, .2, .6); rbox((.24, .24, .03), .005, m, 2, (0, 0, .015), parent=e); rbox((.26, .26, .03), .005, m, 2, (0, 0, .42), parent=e)
        for i in (-1, 1):
            for j in (-1, 1): rbox((.018, .018, .4), .002, m, 1, (i*.105, j*.105, .21), parent=e)
        o = tour([(.17, .43), (.06, .53), (.001, .54)], m, 4, parent=e); tour([(.001, .2), (.045, .2), (.045, .03)], gloss("FFE9C0", .6, 0, 0, 1.2), 24, parent=e); tour([(.001, .21), (.022, .25), (.001, .33)], gloss("FFB347", .5, 0, 0, 40), 12, parent=e); lamp(x, y-.02, z+.3*k, "FFA04A", 9*k, .08)
    P = ((-.72, -2.15, .8), (.78, -2.05, .7), (1.5, .9, 1.2), (-1.5, 1.0, 1.2)) if PORT else ((-2.6, .1, 1), (-2.95, -.35, .8), (2.7, 0, 1.05), (3.6, 2.6, 1), (-3.7, 2.7, 1))
    for q in P: lanterne(*q)
    for x, y, k in (((-1.75, 1.9, 1.5), (1.8, 2.1, 1.45)) if PORT else ((-3.6, 1.6, 1.6), (3.6, 1.4, 1.6), (-4.6, 3.4, 1.4), (4.7, 3.3, 1.4))): plante(x, y, 0, k)
    sky([(0, "FFB07A"), (.05, "FF8E8A"), (.13, "C86BB0"), (.28, "5B4DB0"), (.55, "1C2468")], "FFC9C0", .56, .72, (2, 2, 11), sun=((.0 if PORT else -.42, 1, .02), "FFFFFF", 0, "FF9A5A", .5), stars=.5, strength=.75); sunlight(14, 205, "FFA07A", 1.0); sunlight(50, 30, "9FA8FF", .7); haze("D98AA8", 90, 460, .55)
    lune = Vector((.17 if PORT else .33, 1, .37 if PORT else .23))*600; link(place(bpy.data.objects.new("l", Objet(gloss("FFEFC8", 1, 0, 0, 1.25)).blob((0, 0, 0), 26 if PORT else 22, 0, 4, 0).mesh()), lune)).data.materials[0]["sansbrume"] = 1
    lamp(0, yt, 3.2, "FFC98A", 55, .8)
    if PORT: rendu((0, -4.6, 2.15), 30, .43, 4.8, 7, .5)
    else: rendu((0, -4.9, 1.85), 24, .47, 6, 6, .6)
globals()[nom]()
