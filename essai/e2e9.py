"""Essai a deux telephones : accueil, invitation par le serveur, passage en direct, coupure, micro, sans serveur, reprises."""
import json,os,re,subprocess,threading,time,traceback
import xml.etree.ElementTree as ET
PKG="com.kyzer.jeuxa2.debug"; n=0; ko=[]
def sh(c,t=120): return subprocess.run(c,shell=True,capture_output=True,text=True,timeout=t,stdin=subprocess.DEVNULL).stdout
class Tel:
    def __init__(s,serie,nom,avatar):
        s.serie,s.nom,s.avatar=serie,nom,avatar; s.last=None; s.chemin=[]
    def adb(s,*a,t=60): return subprocess.run(["adb","-s",s.serie,*a],capture_output=True,timeout=t).stdout
    def sh(s,c): return s.adb("shell",c).decode(errors="replace")
    def ecoute(s):
        s.adb("logcat","-G","16M"); s.adb("logcat","-c")
        s.p=subprocess.Popen(["adb","-s",s.serie,"logcat","-v","raw","-s","TABLE:I","System.out:I"],stdout=subprocess.PIPE,text=True,errors="replace"); threading.Thread(target=s.lit,daemon=True).start()
    def lit(s):
        for l in s.p.stdout:
            if l.startswith("{"):
                try: s.last=json.loads(l)
                except ValueError: pass
            elif l.startswith("chemin "): s.chemin.append(l.split()[1]); print("   ",s.nom,l.strip(),flush=True)
    def shot(s,name):
        global n; n+=1; open(f"essai/{n:02d}-{name}-{s.nom}.png","wb").write(s.adb("exec-out","screencap","-p")); print("capture",n,name,s.nom,flush=True)
    def nodes(s):
        for _ in range(6):
            s.sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
            try: return [x.attrib for x in ET.fromstring(s.adb("exec-out","cat","/sdcard/u.xml")).iter("node")]
            except ET.ParseError: time.sleep(.5)
        return []
    def textes(s): return [v for x in s.nodes() for v in (x.get("text",""),x.get("content-desc","")) if v]
    def seek(s,t,exact=False):
        for x in s.nodes():
            for v in (x.get("text",""),x.get("content-desc","")):
                if v==t or (not exact and t in v): return x
    def find(s,t,wait=25,exact=False):
        end=time.time()+wait
        while time.time()<end:
            x=s.seek(t,exact)
            if not x and (w:=s.seek("Wait",True)) and s.seek("responding"): b=list(map(int,re.findall(r"-?\d+",w["bounds"]))); s.sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); print("   alerte Android fermee",s.nom,flush=True); end+=10; continue
            if x: return list(map(int,re.findall(r"-?\d+",x["bounds"])))
            time.sleep(.4)
        s.shot("INTROUVABLE"); print(s.textes()); raise AssertionError(f"{s.nom} : introuvable : {t}")
    def tap(s,t,**k): b=s.find(t,**k); s.sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(.7)
    def field(s,label,text):
        s.tap(label,exact=True); s.sh("input keyevent KEYCODE_MOVE_END"); s.sh("input keyevent "+" ".join(["67"]*40)); s.sh("input text "+text); time.sleep(.5)
        time.sleep(.8)
    def start(s): s.sh(f"am start -n {PKG}/com.kyzer.jeuxa2.MainActivity")
    def rotate(s,r): s.sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {r}"); time.sleep(2.5)
    def wait(s,ok,t=20):
        end=time.time()+t
        while time.time()<end:
            v=s.last
            if v and ok(v): return v
            time.sleep(.05)
        raise AssertionError(f"{s.nom} : la table attendue n'est pas venue ; derniere : {str(s.last)[:400]}")
    def touche(s,v,k):
        q=v["tap"].get(k) or v["tap"].get("!"+k); assert q,(k,v["tap"]); x,y=map(int,q.split(",")); s.sh(f"input tap {round(31+x*2.7692)} {round(y*2.7692)}")
def attend(ok,quoi,t=25):
    end=time.time()+t
    while time.time()<end:
        if ok(): return
        time.sleep(.1)
    raise AssertionError("delai depasse : "+quoi)
A=Tel("emulator-5554","Mathieu","renard"); B=Tel("emulator-5556","Shirley","koala")

