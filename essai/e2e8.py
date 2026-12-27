import re
"""Essai des sept nouveaux jeux sur l'emulateur : un joueur automatique touche l'ecran, d'apres ce que dit la table (journal TABLE)."""
import json,socket,subprocess,threading,time,os,traceback,random
src=open("essai/e2e.py").read()
exec(src[:src.index("class LanBot:")])          # outils : adb, shot, nodes, find, tap, field, start, rotate
exec(src[src.index("def echelle(v):"):src.index("def dos(name")])
X=lambda x:31+x*2.7692
Y=lambda y:y*2.7692
import queue
class Journal:
    """Derniere table annoncee par l'app."""
    def __init__(s):
        adb("logcat","-c"); adb("logcat","-G","16M"); s.last=None; s.n=0
        s.p=subprocess.Popen(["adb","logcat","-v","raw","-s","TABLE:I"],stdout=subprocess.PIPE,text=True,errors="replace"); threading.Thread(target=s.read,daemon=True).start()
    def read(s):
        for l in s.p.stdout:
            if l.startswith("{"):
                try: s.last=json.loads(l); s.n+=1
                except ValueError: print("ligne coupee",len(l),flush=True)
    def wait(s,ok,t=12):
        end=time.time()+t
        while time.time()<end:
            v=s.last
            if v and ok(v): return v
            time.sleep(.05)
        return None
def t_(x,y): adb("shell","input","tap",str(round(X(x))),str(round(Y(y))))
def pt(v,k):
    q=v["tap"].get(k) or v["tap"].get("!"+k)
    return q and tuple(map(int,q.split(",")))
def touche(v,k):
    q=pt(v,k)
    if not q: raise AssertionError(f"{v['game']} : {k} n'est pas touchable, {v['tap']}")
    t_(*q)
def bouton(v,id):
    a=v["acts"]; assert id in a,(f"{v['game']} : bouton {id} absent",a,v["ids"],v["prompt"]); i=a.index(id); t_(791,380-31-(len(a)-1-i)*71)
def glisse(v,a,b):
    p,q=pt(v,a),pt(v,b); assert p and q,(a,b,v["tap"])
    # Tenue par son bord gauche, la carte a son centre 27 plus a droite que le doigt.
    if a[0]=="c" and int(a[1:]) in v.get("main",[]): q=(q[0]-27,q[1])
    adb("shell","input","swipe",*(str(round(z)) for z in (X(p[0]),Y(p[1]),X(q[0]),Y(q[1]))),"320")
stats={}
def etat():
    try: print("".join(open("/tmp/logcat.txt",errors="replace").readlines()[-45:]))
    except OSError: pass
    print(subprocess.run("free -m | sed -n 2,3p; ps -eo rss,etimes,comm --sort=-rss | head -4; sudo dmesg | grep -iE 'oom|killed|segfault|qemu' | tail -5",shell=True,capture_output=True,text=True).stdout,flush=True)
def vivant():
    """Repond-il vraiment ? Un emulateur fige se dit encore present."""
    try: return subprocess.run(["adb","shell","echo","oui"],capture_output=True,text=True,timeout=10).stdout.strip()=="oui"
    except subprocess.TimeoutExpired: return False
def ranime():
    """L'emulateur est tombe : on dit pourquoi si possible, puis on le relance avec l'app deja installee."""
    global journal
    print("EMULATEUR TOMBE",flush=True); etat(); subprocess.run("pkill -9 -f qemu-system; sleep 3",shell=True)
    subprocess.Popen("nohup $ANDROID_HOME/emulator/emulator -avd test -port 5554 -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim > /tmp/emu.log 2>&1 &",shell=True,stdin=subprocess.DEVNULL)
    end=time.time()+240
    while time.time()<end:
        time.sleep(3)
        if vivant() and adb("shell","getprop","sys.boot_completed").strip()==b"1": break
    time.sleep(15); print("relance :",vivant(),flush=True); journal.p.kill(); journal=Journal()
