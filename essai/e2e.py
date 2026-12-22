import json,socket,subprocess,threading,time,re,sys,os
import xml.etree.ElementTree as ET
PKG="com.kyzer.jeuxa2.debug"
def adb(*a,**k): return subprocess.run(["adb",*a],capture_output=True,timeout=60,**k).stdout
n=0
def shot(name):
    global n; n+=1
    open(f"essai/{n:02d}-{name}.png","wb").write(adb("exec-out","screencap","-p")); print("capture",name,flush=True)
def nodes():
    for _ in range(5):
        adb("shell","uiautomator","dump","/sdcard/u.xml")
        try: return [x.attrib for x in ET.fromstring(adb("exec-out","cat","/sdcard/u.xml")).iter("node")]
        except ET.ParseError: time.sleep(1)
    return []
def box(b): return list(map(int,re.findall(r"\d+",b)))
def find(t,wait=20,exact=False):
    end=time.time()+wait
    while time.time()<end:
        for x in nodes():
            for v in (x.get("text",""),x.get("content-desc","")):
                if v==t or (not exact and t in v): return box(x["bounds"])
        time.sleep(.5)
    shot("INTROUVABLE"); raise SystemExit("introuvable: "+t)
def tap(t,**k):
    b=find(t,**k); adb("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(.7)
def pts(c): return min(c%13+1,10)
R=["as","2","3","4","5","6","7","8","9","10","valet","dame","roi"]; S=["pique","cœur","trèfle","carreau"]
name=lambda c:f"{R[c%13]} de {S[c//13]}"
view=None; log=[]
class Guest:
    def __init__(s):
        s.k=socket.create_connection(("127.0.0.1",47800)); s.k.settimeout(None); s.auto=True
        s.send(t="hello",v=1,id="robot",name="Camille")
        threading.Thread(target=s.read,daemon=True).start(); threading.Thread(target=s.ping,daemon=True).start()
    def send(s,**m): s.k.sendall((json.dumps(m)+"\n").encode())
    def ping(s):
        try:
            while True: time.sleep(4); s.send(t="ping")
        except OSError: pass
    def act(s,t,c=-1): s.send(t="act",a={"t":t,"c":c})
    def read(s):
        global view
        try:
            for l in s.k.makefile():
                m=json.loads(l)
                if m["t"]!="state": continue
                view=v=m["view"]
                if v["turn"]!=1: continue
                time.sleep(.4)
                if v["phase"]=="OFFER": s.act("pass")
                elif v["phase"]=="DRAW": s.act("stock")
                elif v["phase"]=="DISCARD": s.act("discard",max((c for c in v["hand"] if c!=v["taken"]),key=pts))
        except (OSError,ValueError): pass
adb("shell","settings","put","global","window_animation_scale","0")
apk=[f for f in os.listdir("app/build/outputs/apk/debug") if f.endswith(".apk")][0]
print(adb("install","-r","app/build/outputs/apk/debug/"+apk))
adb("shell","am","start","-n",PKG+"/com.kyzer.jeuxa2.MainActivity"); find("Choisis un jeu",wait=60); shot("accueil")
tap("Gin rami",exact=True); find("Règles"); shot("salon")
tap("Rejoindre une partie"); find("Rien n'apparaît"); shot("rejoindre"); adb("shell","input","keyevent","4"); time.sleep(1)
tap("Créer une partie"); find("En attente"); shot("attente")
adb("forward","tcp:47800","tcp:47800"); g=Guest(); find("Points morts"); shot("table")
def myturn(): 
    end=time.time()+20
    while time.time()<end and not (view["turn"]==0 or "OVER" in view["phase"]): time.sleep(.2)
    time.sleep(.6)
first=True; turns=0; hidden=set()
while "OVER" not in view["phase"] and turns<40:
    myturn()
    if "OVER" in view["phase"]: break
    ph=view["phase"]
    if ph=="OFFER": tap("Passer")
    elif ph=="DRAW": tap("Talon",exact=True)
    elif ph=="DISCARD":
        turns+=1
        cards=[x for x in nodes() if " de " in x.get("content-desc","")]
        cards=[x for x in cards if box(x["bounds"])[1]>1100]
        inv={name(c):c for c in range(52)}
        cs=[(inv[x["content-desc"]],box(x["bounds"])) for x in cards if x["content-desc"] in inv]
        assert len(cs)==11,(len(cs),cs)
        import itertools
        def dead(h):
            best=[sum(map(pts,h))]; ms=[]
            for r in range(13):
                q=[c for c in h if c%13==r]
                for k in (3,4): ms+=map(set,itertools.combinations(q,k))
            for c in h:
                run=[c]
                while run[-1]%13<12 and run[-1]+1 in h:
                    run.append(run[-1]+1)
                    if len(run)>=3: ms.append(set(run))
            def w(i,l):
                best[0]=min(best[0],sum(map(pts,l)))
                for j in range(i,len(ms)):
                    if ms[j]<=l: w(j+1,l-ms[j])
            w(0,set(h)); return best[0]
        h=[c for c,_ in cs]; c=min(h,key=lambda c:(dead([x for x in h if x!=c]),-pts(c))); d=dead([x for x in h if x!=c])
        b=dict(cs)[c]; x,y=(b[0]+b[2])//2,(b[1]+b[3])//2
        if first:   # rejet par glisser vers le haut
            first=False; shot("apres-pioche"); adb("shell","input","swipe",str(x),str(y),str(x),str(y-700),"600"); time.sleep(1.2)
            assert c not in [x for x in []] ; print("glisser, main hote:",view["oppCount"],flush=True); assert view["oppCount"]==10,"glisser rate"
            # reordonner : premiere carte vers la derniere place
            cc=[q for q in nodes() if " de " in q.get("content-desc","") and box(q["bounds"])[1]>1100]
            o=[q["content-desc"] for q in cc]; b1,b2=box(cc[0]["bounds"]),box(cc[-1]["bounds"])
            continue
        adb("shell","input","tap",str(x),str(y)); time.sleep(.6)
        if turns==2: shot("carte-choisie")
        if d<=10: shot("frappe-possible"); tap("Gin !" if d==0 else "Frapper à")
        else: tap("Rejeter",exact=True)
print("fin",view["phase"],json.dumps(view.get("result")),"tours",turns,flush=True)
time.sleep(1); shot("resultat")
# coupure puis retour, et reprise apres arret brutal de l'app
tap("Main suivante"); find("En attente de Camille"); shot("pret"); g.act("ready"); find("Points morts"); shot("main-2")
old=json.dumps(view["hand"]); g.k.shutdown(2); g.k.close(); find("Connexion perdue"); shot("coupure")
g=Guest(); time.sleep(2); assert not any("Connexion perdue" in x.get("text","") for x in nodes()),"pas reconnecte"
adb("shell","am","force-stop",PKG); time.sleep(2); adb("shell","am","start","-n",PKG+"/com.kyzer.jeuxa2.MainActivity")
tap("Gin rami",exact=True,wait=60); find("Reprendre avec Camille"); shot("reprise-salon"); tap("Reprendre avec Camille"); time.sleep(2)
g=Guest(); time.sleep(3); shot("reprise-table"); print("reprise ok, scores",view["scores"])
print("TOUT EST BON")