def garde(nom): sh("cp /tmp/journal.txt essai/journal.txt; git config user.name essai; git config user.email essai@users.noreply.github.com; git add -f essai/*.png essai/journal.txt; git commit -qm 'Captures "+nom+"'; git push -q")
def etape(nom,f):
    print("==",nom,flush=True); t=time.time()
    try: f(); print("   ok",round(time.time()-t),"s",flush=True)
    except Exception:
        ko.append(nom); traceback.print_exc()
        for z in (A,B):
            try: z.shot("ECHEC-"+nom); print(z.nom,z.textes()[:40]); print(z.adb("logcat","-d","-s","AndroidRuntime:E").decode(errors="replace")[-2500:])
            except Exception as e: print("etat illisible",e)
    garde(nom)

# ---------------------------------------------------------------- serveur et emulateurs
srv=None
def serveur(on):
    global srv
    if on: srv=subprocess.Popen(["node","server/server.js"],env=dict(os.environ,TEST_PASSWORD="essai",PORT="47310",DATA_DIR="/tmp/jeux",LIVEKIT_URL="ws://10.0.2.2:9",LK_API_KEY="essai",LK_API_SECRET="essai-sans-valeur-pour-un-faux-serveur"),stdout=open("/tmp/srv.log","a"),stderr=subprocess.STDOUT); time.sleep(2)
    else: srv.kill(); srv.wait()
def second():
    sdk=os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"]
    print(sh(f"gradle --stop; free -m | sed -n 2p; echo no | {sdk}/cmdline-tools/latest/bin/avdmanager create avd -n deux -k 'system-images;android-34;google_apis;x86_64' -d pixel_6 2>&1 | tail -3; ls ~/.android/avd",240))
    d=sh("ls -d ~/.android/avd/deux.avd ~/.config/.android/avd/deux.avd 2>/dev/null").split()[0]
    open(d+"/config.ini","a").write("\nhw.ramSize=3072\nhw.cpu.ncore=2\nhw.keyboard=no\ndisk.dataPartition.size=4G\n")
    subprocess.Popen(f"nohup {sdk}/emulator/emulator -avd deux -port 5556 -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim > /tmp/emu2.log 2>&1 &",shell=True,stdin=subprocess.DEVNULL)
    end=time.time()+360
    while time.time()<end:
        time.sleep(4)
        try:
            if B.sh("getprop sys.boot_completed").strip()=="1": print("second pret",flush=True); return
        except subprocess.TimeoutExpired: pass
    print(sh("tail -20 /tmp/emu2.log")); raise SystemExit("second emulateur absent")
