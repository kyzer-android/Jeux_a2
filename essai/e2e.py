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
tap("Jouer contre le bot"); find("Points morts"); shot("bot-debut")
R0=time.time(); hands=0; quoi=0
while hands<2 and time.time()-R0<240:
    t=[x.get("text","") for x in nodes()]
    if "Main suivante" in t or "Revanche" in t: hands+=1; shot("bot-resultat"); tap("Main suivante" if "Main suivante" in t else "Revanche"); continue
    if "Passer" in t: tap("Passer",exact=True)
    elif "Talon" in t: tap("Talon",exact=True)
    elif "Rejeter" in t:
        c=[box(x["bounds"]) for x in nodes() if " de " in x.get("content-desc","") and box(x["bounds"])[1]>1100][-1]
        if hands==0 and quoi==0: quoi=1; shot("bot-rejet")
        adb("shell","input","tap",str((c[0]+c[2])//2),str((c[1]+c[3])//2)); time.sleep(.4)
        tap("Rejeter",exact=True)
    else: time.sleep(.4)
assert hands>=1,"aucune main finie"
adb("shell","input","keyevent","4"); find("n'est pas gardée"); shot("bot-quitter"); tap("Quitter",exact=True)
find("Choisis un jeu"); shot("bot-accueil")
print("TOUT EST BON, mains:",hands)