def garde(nom):
    """Range tout de suite les captures sur la branche : rien n'est perdu si la suite se bloque."""
    subprocess.run("cp /tmp/journal.txt essai/journal.txt; git config user.name essai; git config user.email essai@users.noreply.github.com; git add -f essai/*.png essai/journal.txt; git commit -qm 'Captures "+nom+"'; git push -q",shell=True,timeout=90,stdin=subprocess.DEVNULL)
def joue(J,v):
    """Fait a l'ecran le coup que le bot conseille. Renvoie la table suivante, ou leve une erreur si rien ne bouge."""
    g,b,m=v["game"],v["bot"],v["move"]; t=b["t"]; G=random.random()<.75; how="touche"
    choisi=lambda n: J.wait(lambda z:len(z["ids"])>=n and z["move"]==m,4) or J.last
    if g=="awale": k=f"h{b['h']}"; touche(v,k); w=choisi(1); touche(w,k) if G else bouton(w,"sow")
    elif g=="othello": k=f"p{b['c']}"; touche(v,k); w=choisi(1); touche(w,k) if G else bouton(w,"put")
    elif g=="backgammon":
        if t!="move": 
            if t=="double": tap("Doubler")
            else: bouton(v,t)
        else:
            f=f"p{b['from']}"
            if G and b["from"]<25 and v["ids"]!=[f]:
                men=[k for k,q in v["tap"].items() if k.startswith("m") and pt(v,f) and abs(int(q.split(",")[0])-pt(v,f)[0])<9 and abs(int(q.split(",")[1])-pt(v,f)[1])<95]
                if men: touche(v,men[0]); how="pion"
                else: touche(v,f)
            elif v["ids"]!=[f] and b["from"]<25: touche(v,f)
            w=J.wait(lambda z:f"p{b['to']}" in z["tap"] and z["move"]==m and (b["from"]==25 or f in z["ids"]),4) or J.last
            touche(w,f"p{b['to']}")
    elif g=="jaipur":
        kind=lambda c:[6,12,18,26,34,44,55].index(next(e for e in (6,12,18,26,34,44,55) if c<e))
        cards={int(k[1:]):tuple(map(int,q.split(","))) for k,q in v["tap"].items() if k[0]=="c"}
        main={c for c,q in cards.items() if q[1]>250 and q[0]<600}
        if t=="take": touche(v,f"c{b['c']}"); w=choisi(1); bouton(w,"take")
        elif t=="camels": touche(v,"c"+str(next(c for c,q in cards.items() if q[1]<200 and kind(c)==6))); w=choisi(1); bouton(w,"camels")
        elif t=="sell":
            mine=[c for c in main if kind(c)==b["k"]]; touche(v,f"c{min(mine)}"); w=choisi(len(mine)); trop=len(mine)-b["n0"]
            for c in sorted(mine)[:trop]:
                n0=len(w["ids"]); touche(w,f"c{c}"); w=J.wait(lambda z:len(z["ids"])==n0-1 and z["move"]==m,4) or J.last
            bouton(w,"sell")
        else:
            w=v
            for i,c in enumerate(b["take"]): touche(w,f"c{c}"); w=choisi(i+1)
            for c in b["give"]:
                n0=len(w["ids"]); touche(w,f"c{c}"); w=J.wait(lambda z:len(z["ids"])==n0+1 and z["move"]==m,4) or J.last
            bouton(w,"swap")
    elif g=="skip-bo":
        if t=="pass": bouton(v,"pass")
        else:
            c=f"c{b['c']}"; z=f"p{b['p']}" if t=="play" else f"d{b['d']}"
            if G: glisse(v,c,z); how="glisse"
            else:
                if c not in v["ids"]: touche(v,c)
                w=choisi(1); touche(w,z)
    elif g=="phase-10":
        if t in ("stock","take"):
            if G: # Glisse la carte a la troisieme place de la main.
                how="pioche glissee"; q=pt(v,"stock" if t=="stock" else "defausse"); n0=len(v["main"]); x=430+(2-n0/2)*47; p=(607,158) if t=="stock" else (681,158)
                adb("shell","input","swipe",*(str(round(z)) for z in (X(p[0]),Y(p[1]),X(x),Y(322))),"350")
                w=J.wait(lambda z:z["move"]!=m,6); assert w,"rien pioche"; nouvelle=[c for c in w["main"] if c not in v["main"]]; ok=J.wait(lambda z:nouvelle and nouvelle[0] in z["main"] and z["main"].index(nouvelle[0])==2,5); time.sleep(.5)
                assert ok,("la carte piochee n'est pas a la place 2",nouvelle,J.last["main"])
            else: touche(v,"stock" if t=="stock" else "defausse")
        elif t=="lay":
            if G:
                # Compose la phase carte par carte dans ses casiers, dans le desordre, puis la pose.
                how="casiers"
                for i,gr in enumerate(b["g"]):
                    pose=list(enumerate(gr["c"])); random.shuffle(pose); pose.sort(key=lambda z:96<=z[1]<=103)
                    for k,c in pose:
                        w=J.last; run=gr["k"]=="RUN"
                        trous=sorted(int(z.split("-")[1]) for z in w["tap"] if z.lstrip("!").startswith(f"d{i}-") and "--" not in z and int(z.split("-")[1])<len(gr["c"]))
                        cible=f"d{i}-{k if run and 96<=c<=103 and len(gr['c'])-1 in trous else trous[0]}"
                        glisse(w,f"c{c}",cible); z=J.wait(lambda q:c not in q["main"],4)
                        assert z,f"la carte {c} ne va pas dans {cible} : {w['draft']}"
                        time.sleep(.45)
                        if not stats.get("retour"):
                            # Une carte d'un casier se reprend en la glissant dans la main, puis se repose.
                            q=pt(J.last,f"c{c}"); shot("phase-10-casier1"); adb("shell","input","swipe",*(str(round(e)) for e in (X(q[0]),Y(q[1]),X(430),Y(322))),"400")
                            z=J.wait(lambda q:c in q["main"],4); assert z,"la carte ne revient pas dans la main"; time.sleep(.6); stats["retour"]=1; print("retour en main : place",J.last["main"].index(c),flush=True)
                            glisse(J.last,f"c{c}",cible); assert J.wait(lambda q:c not in q["main"],4),"ne se repose pas"; time.sleep(.5)
                shot(f"phase-10-casiers{v['hand']}"); w=J.wait(lambda q:"lay" in q["acts"],4) or J.last; bouton(w,"lay")
            else: bouton(v,"lay")
        else:
            c=f"c{b['c']}"; z="defausse" if t=="discard" else f"g{b['o']}-{b['g']}-1"
            if G: glisse(v,c,z); how="glisse"
            else: touche(v,c); w=J.wait(lambda q:c in q["ids"] and q["move"]==m,4) or J.last; touche(w,z)
    elif g=="cribbage":
        if t=="crib" and G:
            how="crib glisse"; glisse(v,f"c{b['c'][0]}","crib"); w=J.wait(lambda z:b["c"][0] not in z["main"],4) or J.last; time.sleep(.4); shot("cribbage-crib"); glisse(w,f"c{b['c'][1]}","crib")
        elif t=="crib":
            for i,c in enumerate(b["c"]): touche(J.last,f"c{c}"); w=choisi(i+1)
            bouton(w,"crib")
        else:
            c=f"c{b['c']}"
            if G: glisse(v,c,"tapis"); how="glisse"
            else: touche(v,c); w=choisi(1); bouton(w,"card")
    n=J.wait(lambda z:z["move"]!=m,6)
    if not n: raise AssertionError(f"{g} : le coup {b} ({how}) n'a rien fait. Choix {J.last['ids']}, {J.last['prompt']}")
    stats.setdefault(g,{}).setdefault(how,0); stats[g][how]+=1; return n