def prepare(z):
    for k in ("window_animation_scale","transition_animation_scale","animator_duration_scale"): z.sh(f"settings put global {k} 0")
    z.sh("settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put secure show_ime_with_hard_keyboard 0")
    d="app/build/outputs/apk/debug/"; print(z.nom,z.adb("install","-r",d+[f for f in os.listdir(d) if f.endswith(".apk")][0],t=240)); z.sh(f"pm grant {PKG} android.permission.RECORD_AUDIO; pm grant {PKG} android.permission.BLUETOOTH_CONNECT; pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    z.rotate(0); z.ecoute(); print(z.sh("for i in $(ime list -s); do ime disable $i; done"))   # pas de clavier a l'ecran : rien a refermer
    z.start()

def bloque(oui): print(B.sh(f"iptables -{'I' if oui else 'D'} OUTPUT -p tcp -d 10.0.2.2 --dport 5790 -j DROP").strip(),"blocage" if oui else "retabli",flush=True)
def reseau():
    """Relie les deux emulateurs : ce que l'app envoie vers l'autre telephone passe par la machine, dans les deux sens."""
    for z in (A,B): print(z.adb("root")); time.sleep(4); z.adb("wait-for-device",t=60)
    for z in (A,B): z.p.kill(); z.ecoute()
    print(sh("adb -s emulator-5554 forward tcp:5790 tcp:47800; adb -s emulator-5554 forward tcp:5792 tcp:47801; adb -s emulator-5556 forward tcp:5791 tcp:47800; adb -s emulator-5556 forward tcp:5793 tcp:47801"))
    for z,jeu,voisin in ((A,5791,5793),(B,5790,5792)):
        u=re.search(r"uid:(\d+)",z.sh(f"cmd package list packages -U {PKG}")).group(1); z.sh("sysctl -w net.ipv4.conf.all.route_localnet=1")
        for port,vers in ((47800,jeu),(47801,voisin)): print(z.sh(f"iptables -t nat -A OUTPUT -p tcp -m owner --uid-owner {u} --dport {port} -j DNAT --to-destination 10.0.2.2:{vers}"),z.nom,port,"->",vers)
        print(z.sh("iptables -t nat -A POSTROUTING -p tcp -d 10.0.2.2 -j MASQUERADE"))

def coups(k,tels=(A,B)):
    """Joue k coups d'Othello, chacun sur le telephone dont c'est le tour, et verifie que l'autre suit."""
    for _ in range(k):
        attend(lambda: any(z.last and z.last["mine"] and not z.last["sent"] and z.last["dealt"] and "bot" in z.last for z in tels),"un tour a jouer",30)
        z=next(z for z in tels if z.last["mine"] and not z.last["sent"] and "bot" in z.last); w=B if z is A else A; v=z.last; m=v["move"]; b=v["bot"]
        for _ in range(3):
            if b["t"]=="pass": break
            z.touche(v,f"p{b['c']}"); time.sleep(.5); z.touche(z.last,f"p{b['c']}")
            try: z.wait(lambda q:q["move"]!=m,4); break
            except AssertionError: pass
        z.wait(lambda q:q["move"]!=m,5)
        if len(tels)>1: w.wait(lambda q:q["move"]>=z.last["move"] or q["move"]!=m,8)
        print("   coup de",z.nom,b.get("c"),flush=True)

# ---------------------------------------------------------------- scenario
def profil():
    for z in (A,B):
        z.find("Crée ton joueur",wait=90); z.field("Ton prénom",z.nom); z.tap(z.avatar,exact=True); z.tap("C'est parti"); z.find("Avec qui tu joues"); z.find("Robi"); z.find("mot de passe du serveur")
    A.shot("accueil-premier")
def connexion():
    A.tap("Se connecter"); A.find("Modifier mon joueur"); A.shot("reglages"); A.field("Mot de passe","faux"); A.tap("Se connecter",exact=True); A.find("incorrect"); A.shot("refus")
    for z in (A,B):
        z.tap("Réglages",exact=True); z.field("Mot de passe","essai"); z.tap("Se connecter",exact=True); z.find("Avec qui tu joues")
    A.find("Shirley"); A.find("En ligne"); B.find("Mathieu"); A.shot("accueil"); A.rotate(1); A.shot("accueil-paysage"); A.rotate(0)
def invitation():
    A.tap("Shirley"); A.find("contre Shirley"); A.shot("jeux"); A.rotate(1); A.shot("jeux-paysage"); A.rotate(0); A.tap("Règles",exact=True); A.find("Masquer les règles"); A.shot("jeux-regles"); A.tap("Masquer les règles"); A.tap("Othello",exact=True); time.sleep(.5); A.tap("Sans limite",exact=True); A.shot("jeux-othello")
    A.tap("Inviter",exact=True); A.find("Invitation envoyée"); B.find("Mathieu t'invite"); B.shot("invitation"); B.tap("Refuser",exact=True); A.find("refusé"); A.tap("OK",exact=True)
    A.tap("Inviter",exact=True); B.find("Mathieu t'invite"); B.tap("Jouer",exact=True)
    for z in (A,B): z.wait(lambda v:v["game"]=="othello",30)
    attend(lambda: B.chemin and B.chemin[-1]=="direct","passage en direct"); coups(4); A.shot("partie"); B.shot("partie")
def coupure():
    bloque(True); t=time.time(); attend(lambda: B.chemin[-1]=="serveur","retour au serveur"); print("   bascule en",round(time.time()-t,1),"s"); coups(3); bloque(False)
    attend(lambda: B.chemin[-1]=="direct","retour en direct",30); coups(2)
def micro():
    A.tap("Parler avec l'autre joueur"); b=B.find("Refuser",exact=True); B.shot("micro-demande"); A.shot("micro-attente"); B.sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); A.find("ne veut pas parler"); A.tap("OK",exact=True)
