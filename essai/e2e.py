import json,socket,subprocess,threading,time,re,os,shutil,traceback,urllib.request
import xml.etree.ElementTree as ET
PKG="com.kyzer.jeuxa2.debug"
def adb(*a): return subprocess.run(["adb",*a],capture_output=True,timeout=60).stdout
n=0
def shot(name):
    global n; n+=1; open(f"essai/{n:02d}-{name}.png","wb").write(adb("exec-out","screencap","-p")); print("capture",n,name,flush=True)
def nodes():
    for _ in range(6):
        adb("shell","rm","-f","/sdcard/u.xml"); adb("shell","uiautomator","dump","/sdcard/u.xml")
        try: return [x.attrib for x in ET.fromstring(adb("exec-out","cat","/sdcard/u.xml")).iter("node")]
        except ET.ParseError: time.sleep(.5)
    return []
def box(x): return list(map(int,re.findall(r"-?\d+",x["bounds"])))
def seek(t,exact=False):
    for x in nodes():
        for v in (x.get("text",""),x.get("content-desc","")):
            if v==t or (not exact and t in v): return x
def find(t,wait=20,exact=False):
    end=time.time()+wait
    while time.time()<end:
        x=seek(t,exact)
        if x: return box(x)
        time.sleep(.4)
    shot("INTROUVABLE"); print([x.get("text") or x.get("content-desc") for x in nodes() if x.get("text") or x.get("content-desc")]); raise AssertionError("introuvable : "+t)