def range_(J,nom):
    """Deplace une carte dans la main, verifie qu'elle y reste, puis essaie le bouton Ranger."""
    v=J.last; m0=v["main"]
    if len(m0)<4: print("main trop courte pour ranger",len(m0)); return
    c,cible=m0[0],m0[3]; p,q=pt(v,f"c{c}"),pt(v,f"c{cible}")
    adb("shell","input","swipe",*(str(round(z)) for z in (X(p[0]),Y(p[1]),X(q[0]+5),Y(q[1]))),"500"); time.sleep(.6); v=J.last; voulu=m0[1:4]+[c]+m0[4:]
    print("RANGE" if v["main"]==voulu else "RANGE RATE",nom,m0,"->",v["main"],flush=True); assert v["main"]==voulu,f"{nom} : la carte n'est pas restee"
    shot(nom+"-range"); time.sleep(1.5); assert J.last["main"]==voulu,"la main s'est retriee seule"
    return voulu
def vide(J):
    """Reprend toutes les cartes des casiers."""
    for d in [int(x) for m in J.last.get("draft",[]) for x in re.findall(r"(\d+)=",m)]:
        if pt(J.last,f"c{d}"): touche(J.last,f"c{d}"); time.sleep(.6)
def partie(nom,titre,but,duree,cliches=(4,)):
    """Joue une partie contre le bot jusqu'a une fin de manche, ou jusqu'au bout du temps."""
    J=journal; J.last=None; rotate(0)
    tap("Contre le bot"); find("Temps par tour"); tap(titre,exact=True); time.sleep(.5)
    if but: tap(but,exact=True)
    tap("Sans limite"); echelle("1"); film=Film(); q=time.time(); tap("Jouer",exact=True)
    v=J.wait(lambda z:z["game"]==nom and z["dealt"],20); assert v,"la table ne s'affiche pas"
    time.sleep(1); shot(nom+"-debut"); coups=0; rates=0; end=time.time()+duree; fin=False; t1=None
    while time.time()<end:
        v=J.wait(lambda z:z["end"] or (z["mine"] and z["dealt"] and not z["sent"] and "bot" in z),25)
        if not v: raise AssertionError(f"{nom} : plus rien ne bouge, {J.last}")
        if v["end"] and nom=="phase-10" and v["hand"]<3 and not find_("Revanche"):
            time.sleep(3); shot(f"phase-10-fin{v['hand']}"); h=v["hand"]; tap("Manche suivante"); assert J.wait(lambda z:z["hand"]==h+1 and z["dealt"],20); time.sleep(1); print("manche",h+1,"scores",J.last["scores"],flush=True); continue
        if v["end"]: fin=True; break
        time.sleep(.15); v=J.last
        if v["end"] or not v["mine"] or "bot" not in v: continue
        if coups==0 and nom!="gin-rami" and any(k.startswith("c") for k in v["tap"]) and v.get("main"):
            voulu=range_(J,nom); v=J.last
        if coups in cliches:
            shot(f"{nom}-coup{coups}")
            if t1 is None: t1=time.time()
        try: joue(J,v); coups+=1
        except AssertionError as e:
            rates+=1; print("RATE",e,flush=True); shot(f"{nom}-rate{rates}")
            if rates>=4: raise
            vide(J); t_(424,240); time.sleep(1)
    if fin: time.sleep(5); shot(nom+"-fin"); 
    film.stop(); film.planche(nom+"-debut",q+.5,6,2,4)
    if t1: film.planche(nom+"-coup",t1-.2,5,4,5)
    print(f"{nom} : {coups} coups joues a l'ecran, {rates} rates, fin de manche {'vue' if fin else 'PAS ATTEINTE'}, scores {J.last['scores']}",flush=True)
    if fin and not find_("Revanche"):
        tap("Manche suivante"); v=J.wait(lambda z:z["hand"]>1 and z["dealt"],20); assert v,"la manche suivante ne part pas"; time.sleep(1.5); shot(nom+"-manche2"); echelle("0"); adb("shell","input","keyevent","4"); tap("Quitter",exact=True)
    elif fin: echelle("0"); tap("Quitter",exact=True)
    else: echelle("0"); adb("shell","input","keyevent","4"); 
    time.sleep(1)
    if seek("Quitter la partie"): tap("Quitter",exact=True)
    find("Jouer en local"); assert fin,"fin de manche pas atteinte"