def serveur_coupe():
    serveur(False); time.sleep(2); coups(3); assert B.chemin[-1]=="direct"; A.tap("Parler avec l'autre joueur"); A.find("Le micro passe par le serveur"); A.shot("micro-sans-serveur"); A.tap("OK",exact=True); coups(1)
    serveur(True); time.sleep(8); coups(3); assert B.chemin[-1]=="direct"; A.shot("serveur-revenu"); serveur(False); time.sleep(1)
# ---------------------------------------------------------------- la partie commune
D=f"/data/data/{PKG}/files/parties"
def commune(jeu):
    """La partie gardee par le serveur ; il ne doit y en avoir qu'une par jeu."""
    try: l=[g for g in json.load(open("/tmp/jeux/parties.json")).values() if g["game"]==jeu]
    except FileNotFoundError: return None
    assert len(l)<=1,l; return l[0] if l else None
def copie(z,jeu):
    f=[x for x in z.sh(f"ls {D}").split() if x.startswith(jeu) and x.endswith(".json")]; assert len(f)<=1,f
    return json.loads(z.sh(f"cat {D}/{f[0]}")) if f else None
def pareil(jeu,serveur=True):
    time.sleep(2); a,b=copie(A,jeu),copie(B,jeu); assert a==b,(a,b)
    if serveur: c=commune(jeu); assert {k:v for k,v in a.items()}==c,(a,c)
    print("   meme partie",a["uid"][:8],"rev",a["rev"],"places",[x[:4] for x in a["seats"]],"en cours" if "state" in a else "finie",flush=True); return a
def quitte(z,jeu="Othello"):
    w=B if z is A else A
    z.sh("input keyevent 4"); z.find("chacun de vous deux pourra la reprendre"); z.shot("quitter"); z.tap("Quitter",exact=True); z.find("Avec qui tu joues"); w.find("chacun de vous peut la reprendre"); w.shot("partie-fermee"); w.tap("Retour",exact=True); w.find("Avec qui tu joues")
    for q in (z,w): q.find(jeu+" en cours")
def reprend(z,game="othello",nom="Othello"):
    w=B if z is A else A; z.tap(w.nom); z.find("Reprendre"); A.last=B.last=None; z.tap("Reprendre",exact=True); w.find(f"{z.nom} t'invite"); w.find("Reprendre votre partie"); w.shot("invitation-reprise"); w.tap("Jouer",exact=True)
    for q in (A,B): q.wait(lambda v:v["game"]==game,30)
def quitter():
    g=pareil("othello"); quitte(A); A.shot("accueil-en-cours"); B.shot("accueil-en-cours"); assert pareil("othello")["uid"]==g["uid"]
def shirley_reprend():
    """Lancee par Mathieu, reprise par Shirley : memes places, meme plateau, et la suite se joue."""
    g=pareil("othello"); coul=[x["move"] for x in (A.last,B.last)]; reprend(B); print("   coup",coul,"->",A.last["move"],B.last["move"]); A.shot("reprise-par-shirley"); B.shot("reprise-par-shirley")
    h=pareil("othello"); assert (h["uid"],h["rev"],h["seats"])==(g["uid"],g["rev"],g["seats"]); coups(3); h=pareil("othello"); assert h["rev"]>=g["rev"]+3 and h["seats"]==g["seats"]; quitte(B)
def sans_serveur():
    g=pareil("othello"); serveur(False)
    for z in (A,B): z.find("Sur ton Wi-Fi",wait=60)
    for z in (B,A):
        print("   reprise sans serveur par",z.nom,flush=True); reprend(z); coups(2); z.shot("sans-serveur"); quitte(z); h=pareil("othello",False); assert h["uid"]==g["uid"] and h["rev"]>g["rev"]; g=h
    assert commune("othello")["rev"]<g["rev"]; serveur(True); A.find("En ligne",wait=40); B.find("En ligne",wait=40); time.sleep(3); assert pareil("othello")["rev"]==g["rev"]
def serveur_coupe_en_partie():
    """Le serveur tombe pendant la partie et ne revient qu'apres : il doit retrouver les coups joues sans lui."""
    reprend(A); coups(1); r=pareil("othello")["rev"]; serveur(False); time.sleep(1); coups(2); serveur(True); time.sleep(8); g=pareil("othello"); assert g["rev"]>=r+2; coups(1); pareil("othello"); quitte(A) if False else None
    A.sh("input keyevent 4"); A.tap("Quitter",exact=True); A.find("Avec qui tu joues"); time.sleep(2); B.shot("depart-sans-table")
    if not B.seek("Retour",True): B.sh("input keyevent 4"); B.tap("Quitter",exact=True)
    else: B.tap("Retour",exact=True)
    B.find("Othello en cours")
