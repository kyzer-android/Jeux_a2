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
def move():
    """Joue un coup si c'est mon tour ; renvoie l'etat vu a l'ecran."""
    t={x.get("text","") for x in nodes()}
    if "Main suivante" in t or "Revanche" in t: return "fin"
    if "Passer" in t: tap("Passer",exact=True); return "passe"
    if t&{"Pioche une carte","Pioche au talon"}: tap("Talon,"); return "pioche"
    if "Rejette une carte" in t:
        h=hand(); assert len(h)==11,(len(h),h); c,b=max(h,key=lambda q:-dead([z for z,_ in h if z!=q[0]])*100+min(q[0]%13+1,10))
        # la bande visible d'une carte est a gauche : les suivantes la recouvrent
        adb("shell","input","tap",str(b[0]+30),str((b[1]+b[3])//2)); time.sleep(.5)
        if dead([z for z,_ in h if z!=c])<=10:
            tap("Frapper à") if dead([z for z,_ in h if z!=c]) else tap("Gin !",exact=True)
            time.sleep(2); return "frappe"
        tap("Rejeter",exact=True); return "rejette"
    time.sleep(.4); return "attend"
def dead(h):
    import itertools
    ms=[set(q) for r in range(13) for k in (3,4) for q in itertools.combinations([c for c in h if c%13==r],k)]
    for c in h:
        run=[c]
        while run[-1]%13<12 and run[-1]+1 in h:
            run.append(run[-1]+1)
            if len(run)>=3: ms.append(set(run))
    best=[10**9]
    def w(i,l):
        best[0]=min(best[0],sum(min(c%13+1,10) for c in l))
        for j in range(i,len(ms)):
            if ms[j]<=l: w(j+1,l-ms[j])
    w(0,set(h)); return best[0]
def step(name,f):
    print("==",name,flush=True); f()

class LanBot:
    """Telephone voisin : repond aux invitations, puis rejoint la partie."""
    def __init__(s):
        s.srv=socket.create_server(("0.0.0.0",47801)); s.k=None; s.view=None; threading.Thread(target=s.loop,daemon=True).start()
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
                while s.k is k: time.sleep(3); s.send(t="ping")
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
def solo():
    rotate(0); tap("Contre le bot"); find("Temps par tour"); shot("solo-portrait"); tap("Sans limite"); tap("Jouer",exact=True); find("Points morts"); time.sleep(1.5); shot("table-sans-chrono")
    end=time.time()+420; r=0
    while time.time()<end:
        s=move()
        if s=="pioche" and r==0: r=1; time.sleep(1); shot("table-pioche"); h=hand(); adb("shell","input","tap",str(h[-1][1][0]+30),str(h[-1][1][1]+90)); time.sleep(.6); shot("table-choisie"); adb("shell","input","tap",str(h[-1][1][0]+30),str(h[-1][1][1]+90)); time.sleep(.4)
        if s=="fin": break
    find("Main suivante",wait=5); shot("resultat"); tap("Main suivante"); find("Points morts"); time.sleep(1)
    tap("Menu",exact=True); shot("menu"); tap("Reprendre",exact=True)
    # glisser une carte vers le tapis pour la rejeter
    end=time.time()+60
    while time.time()<end:
        if seek("Rejette une carte",True):
            h=hand(); b=h[2][1]; adb("shell","input","swipe",str(b[0]+30),str(b[1]+90),str(b[0]+60),str(b[1]-300),"500"); time.sleep(1.2)
            assert len(hand())==10,"glisser rate"; print("glisser ok"); break
        move()
    else: raise AssertionError("jamais eu a rejeter")
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
def local():
    tap("Jouer en local"); find("Recherche"); shot("local"); tap("Il n'apparaît pas"); field("Adresse de l'autre téléphone","10.0.2.2"); tap("Chercher",exact=True); find("Louise"); shot("local-joueur")
    tap("Inviter",exact=True); find("Invitation envoyée"); shot("invitation-envoyee"); find("Points morts"); time.sleep(1); shot("table-local")
    for _ in range(8): move()
    lan.cut(); find("Connexion perdue"); shot("coupure"); lan.join(); time.sleep(2); assert not seek("Connexion perdue"); stock=lan.view["stock"]; mine=lan.view["hand"]
    adb("shell","input","keyevent","4"); find("gardée sur"); tap("Quitter",exact=True); tap("Jouer en local"); find("Reprendre"); shot("local-reprise")
    tap("Reprendre",exact=True); find("Points morts"); time.sleep(1.5); assert abs(lan.view["stock"]-stock)<=1,(stock,lan.view["stock"]); print("reprise ok",stock,lan.view["stock"])
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
def enligne():
    tap("Jouer en ligne"); find("Mot de passe"); field("Mot de passe","faux"); shot("serveur"); tap("Se connecter"); find("incorrect"); shot("refus")
    tap("Réglages du serveur"); field("Mot de passe","essai"); tap("Se connecter"); find("Camille"); shot("en-ligne")
    tap("Inviter",exact=True); find("Points morts",wait=30); time.sleep(1); shot("table-en-ligne")
    for _ in range(8): move()
    cmd("coupe"); find("Connexion perdue"); cmd("revient"); time.sleep(2.5); assert not seek("Connexion perdue"),"pas revenue"
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local"); cmd("oublie")
def invite():
    moi=[k for k in json.load(open("/tmp/jeux/joueurs.json")) if k!="robot-en-ligne"][0]
    cmd("invite "+moi); find("t'invite"); shot("invitation-recue"); tap("Jouer",exact=True); find("Points morts"); time.sleep(1.5); shot("table-invite"); find("67 pts")
    adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")
def maj():
    os.makedirs("server/app",exist_ok=True); shutil.copy(apk,"server/app/jeux-a2.apk"); import hashlib
    json.dump(dict(versionCode=999,versionName="1.999",sha256=hashlib.sha256(open(apk,"rb").read()).hexdigest()),open("server/app/version.json","w"))
    adb("shell","am","force-stop",PKG); start(); find("Mise à jour obligatoire",wait=40); shot("maj"); tap("Télécharger"); find("Prête à installer",wait=60); shot("maj-prete"); tap("Installer",exact=True); time.sleep(3); shot("maj-android")
ko=0
for nom,f in list(globals().items()):
    if nom not in ("profil","solo","local","enligne","invite","maj"): continue
    try: step(nom,f)
    except Exception: ko+=1; traceback.print_exc(); shot("ECHEC-"+nom); adb("shell","am","force-stop",PKG); start(); time.sleep(4)
print("ECHECS :",ko); print("--- serveur\n"+open("/tmp/srv.log").read()[-1500:]); print("--- robot\n"+open("/tmp/robot.log").read()[-1500:])
srv.kill(); robot.kill()
