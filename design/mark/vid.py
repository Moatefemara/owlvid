"""OWLVID: four marks drawn out of the OWLEMAR tower eye (steel brow, lattice, pupil)."""
import math, subprocess, sys
from base import *
import base

def rtri(R, cx, cy, rc, n=14, ang=0):
    """a play triangle pointing right, corners rounded, as points in order round it"""
    V=[(cx+R*math.cos(math.radians(a+ang)),cy+R*math.sin(math.radians(a+ang))) for a in (0,120,240)]
    out=[]
    for i,(px,py) in enumerate(V):
        (ax,ay),(bx,by)=V[i-1],V[(i+1)%3]; la=math.hypot(ax-px,ay-py); d=rc*1.7320508
        s0=(px+(ax-px)/la*d,py+(ay-py)/la*d); s1=(px+(bx-px)/la*d,py+(by-py)/la*d)
        ox,oy=px+(cx-px)/R*2*rc,py+(cy-py)/R*2*rc
        a0=math.atan2(s0[1]-oy,s0[0]-ox); a1=math.atan2(s1[1]-oy,s1[0]-ox)
        while a1<a0: a1+=2*math.pi
        for k in range(n+1): z=a0+(a1-a0)*k/n; out.append((ox+rc*math.cos(z),oy+rc*math.sin(z)))
    return out
def D(p,close=True): return 'M'+'L'.join(f'{x:.2f} {y:.2f}' for x,y in p)+('Z' if close else '')
def polar(P,cx,cy,a):
    """how far the outline is from the middle in the direction a (degrees)"""
    ux,uy=math.cos(math.radians(a)),math.sin(math.radians(a)); best=0
    for i in range(len(P)):
        x1,y1=P[i-1][0]-cx,P[i-1][1]-cy; x2,y2=P[i][0]-cx,P[i][1]-cy
        dx,dy=x2-x1,y2-y1; det=ux*(-dy)+uy*dx
        if abs(det)<1e-9: continue
        t=(x1*(-dy)+y1*dx)/det; k=(ux*y1-uy*x1)/det
        if t>0 and -1e-6<=k<=1+1e-6: best=max(best,t)
    return best
def outline(s,P,w,cx,cy,lo=.16,hi=.96):
    """a steel frame along an outline, lit from the lower right as the OWLEMAR collar is"""
    n=len(P)
    # finer points so that the light turns smoothly
    Q=[]
    for i in range(n):
        a,b=P[i],P[(i+1)%n]; m=max(1,int(math.hypot(b[0]-a[0],b[1]-a[1])/6))
        for k in range(m): Q.append((a[0]+(b[0]-a[0])*k/m,a[1]+(b[1]-a[1])*k/m))
    n=len(Q); N=[]
    for i in range(n):
        dx,dy=Q[(i+1)%n][0]-Q[i-1][0],Q[(i+1)%n][1]-Q[i-1][1]; l=math.hypot(dx,dy) or 1; N.append((dy/l,-dx/l))
    for i in range(n):
        j=(i+1)%n; k=(i+2)%n; mx,my=(N[i][0]+N[j][0])/2,(N[i][1]+N[j][1])/2
        t=lo+(hi-lo)*max(0,.5+.5*(mx*LX+my*LY))**1.2
        s.poly([Q[i],Q[j],(Q[j][0]+N[j][0]*w,Q[j][1]+N[j][1]*w),(Q[i][0]+N[i][0]*w,Q[i][1]+N[i][1]*w)],ramp(t),f'stroke="{ramp(t)}" stroke-width=".5"')