def touch(b): adb("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(.7)
def tap(t,**k): touch(find(t,**k))
def field(label,text):
    tap(label); adb("shell","input","keyevent","KEYCODE_MOVE_END"); adb("shell","input","keyevent",*["67"]*40); adb("shell","input","text",text); time.sleep(.5)
    if b"mInputShown=true" in adb("shell","dumpsys","input_method"): adb("shell","input","keyevent","4")
    time.sleep(.8)
def start(): adb("shell","am","start","-n",PKG+"/com.kyzer.jeuxa2.MainActivity")
def rotate(r): adb("shell","settings","put","system","accelerometer_rotation","0"); adb("shell","settings","put","system","user_rotation",str(r)); time.sleep(2)
R=["as","2","3","4","5","6","7","8","9","10","valet","dame","roi"]; S=["pique","cœur","trèfle","carreau"]
INV={f"{R[c%13]} de {S[c//13]}":c for c in range(52)}
def hand(): 
    return sorted([(INV[x["content-desc"]],box(x)) for x in nodes() if x.get("content-desc") in INV and box(x)[1]>620],key=lambda q:q[1][0])
vue=[0]  # derniere fois ou la table de jeu a ete vue
def move():
    """Joue un coup si c'est mon tour ; renvoie l'etat vu a l'ecran."""
    q=time.time(); t={x.get("text","") for x in nodes()}
    if "Ranger" in t: vue[0]=q
    if "Main suivante" in t or "Revanche" in t: return "fin"
    if "Passer" in t: tap("Passer",exact=True); return "passe"
    if t&{"Pioche une carte","Pioche au talon"}: tap("Talon,"); return "pioche"
    if "Rejette une carte" in t:
        h=hand(); assert len(h)==11,(len(h),h); c,b=max(h,key=lambda q:-dead([z for z,_ in h if z!=q[0]])*100+min(q[0]%13+1,10))
        if dead([z for z,_ in h if z!=c])<=10:   # sans choisir de carte
            tap("Frapper",exact=True) if seek("Frapper",True) else tap("Gin !",exact=True); time.sleep(2); return "frappe"
        # la bande visible d'une carte est a gauche : les suivantes la recouvrent
        adb("shell","input","tap",str(b[0]+30),str((b[1]+b[3])//2)); time.sleep(.5)
        tap("Rejeter",exact=True); return "rejette"
    time.sleep(.4); return "attend"
def dead(h):
    import itertools
    ms=combis(h)
    best=[10**9]
    def w(i,l):
        best[0]=min(best[0],sum(min(c%13+1,10) for c in l))
        for j in range(i,len(ms)):
            if ms[j]<=l: w(j+1,l-ms[j])
    w(0,set(h)); return best[0]
def combis(h):
    import itertools
    ms=[set(q) for r in range(13) for k in (3,4) for q in itertools.combinations([c for c in h if c%13==r],k)]
    for c in h:
        run=[c]
        while run[-1]%13<12 and run[-1]+1 in h:
            run.append(run[-1]+1)
            if len(run)>=3: ms.append(set(run))
    return ms
def step(name,f):
    print("==",name,flush=True); f()

class LanBot:
    """Telephone voisin : repond aux invitations, puis rejoint la partie."""
    def __init__(s):
        s.srv=socket.create_server(("0.0.0.0",47801)); s.k=None; s.view=None; threading.Thread(target=s.loop,daemon=True).start()
    muet=False
    me=dict(v=1,id="voisin",name="Louise",avatar="koala")
    def loop(s):
        while True:
            c,_=s.srv.accept(); m=json.loads(c.makefile().readline()); print("voisin recoit",m.get("t"),flush=True)
            if m["t"]=="who": c.sendall((json.dumps(dict(s.me,t="me",port=47801))+"\n").encode()); c.close()
            elif m["t"]=="invite": s.game=m["port"]; time.sleep(6); c.sendall(b'{"t":"accept"}\n'); time.sleep(.3); c.close(); s.join()
    def join(s):
        adb("forward",f"tcp:{s.game}",f"tcp:{s.game}"); k=s.k=socket.create_connection(("127.0.0.1",s.game)); s.send(t="hello",**s.me)
        def ping():
            try:
                while s.k is k:
                    time.sleep(1)
                    if not s.muet: s.send(t="beat")
            except OSError: pass
        threading.Thread(target=s.read,args=(k,),daemon=True).start(); threading.Thread(target=ping,daemon=True).start()
    def send(s,**m): s.k.sendall((json.dumps(m)+"\n").encode())
    def read(s,k):
        try:
            for l in k.makefile():
                m=json.loads(l)
                if m["t"]!="state": continue
                v=s.view=m["view"]
                if v["turn"]!=1: continue
                time.sleep(.4); a=lambda t,c=-1: s.send(t="act",a={"t":t,"c":c})
                if v["phase"]=="OFFER": a("pass")
                elif v["phase"]=="DRAW": a("stock")
                elif v["phase"]=="DISCARD": a("discard",max((c for c in v["hand"] if c!=v["taken"]),key=lambda c:min(c%13+1,10)))
        except (OSError,ValueError): pass
    def cut(s): s.k.shutdown(2); s.k.close()

apkdir="app/build/outputs/apk/debug/"; apk=apkdir+[f for f in os.listdir(apkdir) if f.endswith(".apk")][0]
env=dict(os.environ,TEST_PASSWORD="essai",PORT="47310",DATA_DIR="/tmp/jeux")
srvlog=open("/tmp/srv.log","w"); srv=subprocess.Popen(["node","server/server.js"],env=env,stdout=srvlog,stderr=srvlog)
robot=subprocess.Popen(["node","essai/robot.js"],stdin=subprocess.PIPE,stdout=open("/tmp/robot.log","w"),stderr=subprocess.STDOUT,text=True)
def cmd(l): robot.stdin.write(l+"\n"); robot.stdin.flush()
lan=LanBot()

def profil():
    adb("shell","settings","put","secure","immersive_mode_confirmations","confirmed"); print(adb("install","-r",apk)); start(); find("Crée ton joueur",wait=60); shot("profil")
    field("Ton prénom","Mathieu"); tap("chat",exact=True); shot("profil-rempli"); tap("C'est parti"); find("Jouer en local"); shot("accueil-portrait")
    rotate(1); shot("accueil-paysage"); 
def echelle(v):
    for k in ("window_animation_scale","transition_animation_scale","animator_duration_scale"): adb("shell","settings","put","global",k,v)
class Film:
    """Filme en continu par morceaux, puis sort une planche d'images autour d'un instant."""
    def __init__(s): s.on=True; s.parts=[]; s.t=threading.Thread(target=s.run,daemon=True); s.t.start(); time.sleep(1.5)
    def run(s):
        while s.on:
            f=f"/sdcard/f{len(s.parts)}.mp4"; s.parts.append((time.time()+.4,f)); s.p=subprocess.Popen(["adb","shell","screenrecord","--size","1200x540","--bit-rate","6000000","--time-limit","170",f]); s.p.wait()
    def stop(s): s.on=False; adb("shell","pkill","-2","screenrecord"); s.t.join(10); time.sleep(1.5)
    def planche(s,name,t0,d,fps,cols):
        for n_,(a,f) in enumerate(s.parts):
            fin=s.parts[n_+1][0] if n_+1<len(s.parts) else 1e12
            if a<=t0<fin:
                adb("pull",f,"/tmp/f.mp4"); print("film",name,round(t0-a,1),flush=True)
                subprocess.run(["ffmpeg","-v","error","-y","-ss",str(max(0,t0-a)),"-t",str(d),"-i","/tmp/f.mp4","-vf",f"fps={fps},scale=600:-1,tile={cols}x{-(-int(d*fps)//cols)}:padding=4","-frames:v","1",f"essai/film-{name}.png"])
def dos(name,t0,d,film):
    """Compte, image par image, les dos de cartes rouges dans la bande de ma main : il ne doit jamais y en avoir quand on la range."""
    for n_,(a,f) in enumerate(film.parts):
        fin=film.parts[n_+1][0] if n_+1<len(film.parts) else 1e12
        if not a<=t0<fin: continue
        adb("pull",f,"/tmp/d.mp4"); W,H=600,270
        raw=subprocess.run(["ffmpeg","-v","error","-ss",str(max(0,t0-a)),"-t",str(d),"-i","/tmp/d.mp4","-vf",f"fps=15,scale={W}:{H}","-f","rawvideo","-pix_fmt","rgb24","-"],capture_output=True).stdout
        out=[]
        for k in range(len(raw)//(W*H*3)):
            im=raw[k*W*H*3:(k+1)*W*H*3]; c=0
            for y in range(196,264,2):
                for x in range(100,500,2):
                    p=(y*W+x)*3; R_,G,B_=im[p],im[p+1],im[p+2]
                    # le dos va de l'orange au bordeaux clair ; les enseignes sont d'un rouge plus sombre et plus pur
                    if R_>200 and 60<G<150 and 60<B_<130: c+=1
            out.append(c)
        print("dos",name,out,flush=True); return max(out or [0])
def cartes_repondent():
    """Selectionne une carte de ma main : le bouton Rejeter doit apparaitre."""
    fin=time.time()+60
    while time.time()<fin and not seek("Rejette une carte",True): move()
    h=hand(); b=h[4][1]; adb("shell","input","tap",str(b[0]+30),str((b[1]+b[3])//2)); time.sleep(.8)
    ok=bool(seek("Rejeter",True))
    if ok: tap("Rejeter",exact=True)
    return ok
def avant():
    """Version publiee 1.104 : reproduit la panne des cartes apres une reprise."""
    if not os.path.exists("/tmp/avant.apk"): return print("pas d'ancienne version")
    adb("shell","settings","put","secure","immersive_mode_confirmations","confirmed"); adb("install","-r","/tmp/avant.apk"); start(); find("Crée ton joueur",wait=60)
    field("Ton prénom","Mathieu"); tap("chat",exact=True); tap("C'est parti"); tap("Jouer en local"); tap("Il n'apparaît pas"); field("Adresse de l'autre téléphone","10.0.2.2"); tap("Chercher",exact=True); find("Louise")
    tap("Inviter",exact=True); find("Points morts",wait=30); time.sleep(1); print("AVANT, partie neuve, cartes actives :",cartes_repondent()); time.sleep(1)
    adb("shell","input","keyevent","4"); find("gardée sur"); tap("Quitter",exact=True); tap("Jouer en local"); tap("Reprendre",exact=True); find("Points morts"); time.sleep(1.5)
    print("AVANT, partie reprise, cartes actives :",cartes_repondent()); shot("avant-reprise")
    adb("uninstall",PKG); adb("shell","settings","put","system","user_rotation","0")
def solo():
    rotate(0); tap("Contre le bot"); find("Temps par tour"); tap("50",exact=True); tap("Sans limite"); shot("solo-portrait"); echelle("1"); film=Film(); t=time.time(); tap("Jouer",exact=True); time.sleep(9); film.stop(); film.planche("distribution",t+.5,8,3,4); shot("table")
    film=Film(); end=time.time()+500; r=0; fin=None; range_=0
    while time.time()<end:
        if not range_ and seek("Rejette une carte",True) and combis([c for c,_ in hand()]):
            range_=time.time(); tap("Ranger",exact=True); time.sleep(1.5); shot("contour")
        st=move()
        if st=="pioche" and r==0: r=1; time.sleep(1); shot("table-pioche")
        if st=="fin": fin=time.time(); break
    find("Main suivante",wait=5); time.sleep(1.5); film.stop(); shot("resultat"); film.planche("frappe",fin-19,19.5,2,5); film.planche("debut-frappe",vue[0]-.5,8,4,4); range_ and film.planche("ranger",range_-.2,3.5,6,4); tap("Main suivante"); find("Points morts"); time.sleep(1)
    tap("Menu",exact=True); tap("Reprendre",exact=True)
    echelle("1"); film=Film(); end=time.time()+150
    # tirer la carte de la defausse jusqu'a la main, entre la 3e et la 4e
    P=lambda x,y:(str(round(31+x*2.77)),str(round(y*2.77)))
    end=time.time()+90
    while time.time()<end and not seek("Pioche une carte",True): move()
    top=[INV[x["content-desc"]] for x in nodes() if x.get("content-desc") in INV and box(x)[1]<620][-1]
    adb("shell","input","swipe",*P(467,185),*P(330,300),"700"); time.sleep(1.5); h=[c for c,_ in hand()]
    assert len(h)==11 and top in h,(top,h); assert 1<=h.index(top)<=5,("mauvaise place",h.index(top)); print("tiree de la defausse, place",h.index(top)); shot("tiree")
    # viser a cote : un peu a gauche de la premiere carte, puis un peu au-dessus de la main
    b=hand()[0][1]; adb("shell","input","tap",str(b[0]-35),str(b[1]+120)); time.sleep(.8); assert hand()[0][1][1]<b[1]-20,"a cote : pas prise"; shot("a-cote"); adb("shell","input","tap",str(b[0]-35),str(b[1]+90)); time.sleep(.6)
    # deplacer la derniere carte tout a gauche
    der=hand()[-1][0]; time.sleep(1); td=time.time(); adb("shell","input","swipe",*P(680,320),*P(190,310),"900"); time.sleep(1.2); assert hand()[0][0]==der,"deplacement rate"; print("deplacement ok"); shot("deplacee")
    while time.time()<end:
        if seek("Rejette une carte",True):
            h=hand(); b=h[2][1]; time.sleep(1); tj=time.time(); adb("shell","input","swipe",str(b[0]+30),str(b[1]+90),str(b[0]+60),str(b[1]-300),"500"); time.sleep(1.2)
            assert len(hand())==10,"glisser rate"; print("glisser ok"); time.sleep(1.5); break
        move()
    else: raise AssertionError("jamais eu a rejeter")
    film.stop(); film.planche("deplacement",td-.5,3.5,8,4); film.planche("rejet",tj-.5,3,10,5); echelle("0")
    dos("deplacement",td-.5,3.5,film); dos("rejet",tj-.5,3,film)
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local"); tap("Contre le bot"); tap("60 s",exact=True); tap("Retour",exact=True)
def local():
    tap("Jouer en local"); find("Recherche"); shot("local"); tap("Il n'apparaît pas"); field("Adresse de l'autre téléphone","10.0.2.2"); tap("Chercher",exact=True); find("Louise"); shot("local-joueur")
    tap("Inviter",exact=True); find("Invitation envoyée"); shot("invitation-envoyee"); find("Points morts"); time.sleep(1); shot("table-local")
    for _ in range(8): move()
    lan.cut(); find("Connexion perdue"); shot("coupure"); lan.join(); time.sleep(2); assert not seek("Connexion perdue"); stock=lan.view["stock"]; mine=lan.view["hand"]
    adb("shell","input","keyevent","4"); find("gardée sur"); tap("Quitter",exact=True); tap("Jouer en local"); find("Reprendre"); shot("local-reprise")
    tap("Reprendre",exact=True); find("Points morts"); time.sleep(1.5); assert abs(lan.view["stock"]-stock)<=1,(stock,lan.view["stock"]); print("reprise ok",stock,lan.view["stock"])
    assert cartes_repondent(),"cartes inertes apres la reprise"; print("cartes actives apres la reprise")
    # l'autre telephone se tait sans fermer la liaison : le chrono doit s'arreter, puis repartir
    find("Points morts"); lan.muet=True; q=time.time(); find("Connexion perdue",wait=12); print("silence vu en",round(time.time()-q,1),"s"); a=chrono(); time.sleep(3); b=chrono(); shot("silence"); assert a==b,("le chrono tourne",a,b)
    lan.muet=False; time.sleep(3); assert not seek("Connexion perdue"),"pas revenue"; print("chrono arrete pendant le silence",a,"puis",chrono())
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
def chrono():
    x=seek("Temps restant"); return x and x["content-desc"]
def fins():
    """Fins de manche preparees : cartes ajoutees chez l'autre, puis gin avec son bonus."""
    P_="files/partie_en_cours.json"
    lire=lambda: json.loads(subprocess.run(["adb","shell","run-as",PKG,"cat",P_],capture_output=True).stdout)
    base=lire(); echelle("1")
    for nom,h0,h1,bouton in (("ajout",[18,19,20,12,25,38,48,49,50,1,11],[17,16,21,3,28,6,34,43,40,8],"Frapper"),("gin",[0,1,2,3,19,32,45,25,38,51,40],[5,8,10,14,17,22,28,30,41,47],"Gin !")):
        e=json.loads(json.dumps(base)); s=e["state"]; reste=[c for c in range(52) if c not in h0+h1]
        s.update(hands=[h0,h1],stock=reste[:20],discard=reste[20:],scores=[0,0],turn=0,phase="DISCARD",taken=-1,drawn=-1,ready=[],target=200,event={"t":"stock","who":0,"c":-1}); s.pop("result",None)
        subprocess.run(["adb","shell","run-as",PKG,"sh","-c","'cat > "+P_+"'"],input=json.dumps(e).encode()); assert lire()["state"]["hands"][0]==h0
        tap("Jouer en local"); tap("Reprendre",exact=True); find(bouton,exact=True); time.sleep(1); b=find(bouton,exact=True); film=Film(); q=time.time(); touch(b); find("Main suivante",wait=60); time.sleep(1); film.stop(); shot("fin-"+nom)
        film.planche("fin-"+nom+"-1",q,12,3,6); film.planche("fin-"+nom+"-2",q+12,12,3,6); film.planche("fin-"+nom+"-3",q+24,8,3,6)
        adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
    echelle("0")
def enligne():
    tap("Jouer en ligne"); find("Mot de passe"); field("Mot de passe","faux"); shot("serveur"); tap("Se connecter"); find("incorrect"); shot("refus")
    tap("Réglages du serveur"); field("Mot de passe","essai"); tap("Se connecter"); find("Camille"); shot("en-ligne")
    tap("Inviter",exact=True); find("Points morts",wait=30); time.sleep(1); shot("table-en-ligne")
    for _ in range(8): move()
    cmd("coupe"); find("Connexion perdue"); cmd("revient"); time.sleep(2.5); assert not seek("Connexion perdue"),"pas revenue"
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local"); cmd("oublie")
def invite():
    moi=[k for k in json.load(open("/tmp/jeux/joueurs.json")) if k!="robot-en-ligne"][0]
    cmd("invite "+moi); find("t'invite"); shot("invitation-recue"); tap("Jouer",exact=True); find("Points morts"); time.sleep(1.5); shot("table-invite"); find("67 points"); film=Film(); echelle("1"); time.sleep(4); film.stop(); echelle("0")
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
def maj():
    os.makedirs("server/app",exist_ok=True); shutil.copy(apk,"server/app/jeux-a2.apk"); import hashlib
    json.dump(dict(versionCode=999,versionName="1.999",sha256=hashlib.sha256(open(apk,"rb").read()).hexdigest()),open("server/app/version.json","w"))
    adb("shell","am","force-stop",PKG); start(); find("Mise à jour obligatoire",wait=40); shot("maj"); tap("Télécharger"); find("Prête à installer",wait=60); shot("maj-prete"); tap("Installer",exact=True); time.sleep(3); shot("maj-android")
ko=0
for nom,f in list(globals().items()):
    if nom not in ("avant","profil","solo","local","fins","enligne","invite","maj"): continue
    try: step(nom,f)
    except Exception: ko+=1; traceback.print_exc(); shot("ECHEC-"+nom); adb("shell","am","force-stop",PKG); start(); time.sleep(4)
print("ECHECS :",ko); print("--- serveur\n"+open("/tmp/srv.log").read()[-1500:]); print("--- robot\n"+open("/tmp/robot.log").read()[-1500:])
srv.kill(); robot.kill()