def find_(t): return seek(t,True)
class Voisin:
    """Telephone voisin qui joue a Othello en local, comme invite."""
    D=[(a,b) for a in (-1,0,1) for b in (-1,0,1) if a or b]
    me=dict(v=1,id="voisin",name="Louise",avatar="koala")
    def __init__(s): s.srv=socket.create_server(("0.0.0.0",47801)); s.view=None; threading.Thread(target=s.loop,daemon=True).start()
    def loop(s):
        while True:
            c,_=s.srv.accept(); m=json.loads(c.makefile().readline())
            if m["t"]=="who": c.sendall((json.dumps(dict(s.me,t="me",port=47801))+"\n").encode()); c.close()
            elif m["t"]=="invite": print("invitation :",{k:m[k] for k in m if k in("game","target")},flush=True); s.game=m["port"]; time.sleep(3); c.sendall(b'{"t":"accept"}\n'); time.sleep(.3); c.close(); s.join()
    def join(s):
        adb("forward",f"tcp:{s.game}",f"tcp:{s.game}"); k=s.k=socket.create_connection(("127.0.0.1",s.game)); s.send(t="hello",**s.me)
        def ping():
            try:
                while s.k is k: time.sleep(1); s.send(t="beat")
            except OSError: pass
        threading.Thread(target=s.read,args=(k,),daemon=True).start(); threading.Thread(target=ping,daemon=True).start()
    def send(s,**m): s.k.sendall((json.dumps(m)+"\n").encode())
    def legal(s,b,c):
        o=[]
        for i in range(64):
            if b[i]: continue
            for a,d in s.D:
                r,q,n=i//8+a,i%8+d,0
                while 0<=r<8 and 0<=q<8 and b[r*8+q]==3-c: r+=a; q+=d; n+=1
                if n and 0<=r<8 and 0<=q<8 and b[r*8+q]==c: o.append(i); break
        return o
    def read(s,k):
        try:
            for l in k.makefile():
                m=json.loads(l)
                if m["t"]!="state": continue
                v=s.view=m["view"]
                if v["phase"]!="PLAY" or v["turn"]!=1: continue
                time.sleep(.4); s.send(t="act",a={"t":"put","c":random.choice(s.legal(v["board"],1 if v["starter"]==1 else 2)),"n":v["turnNo"]})
        except (OSError,ValueError): pass