def web(s,shape,n=20,w=(8,6.4,4.6),gain=1.0,L=None,mids=True,cx=CX,cy=CY,turn=1.5):
    """the lattice of a tower whose plan changes with height: shape[j](angle) is its radius at level j"""
    L=L or (lambda x,y:lit(x,y,185)**1.15*(.25+.75*shade(x,y)))
    P=lambda j,a:(cx+shape[j](a)*math.cos(math.radians(a)),cy+shape[j](a)*math.sin(math.radians(a))); st=360/n
    for sign,k0 in ((-1,.42),(1,1.0)):
        for j in range(len(shape)-1):
            for i in range(n):
                a=i*st+(j%2)*st/2; p=P(j,a); q=P(j+1,a+sign*turn*st)
                f=[max(.03,min(1,gain*L(x,y)*k0)) for x,y in (p,q)]
                g=s.grad(*p,*q,[(0,ramp(f[0])),(1,ramp(f[1]*.86))]); h=s.grad(*p,*q,[(0,ramp(f[0]*.42)),(1,ramp(f[1]*.34))])
                member(s,p,q,w[j],g,h)
        if mids:
            for j in range(1,len(shape)-1):
                for i in range(120):
                    a,b=i*3,(i+1.4)*3; p,q=P(j,a),P(j,b); t=max(.02,min(1,gain*.9*L(*p)*(.5 if sign<0 else 1)))
                    if sign>0 or j==1: s.raw(f'<path d="M{p[0]:.2f} {p[1]:.2f}L{q[0]:.2f} {q[1]:.2f}" stroke="{ramp(t)}" stroke-width="{4.4*w[0]/8:.2f}"/>')
def glint(s,cx,cy,r,a0=196,a1=257):
    a,b=math.radians(a0),math.radians(a1); q,p=r*.73,r*.50
    g=s.grad(cx-r*.7,cy-r*.2,cx-r*.1,cy-r*.7,[(0,'#C9CDD2'),(.55,'#FFFFFF'),(1,'#D9DCE0')]); f=lambda R,z:f'{cx+R*math.cos(z):.2f} {cy+R*math.sin(z):.2f}'
    s.path(f'M{f(q,a)}A{q:.2f} {q:.2f} 0 0 1 {f(q,b)}L{f(p,b)}A{p:.2f} {p:.2f} 0 0 0 {f(p,a)}Z',g)

def mark_1(small=0):
    """The pupil is a play button; the tower rises from a round plan to a triangular one."""
    s=Svg(); c=s.clip(UNDER); s.raw(f'<g clip-path="url(#{c})">'); s.raw(f'<circle cx="{CX}" cy="{CY}" r="196" fill="#08090A"/>')
    cx,cy=CX-3,CY+7; R={0:92,1:96,2:108}[small]; rc={0:15,1:16,2:17}[small]; col={0:8.5,1:15,2:25}[small]
    T=rtri(R,cx,cy,rc); full_=[polar(T,cx,cy,a) for a in range(360)]
    tri=lambda a:full_[int(round(a))%360]
    def lev(r,k,o=0): return lambda a:(1-k)*r+k*(tri(a)+o)
    if small==0: web(s,[lev(180,0),lev(140,.22,30),lev(112,.62,16),lev(80,1,4)],20,(8,6.6,5),1.35,cx=cx,cy=cy)
    elif small==1: web(s,[lev(180,0),lev(124,.5,24),lev(70,1,4)],14,(11,8.5),1.0,cx=cx,cy=cy)
    else: web(s,[lev(180,0),lev(80,1,4)],9,(17,),.62,cx=cx,cy=cy)
    rim(s) if small<2 else ring(s,186,20,.80,1)
    k=1+(col+7)/R; s.poly([(cx+(x-cx)*k,cy+(y-cy)*k) for x,y in T],'#050607','opacity=".8"')
    outline(s,T,col,cx,cy,{0:.22,1:.50,2:.80}[small],1)
    g=s.rad(cx+20,cy+22,R*.8,[(0,'#2C3035'),(1,'#050506')]); s.path(D(T),g)
    # the light on the glass follows the button's own corner
    I=rtri(R*.70,cx,cy,rc*.62); J=rtri(R*.47,cx,cy,rc*.40)
    q=s.clip(f'<path d="{D(I)}M{J[0][0]} {J[0][1]}" />'); m=s.grad(cx-R*.4,cy-R*.1,cx,cy-R*.5,[(0,'#C9CDD2'),(.5,'#FFFFFF'),(1,'#D9DCE0')])
    a=[p for p in I if p[0]<cx+R*.02 and p[1]<cy-R*.16]; b=[p for p in J if p[0]<cx+R*.0 and p[1]<cy-R*.10]
    s.n+=1; mk='m%d'%s.n; s.d.append(f'<mask id="{mk}"><path d="{D(I)}" fill="#fff"/><path d="{D(J)}" fill="#000"/></mask>')
    s.raw(f'<g mask="url(#{mk})"><path d="M{cx-R} {cy-R*.13}L{cx-R} {cy-R}L{cx+R*.05} {cy-R}L{cx-R*.05} {cy-R*.13}Z" fill="{m}"/></g>')
    s.raw('</g>'); brow(s); return s