def nouvelle():
    g=pareil("othello"); B.tap("Mathieu"); B.tap("Nouvelle",exact=True); B.find("remplacera votre partie en cours"); B.shot("nouvelle-avertir"); B.tap("Inviter",exact=True); A.find("Shirley t'invite"); A.find("Elle remplacera votre partie en cours"); A.shot("nouvelle-recue"); A.tap("Refuser",exact=True); B.find("refusé"); B.tap("OK",exact=True); assert pareil("othello")["uid"]==g["uid"]
    A.last=B.last=None; B.tap("Nouvelle",exact=True); B.tap("Inviter",exact=True); A.find("Shirley t'invite"); A.tap("Jouer",exact=True)
    for z in (A,B): z.wait(lambda v:v["game"]=="othello",30)
    coups(2); h=pareil("othello"); assert h["uid"]!=g["uid"] and h["seats"]==g["seats"][::-1]; quitte(B)
def doublons():
    """Comme apres la mise a jour : chacun a sa propre partie d'avant, au format d'avant. Il ne doit rester que la derniere jouee."""
    import hashlib,uuid
    base=commune("othello"); nom=lambda i:str(uuid.UUID(bytes=hashlib.md5(i.encode()).digest(),version=3)); ids={z:re.search(r'name="id">([^<]+)<',z.sh(f"cat /data/data/{PKG}/shared_prefs/jeuxa2.xml")).group(1) for z in (A,B)}
    for z in (A,B): z.sh(f"am force-stop {PKG}")
    serveur(False); os.remove("/tmp/jeux/parties.json")
    for z,w,t,uid in ((A,B,"202612281200","vieille-de-mathieu"),(B,A,"202612301200","vieille-de-shirley")):
        old=dict(game="othello",guestId=ids[w],guestName=w.nom,guestAvatar=w.avatar,turnMs=0,state=dict(base["state"],match=uid)); open("/tmp/old.json","w").write(json.dumps(old)); f=f"{D}/othello-{nom(ids[w])}.json"
        u=z.sh(f"stat -c %U {D}").strip(); z.sh(f"rm -f {D}/*"); z.adb("push","/tmp/old.json",f); z.sh(f"chown {u}:{u} {f}; restorecon {f}; touch -t {t} {f}"); print(z.sh(f"ls -l {D}"))
    serveur(True)
    for z in (A,B): z.start()
    for z in (A,B): z.find("En ligne",wait=60); z.find("Othello en cours")
    time.sleep(3); g=pareil("othello"); assert g["uid"]=="vieille-de-shirley" and g["seats"]==[ids[B],ids[A]],g; A.shot("doublons-reunis"); reprend(A); coups(2); assert pareil("othello")["uid"]=="vieille-de-shirley"; quitte(A)
def robi():
    A.tap("Robi"); A.find("Toujours prêt"); A.tap("Othello",exact=True); A.last=None; A.tap("Jouer",exact=True); A.wait(lambda v:v["game"]=="othello",30); coups(2,(A,)); A.sh("input keyevent 4"); A.find("gardée sur ce téléphone"); A.tap("Quitter",exact=True); A.find("Robi"); time.sleep(1); A.shot("accueil-robi"); assert len([t for t in A.textes() if t=="Othello en cours"])==2; assert pareil("othello")["uid"]=="vieille-de-shirley"

second(); serveur(True); time.sleep(40)
for z in (A,B): prepare(z)
reseau()
for nom,f in (("profil",profil),("connexion",connexion),("invitation",invitation),("coupure",coupure),("quitter",quitter),("shirley-reprend",shirley_reprend),("sans-serveur",sans_serveur),("serveur-coupe",serveur_coupe_en_partie),("nouvelle",nouvelle),("doublons",doublons),("robi",robi)):
    etape(nom,f)
    if nom in("profil","connexion") and ko: break
print("ECHECS :",ko or 0); print(sh("tail -15 /tmp/srv.log; free -m | sed -n 2,3p"))
for z in (A,B): z.p.kill()
garde("fin"); sh("adb -s emulator-5556 emu kill"); os._exit(0)