def local():
    """Othello avec un telephone voisin : invitation, partie, abandon puis reprise."""
    J=journal; rotate(0); tap("Jouer en local"); find("Recherche"); tap("Othello",exact=True); time.sleep(.5); shot("local-choix"); tap("Il n'apparaît pas"); field("Adresse de l'autre téléphone","10.0.2.2"); tap("Chercher",exact=True); find("Louise"); J.last=None; tap("Inviter",exact=True)
    assert J.wait(lambda z:z["game"]=="othello",30),"pas de table"; time.sleep(1); shot("local-othello")
    for _ in range(4):
        v=J.wait(lambda z:z["mine"] and not z["sent"] and "bot" in z,15); assert v,"tour jamais venu"; joue(J,v)
    time.sleep(1.5); avant=voisin.view["board"]; adb("shell","input","keyevent","4"); find("gardée sur"); tap("Quitter",exact=True); tap("Jouer en local"); find("Reprendre"); shot("local-reprise"); rotate(1); shot("local-paysage"); find("Reprendre"); rotate(0); J.last=None; tap("Reprendre",exact=True)
    assert J.wait(lambda z:z["game"]=="othello",30); time.sleep(1); n=sum(1 for z in voisin.view["board"] if z); print("reprise :",sum(1 for z in avant if z),"pions avant,",n,"apres",flush=True); assert n>=sum(1 for z in avant if z)
    v=J.wait(lambda z:z["mine"] and not z["sent"] and "bot" in z,15); joue(J,v); shot("local-apres-reprise"); adb("shell","input","keyevent","4"); tap("Quitter",exact=True); find("Jouer en local")