def beam(s,A,B,wA,wB,side=1,tone=1.0,cap=(12,3)):
    """a tapered steel beam from A to B; side=1 the dark flange is below it, -1 above it"""
    (ax,ay),(bx,by)=A,B
    g=s.grad(ax,0,bx,0,[(o,ramp(t*tone)) for o,t in ((0,.42),(.12,.62),(.28,.79),(.40,.99),(.52,.86),(.66,.97),(.84,.86),(1,.70))])
    d=s.grad(ax,0,bx,0,[(0,'#141517'),(.5,'#2C3035'),(1,'#454A50')]); h=s.grad(ax,0,bx,0,[(0,'#A9AEB5'),(.35,'#FFFFFF'),(1,'#E3E6E9')])
    if side>0:
        s.poly([(ax,ay+wA-1),(bx,by+wB-1),(bx,by+wB+cap[1]),(ax,ay+wA+cap[0])],d); s.poly([(ax,ay),(bx,by),(bx,by+wB),(ax,ay+wA)],g)
        s.poly([(ax,ay),(bx,by),(bx,by+1.6),(ax,ay+5)],h); s.poly([(ax,ay+wA-2.6),(bx,by+wB-1),(bx,by+wB),(ax,ay+wA)],'#5A6068')
    else:
        s.poly([(ax,ay),(bx,by),(bx,by-wB),(ax,ay-wA)],g); s.poly([(ax,ay-wA),(bx,by-wB),(bx,by-wB+2.2),(ax,ay-wA+6)],h)
        s.poly([(ax,ay-3),(bx,by-1.2),(bx,by),(ax,ay)],'#33373C')

def mark_2(small=0):
    """Two beams meet and make the play sign: the upper one is the brow, the lower one its answer, the eye looks out between them."""
    s=Svg(); H=402; tip=417; ym=201
    wA,wB={0:(58,9),1:(60,11),2:(64,15)}[small]
    u0,u1=0,ym-10; # upper beam, its top edge
    lo0,lo1=H,ym+10
    s.n+=1; k='c%d'%s.n; s.d.append(f'<clipPath id="{k}"><path d="M0 {u0+wA-6}L{tip} {u1+wB-4}L{tip} {lo1-wB+4}L0 {lo0-wA+6}Z"/></clipPath>')
    pw={0:27,1:29,2:34}[small]; g=s.grad(0,40,0,370,[(0,'#1B1D20'),(.35,'#6B727A'),(.62,'#C8CCD1'),(.8,'#8A9098'),(1,'#33373C')])
    s.raw(f'<g clip-path="url(#{k})"><rect x="0" y="0" width="420" height="402" fill="#0B0C0D"/><rect x="0" y="0" width="{pw}" height="402" fill="{g}"/><rect x="{pw}" y="0" width="{pw*.32}" height="402" fill="#17191B"/><rect x="0" y="0" width="2.4" height="402" fill="#fff" opacity=".45"/></g>')
    ex,ey,q=165,201,.735
    s.raw(f'<g clip-path="url(#{k})"><g transform="translate({ex} {ey}) scale({q}) translate({-CX} {-CY})">')
    s.raw(f'<circle cx="{CX}" cy="{CY}" r="196" fill="#08090A"/>')
    old=base.brow_y; slope=(u1+wB-u0-wA)/tip
    base.brow_y=lambda x:CY+((u0+wA+slope*(ex+(x-CX)*q))-ey)/q-6
    if small==0: lattice(s,gain=1.9)
    elif small==1: lattice(s,(178,108,64),14,(12,9),1.8)
    else: lattice(s,(178,80),9,(22,),1.9)
    rim(s) if small<2 else ring(s,184,24,.80,1)
    pupil(s,{0:56,1:62,2:74}[small],collar={0:7,1:11,2:16}[small]); base.brow_y=old; s.raw('</g></g>')
    beam(s,(0,lo0),(tip,lo1),wA,wB,-1,.80); beam(s,(0,u0),(tip,u1),wA,wB,1)
    return s

def mark_3(small=0):
    """A clapperboard: the brow is its striped arm, open and about to fall; the eye looks out of the slate."""
    s=Svg(); y0=150; bar={0:40,1:44,2:50}[small]; yb=392; x0,x1=8,409
    c=s.clip(f'<path d="M{x0} {y0}H{x1}V352Q{x1} {yb} {x1-40} {yb}H{x0+40}Q{x0} {yb} {x0} 352Z"/>')
    s.raw(f'<g clip-path="url(#{c})">'); b=s.grad(60,y0,360,yb,[(0,'#0C0D0E'),(.5,'#17191C'),(1,'#2C3035')]); s.raw(f'<rect x="0" y="{y0}" width="417" height="260" fill="{b}"/>')
    q=.86; ex,ey=208.5,276
    s.raw(f'<g transform="translate({ex} {ey}) scale({q}) translate({-CX} {-CY})"><circle cx="{CX}" cy="{CY}" r="196" fill="#08090A"/>')
    old=base.brow_y; base.brow_y=lambda x:CY+(y0+bar-ey)/q-6
    if small==0: lattice(s,gain=1.95)
    elif small==1: lattice(s,(178,108,64),14,(12,9),1.8)
    else: lattice(s,(178,80),9,(22,),1.9)
    rim(s) if small<2 else ring(s,186,20,.80,1)
    pupil(s,{0:60,1:66,2:78}[small],collar={0:8,1:11,2:15}[small]); base.brow_y=old; s.raw('</g>')
    sh=s.grad(0,y0+bar,0,y0+bar+34,[(0,'#000000',.75),(1,'#000000',0)]); s.raw(f'<rect x="0" y="{y0+bar}" width="417" height="34" fill="{sh}"/></g>')
    # the slate's steel edge
    w={0:9,1:12,2:18}[small]; e=s.grad(0,y0,417,yb,[(0,'#5A6068'),(.45,'#AEB4BB'),(.8,'#F4F5F7'),(1,'#D5D9DD')])
    s.path(f'M{x0} {y0}V352Q{x0} {yb} {x0+40} {yb}H{x1-40}Q{x1} {yb} {x1} 352V{y0}H{x1-w}V{352-2}Q{x1-w} {yb-w} {x1-40-2} {yb-w}H{x0+40+2}Q{x0+w} {yb-w} {x0+w} 350V{y0}Z',e)
    def stripes(P,n,lean,top,bot,g1,g2,xa,xb):
        k=s.clip(f'<path d="{D(P)}"/>'); s.raw(f'<g clip-path="url(#{k})">'); s.path(D(P),g2)
        st=(xb-xa)/n
        for i in range(-2,n+3):
            x=xa+i*st; f=lambda X,o,ed:(X+o,ed(X+o))
            s.poly([f(x,lean,top),f(x+st*.52,lean,top),f(x+st*.52,0,bot),f(x,0,bot)],g1)
        s.raw('</g>')
    n={0:6,1:5,2:4}[small]; steel=s.grad(0,0,417,0,[(0,'#8F969E'),(.22,'#C9CDD2'),(.42,'#FFFFFF'),(.6,'#D3D7DB'),(.8,'#F2F3F5'),(1,'#B6BCC3')]); dark=s.grad(0,0,417,0,[(0,'#17191B'),(.5,'#2A2D31'),(1,'#1A1C1F')])
    e2=s.grad(350,100,409,150,[(0,'#33373C'),(1,'#7F868E')]); s.path(f'M340 {y0+2}L362 118Q366 106 380 106H397Q409 106 409 118V{y0+2}Z',e2)
    # the fixed bar
    P=[(x0-2,y0),(x1+2,y0),(x1+2,y0+bar),(x0-2,y0+bar)]; stripes(P,n,-bar*.8,lambda x:y0,lambda x:y0+bar,steel,dark,x0,x1)
    s.path(f'M{x0-2} {y0}H{x1+2}v2.4H{x0-2}Z','#FFFFFF','opacity=".75"'); s.path(f'M{x0-2} {y0+bar-3}H{x1+2}v3H{x0-2}Z','#3A3E44')
    # the arm is the brow
    dy=0; top=lambda x:x*112/417.03; mid=lambda x:58+x*(136-58)/417.03; low=lambda x:71+x*(143-71)/417.03
    d=s.grad(0,0,417,0,[(0,'#101113'),(.5,'#2C3035'),(1,'#454A50')]); s.poly([(0,mid(0)-1),(417,mid(417)-1),(417,low(417)),(0,low(0))],d)
    P=[(0,top(0)),(417,top(417)),(417,mid(417)),(0,mid(0))]; stripes(P,n,46,top,mid,steel,dark,0,417)
    h=s.grad(0,0,417,0,[(0,'#A9AEB5'),(.35,'#FFFFFF'),(1,'#E3E6E9')]); s.poly([(0,0),(417,top(417)),(417,top(417)+1.6),(0,5)],h); s.poly([(0,mid(0)-2.6),(417,mid(417)-1.4),(417,mid(417)),(0,mid(0))],'#5A6068')
    if small<2:   # the hinge
        hx,hy,hr=388,131,{0:13,1:16}[small]; g=s.rad(hx,hy,hr,[(0,'#F4F5F7'),(.55,'#AEB4BB'),(1,'#5A6068')],hx-3,hy-4); s.raw(f'<circle cx="{hx}" cy="{hy}" r="{hr+3}" fill="#0B0C0D"/><circle cx="{hx}" cy="{hy}" r="{hr}" fill="{g}"/><circle cx="{hx}" cy="{hy}" r="{hr*.32}" fill="#17191B"/>')
    return s