apkdir="app/build/outputs/apk/debug/"; apk=apkdir+[f for f in os.listdir(apkdir) if f.endswith(".apk")][0]
adb("shell","settings","put","global","hide_error_dialogs","1"); adb("shell","settings","put","secure","immersive_mode_confirmations","confirmed"); time.sleep(20)
if seek("Wait",True): tap("Wait",exact=True)
print(adb("install","-r",apk)); start(); find("Crée ton joueur",wait=60)
field("Ton prénom","Mathieu"); tap("renard",exact=True); tap("C'est parti"); find("Jouer en local"); tap("Contre le bot"); find("Temps par tour"); shot("choix-portrait"); rotate(1); shot("choix-paysage"); tap("Retour",exact=True); find("Jouer en local"); rotate(0)
subprocess.Popen("nohup sh -c 'while true; do adb wait-for-device logcat -v time \"*:W\" >> /tmp/logcat.txt; sleep 1; done' > /dev/null 2>&1 &",shell=True,stdin=subprocess.DEVNULL)
journal=Journal(); voisin=Voisin(); ko=[]
J7=[("phase-10","Phase 10","10 phases",1100)]
def gin():
    """Gin rami : ranger, piocher en glissant, rejeter en glissant, comme avant."""
    J=journal; J.last=None; rotate(0); tap("Contre le bot"); find("Temps par tour"); tap("Gin rami",exact=True); time.sleep(.5); tap("Sans limite"); echelle("1"); tap("Jouer",exact=True)
    v=J.wait(lambda z:z["game"]=="gin-rami" and z["dealt"],25); assert v,"table absente"; time.sleep(1.2); shot("gin-debut")
    def place(i,n): return 430+(i-(n-1)/2)*47-27
    def tire(x0,y0,x1,y1,ms=400): adb("shell","input","swipe",*(str(round(z)) for z in (X(x0),Y(y0),X(x1),Y(y1))),str(ms))
    m0=J.last["main"]; tire(place(0,10),322,place(3,10)+5,322,500); time.sleep(.7); print("gin range",m0,"->",J.last["main"]); assert J.last["main"]==m0[1:4]+[m0[0]]+m0[4:]
    fait=[]
    for _ in range(40):
        v=J.wait(lambda z:z["end"] or z["mine"],20); assert v,"plus rien"
        if v["end"] or len(fait)>=14: break
        time.sleep(.3); v=J.last; k=len(v["main"]); mv=v["move"]
        if v["pass"]: tap("Passer",exact=True); how="passe"
        elif v["draw"]:
            tire(377,185,place(2,k+1)+27,322); w=J.wait(lambda z:z["throw"],6); assert w,"pioche glissee sans effet"; time.sleep(.4); w=J.last; assert w["main"].index(w["drawn"])==2,(w["main"],w["drawn"]); how="pioche glissee"
        elif v["throw"]:
            i=next(i for i in range(k-1,-1,-1) if v["main"][i]!=v["taken"]); tire(place(i,k),322,430,190); how="rejet glisse"
            if len(fait)==5: time.sleep(.3); shot("gin-rejet")
        else: time.sleep(.5); continue
        assert J.wait(lambda z:z["move"]!=mv or z["end"],6),how+" sans effet"; fait.append(how)
    print("gin-rami :",fait,flush=True); shot("gin-suite"); echelle("0"); adb("shell","input","keyevent","4"); time.sleep(1)
    if seek("Quitter la partie"): tap("Quitter",exact=True)
    elif seek("Quitter",True): tap("Quitter",exact=True)
    find("Jouer en local")
for nom,titre,but,d in J7:
    print("==",nom,flush=True)
    try: partie(nom,titre,but,d,(3,))
    except Exception:
        ko.append(nom); traceback.print_exc()
        if not vivant(): ranime()
        else: shot("ECHEC-"+nom); print(adb("logcat","-d","-s","AndroidRuntime:E").decode(errors="replace")[-3000:])
        echelle("0"); adb("shell","am","force-stop",PKG); rotate(0); start(); time.sleep(4)
    garde(nom)
print("gestes :",stats); print("ECHECS :",ko or 0)
journal.p.kill(); adb("forward","--remove-all"); garde("fin"); os._exit(0)