def mark_4(small=0):
    """A film reel for an iris: round windows cut in steel, the lattice seen through them, and the film running out."""
    s=Svg(); c=s.clip(UNDER); s.raw(f'<g clip-path="url(#{c})">')
    # the film leaves the reel
    fh={0:62,1:66,2:72}[small]; ye=392.5; fy=ye-fh; xe=417; cut=16
    g=s.grad(200,0,417,0,[(0,'#0C0D0E'),(.55,'#24272B'),(1,'#474C52')]); F=f'M{CX} {fy}H{xe}L{xe-cut} {ye}H{CX}Z'; s.path(F,g)
    m={0:15,1:11,2:8}[small]; w={0:8.5,1:11,2:0}[small]; h={0:8,1:10,2:0}[small]; k=s.clip(f'<path d="{F}"/>'); s.raw(f'<g clip-path="url(#{k})">')
    lg=s.grad(250,0,417,0,[(0,'#8A9098'),(.6,'#E3E6E9'),(1,'#FFFFFF')])
    x=xe-5-w
    while w and x>CX:
        for y in (fy+7,ye-7-h): s.raw(f'<rect x="{x-(y-fy)/fh*cut:.1f}" y="{y:.1f}" width="{w}" height="{h}" rx="2" fill="{lg}"/>')
        x-=w*1.95
    fr={0:18.5,1:21,2:14}[small]; x=xe-8-{0:36,1:36,2:42}[small]; fw={0:36,1:36,2:42}[small]
    while x>CX: s.path(f'M{x} {fy+fr}h{fw}L{x+fw-(fh-2*fr)/fh*cut:.1f} {ye-fr}h{-fw}Z',lg,'opacity=".92"'); x-=fw+7
    s.raw('</g>'); s.path(f'M{CX} {fy}H{xe}v2.2H{CX}Z','#FFFFFF','opacity=".6"'); s.path(f'M{CX} {ye-2.2}H{xe-cut+.6}L{xe-cut} {ye}H{CX}Z','#FFFFFF','opacity=".35"')
    s.raw(f'<circle cx="{CX}" cy="{CY}" r="197" fill="#08090A"/>')
    N=5; rr={0:47,1:48,2:50}[small]; dist={0:121,1:121,2:122}[small]; Rr=181
    H=[(CX+dist*math.cos(2*math.pi*i/N+math.radians(18)),CY+dist*math.sin(2*math.pi*i/N+math.radians(18))) for i in range(N)]
    if small==0: lattice(s,gain=2.1)
    elif small==1: lattice(s,(178,108,64),14,(12,9),1.9)
    # the steel disc, its sheen turning round the middle, with the windows left out
    s.n+=1; mk='m%d'%s.n; s.d.append(f'<mask id="{mk}"><rect width="420" height="420" fill="#000"/><circle cx="{CX}" cy="{CY}" r="{Rr}" fill="#fff"/>'+''.join(f'<circle cx="{x:.2f}" cy="{y:.2f}" r="{rr}" fill="#000"/>' for x,y in H)+'</mask>')
    s.raw(f'<g mask="url(#{mk})">'); n=240
    for k in range(n):
        a,b=2*math.pi*k/n,2*math.pi*(k+1.7)/n; d=math.degrees((a+b)/2); q=.5+.5*math.cos(math.radians(2*(d-55))); t=.30+.52*q**2.2; 
        x,y=CX+120*math.cos((a+b)/2),CY+120*math.sin((a+b)/2); t*=.45+.75*lit(x,y,190); t*=.40+.60*shade(x,y)
        s.poly([(CX,CY),(CX+190*math.cos(a),CY+190*math.sin(a)),(CX+190*math.cos(b),CY+190*math.sin(b))],ramp(min(.97,t)))
    s.raw('</g>')
    for x,y in H:     # the cut edge of each window, and the shadow the plate throws into it
        kk=s.clip(f'<circle cx="{x:.2f}" cy="{y:.2f}" r="{rr}"/>'); bl=s.blur(5)
        s.raw(f'<g clip-path="url(#{kk})"><circle cx="{x+4:.2f}" cy="{y+7:.2f}" r="{rr+7}" fill="none" stroke="#000" stroke-width="16" opacity=".8" filter="url(#{bl})"/></g>')
        w={0:4.5,1:6,2:8}[small]; z=60
        for k in range(z):
            a,b=2*math.pi*k/z,2*math.pi*(k+1.5)/z; f=.5-.5*(math.cos((a+b)/2)*LX+math.sin((a+b)/2)*LY); t=(.10+.80*(1-f)**1.3)*(.45+.55*shade(x,y))*(.6+.5*lit(x,y))
            s.poly([(x+r*math.cos(v),y+r*math.sin(v)) for r,v in ((rr-w,a),(rr,a),(rr,b),(rr-w,b))],ramp(min(1,t)))
    rim(s) if small<2 else ring(s,186,20,.80,1)
    pupil(s,{0:52,1:55,2:58}[small],collar={0:8,1:11,2:15}[small]); s.raw('</g>'); brow(s); return s

MARKS={1:mark_1,2:mark_2,3:mark_3,4:mark_4}
VID=['M243.5 2.1L258.6 2.1L281.2 67.6L303.8 2.1L318.9 2.1L289.6 86.1L272.8 86.1Z','M329.5 2.1H343.36V86.1H329.5Z','M360.5 2.1H387A42 42 0 0 1 387 86.1H360.5ZM374.36 15.96V72.24H387A28.14 28.14 0 0 0 387 15.96Z']
WV=429.0
def wordv(x,y,w,a='#F2F3F4',b='#8E959D'):
    k=w/WV; return f'<g transform="translate({x} {y}) scale({k})" fill-rule="evenodd">'+''.join(f'<path d="{d}" fill="{a}"/>' for d in OWL)+''.join(f'<path d="{d}" fill="{b}"/>' for d in VID)+'</g>'
if __name__=='__main__':
    b='<rect width="2000" height="2200" fill="#0E0F10"/>'
    for i in (1,2,3,4):
        x=60+((i-1)%2)*1000; y=50+((i-1)//2)*1080
        b+=place(MARKS[i](0),x,y,780)+icon(MARKS[i](1),x,y+800,190,.76)+icon(MARKS[i](1),x+230,y+800,96,.78)+icon(MARKS[i](2),x+360,y+800,48,.80)
    b+=wordv(1500,1000,300)
    open('t.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2000 2200">{b}</svg>'); subprocess.run(['rsvg-convert','-w','2000','t.svg','-o','t.png'],check=True)
