import math, subprocess, sys
CX, CY = 205.24, 199.13
RAMP=[(0,'141517'),(.125,'1F2225'),(.25,'31353A'),(.375,'474C52'),(.5,'646B72'),(.625,'848A92'),(.75,'A5ABB2'),(.875,'C8CCD1'),(1,'F4F5F7')]
def ramp(t):
    t=max(0,min(1,t))
    for (a,x),(b,y) in zip(RAMP,RAMP[1:]):
        if t<=b:
            k=(t-a)/(b-a); p=[int(x[i:i+2],16) for i in (0,2,4)]; q=[int(y[i:i+2],16) for i in (0,2,4)]
            return '#%02X%02X%02X'%tuple(round(u+(v-u)*k) for u,v in zip(p,q))
LX,LY=math.cos(math.radians(62)),math.sin(math.radians(62))
def lit(x,y,r=190):  # where on the disc: dark at the upper left under the brow, bright at the lower right
    return max(0,min(1,.5+.5*((x-CX)*LX+(y-CY)*LY)/r))
def brow_y(x): return 58.52+x*(128.38-58.52)/417.03
def shade(x,y):   # the brow's shadow falls on what is right under it
    d=y-brow_y(x)-14; return max(0,min(1,.12+d/105))
class Svg:
    def __init__(s): s.d=[]; s.b=[]; s.n=0
    def grad(s,x1,y1,x2,y2,stops):
        s.n+=1; i='g%d'%s.n
        s.d.append(f'<linearGradient id="{i}" gradientUnits="userSpaceOnUse" x1="{x1:.2f}" y1="{y1:.2f}" x2="{x2:.2f}" y2="{y2:.2f}">'+''.join(f'<stop offset="{o}" stop-color="{c}"'+(f' stop-opacity="{a[0]}"' if a else '')+'/>' for o,c,*a in stops)+'</linearGradient>'); return f'url(#{i})'
    def rad(s,x,y,r,stops,fx=None,fy=None):
        s.n+=1; i='g%d'%s.n
        f='' if fx is None else f' fx="{fx}" fy="{fy}"'
        s.d.append(f'<radialGradient id="{i}" gradientUnits="userSpaceOnUse" cx="{x:.2f}" cy="{y:.2f}" r="{r:.2f}"{f}>'+''.join(f'<stop offset="{o}" stop-color="{c}"'+(f' stop-opacity="{a[0]}"' if a else '')+'/>' for o,c,*a in stops)+'</radialGradient>'); return f'url(#{i})'
    def clip(s,shape): s.n+=1; i='c%d'%s.n; s.d.append(f'<clipPath id="{i}">{shape}</clipPath>'); return i
    def blur(s,v): s.n+=1; i='f%d'%s.n; s.d.append(f'<filter id="{i}" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="{v}"/></filter>'); return i
    def poly(s,p,fill,extra=''): s.b.append('<path d="M'+'L'.join(f'{x:.2f} {y:.2f}' for x,y in p)+f'Z" fill="{fill}" {extra}/>')
    def path(s,d,fill='none',extra=''): s.b.append(f'<path d="{d}" fill="{fill}" {extra}/>')
    def raw(s,t): s.b.append(t)
    def inner(s): return '<defs>'+''.join(s.d)+'</defs>'+''.join(s.b)
def ring(s,r,w,lo=0,hi=1,op=1):
    n=216
    for k in range(n):
        a,b=2*math.pi*k/n,2*math.pi*(k+1.6)/n; m=(a+b)/2; x,y=CX+r*math.cos(m),CY+r*math.sin(m)
        t=lit(x,y)*(hi-lo)+lo; t*=.35+.65*shade(x,y)
        p=[(CX+q*math.cos(z),CY+q*math.sin(z)) for q,z in ((r-w/2,a),(r+w/2,a),(r+w/2,b),(r-w/2,b))]
        s.poly(p,ramp(t))
def rim(s,lift=0):
    # the bright outer rim of the OWLEMAR eye, then a dark gap, then the inner one
    n=240
    for r,w,kind in ((193.4,7.5,0),(187.4,3.2,1),(182.2,5.4,2)):
        for k in range(n):
            a,b=2*math.pi*k/n,2*math.pi*(k+1.6)/n; m=(a+b)/2; x,y=CX+r*math.cos(m),CY+r*math.sin(m)
            d=math.degrees(m)%360
            t={0:.80+.2*math.cos(math.radians(2*(d-40))),1:.08,2:.15+.65*lit(x,y)}[kind]
            if kind==2: t*=.4+.6*shade(x,y)
            s.poly([(CX+q*math.cos(z),CY+q*math.sin(z)) for q,z in ((r-w/2,a),(r+w/2,a),(r+w/2,b),(r-w/2,b))],ramp(t))
def pupil(s,r=56,cx=CX,cy=CY,collar=7):
    n=216
    for k in range(n):
        a,b=2*math.pi*k/n,2*math.pi*(k+1.6)/n; m=(a+b)/2
        t=.16+.80*(.5+.5*math.cos(m-math.radians(62)))**1.2
        s.poly([(cx+q*math.cos(z),cy+q*math.sin(z)) for q,z in ((r,a),(r+collar,a),(r+collar,b),(r,b))],ramp(t))
    s.raw(f'<circle cx="{cx}" cy="{cy}" r="{r+.4}" fill="#030304"/>')
    g=s.rad(cx+r*.25,cy+r*.38,r*.8,[(0,'#2A2D32'),(1,'#050506')]); s.raw(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="{g}"/>')
    # the highlight and the soft edge light, as on the OWLEMAR eye
    a,b=math.radians(196),math.radians(257); q,p=r*.73,r*.50
    g=s.grad(cx-r*.7,cy-r*.2,cx-r*.1,cy-r*.7,[(0,'#C9CDD2'),(.55,'#FFFFFF'),(1,'#D9DCE0')])
    f=lambda R,z:f'{cx+R*math.cos(z):.2f} {cy+R*math.sin(z):.2f}'
    s.path(f'M{f(q,a)}A{q:.2f} {q:.2f} 0 0 1 {f(q,b)}L{f(p,b)}A{p:.2f} {p:.2f} 0 0 0 {f(p,a)}Z',g)
    a,b=math.radians(-20),math.radians(125); R=r*.87
    s.path(f'M{f(R,a)}A{R:.2f} {R:.2f} 0 0 1 {f(R,b)}A{R*1.12:.2f} {R*1.12:.2f} 0 0 0 {f(R,a)}Z','#3A3E44','opacity=".85"')
def brow(s,dy=0,x0=0,x1=417.03):
    top=lambda x:x*121.4/417.03+dy; mid=lambda x:brow_y(x)+dy; low=lambda x:74.24+x*(134.5-74.24)/417.03+dy
    g=s.grad(x0,0,x1,0,[(0,'#50555C'),(.12,'#838A92'),(.28,'#B4B9BF'),(.40,'#F7F8F9'),(.52,'#CBD0D4'),(.66,'#EEF0F2'),(.84,'#C2C7CC'),(1,'#8F969E')])
    d=s.grad(x0,0,x1,0,[(0,'#141517'),(.5,'#2C3035'),(1,'#454A50')])
    h=s.grad(x0,0,x1,0,[(0,'#A9AEB5'),(.35,'#FFFFFF'),(1,'#E3E6E9')])
    s.poly([(x0,mid(x0)-1),(x1,mid(x1)-1),(x1,low(x1)),(x0,low(x0))],d)
    s.poly([(x0,top(x0)),(x1,top(x1)),(x1,mid(x1)),(x0,mid(x0))],g)
    s.poly([(x0,top(x0)),(x1,top(x1)),(x1,top(x1)+1.6),(x0,top(x0)+5)],h)
    s.poly([(x0,mid(x0)-2.6),(x1,mid(x1)-1),(x1,mid(x1)),(x0,mid(x0))],'#5A6068')
UNDER='<path d="M-20 71.35L437.03 137.4L437.03 420L-20 420Z"/>'
def member(s,p,q,w,face,side):
    dx,dy=q[0]-p[0],q[1]-p[1]; l=math.hypot(dx,dy); nx,ny=-dy/l,dx/l
    if ny<0: nx,ny=-nx,-ny
    f=lambda P,o:(P[0]+nx*o,P[1]+ny*o)
    s.poly([f(p,w*.62),f(q,w*.62),f(q,w*1.15),f(p,w*1.15)],'#08090A','opacity=".55"')
    s.poly([f(p,0),f(q,0),f(q,w*.62),f(p,w*.62)],side); s.poly([f(p,-w*.62),f(q,-w*.62),f(q,.3),f(p,.3)],face)
def lattice(s,radii=(178,121,82,58),n=20,w=(8,6.4,4.6),gain=1.0):
    P=lambda r,a:(CX+r*math.cos(math.radians(a)),CY+r*math.sin(math.radians(a)))
    st=360/n
    for sign,k0 in ((-1,.42),(1,1.0)):
        for j in range(len(radii)-1):
            for i in range(n):
                a=i*st+(j%2)*st/2; p=P(radii[j],a); q=P(radii[j+1],a+sign*1.5*st)
                f=[]
                for (x,y) in (p,q): f.append(max(.03,min(1,gain*lit(x,y,185)**1.15*(.25+.75*shade(x,y))*k0)))
                g=s.grad(*p,*q,[(0,ramp(f[0])),(1,ramp(f[1]*.86))]); h=s.grad(*p,*q,[(0,ramp(f[0]*.42)),(1,ramp(f[1]*.34))])
                member(s,p,q,w[j],g,h)
        if sign<0: ring(s,radii[1],4.6,.0,.62)
    for r in radii[1:-1]: ring(s,r,4.4*w[0]/8,.02,.98)

def rounded(P,R):
    out=[P[0]]
    for i in range(1,len(P)-1):
        (ax,ay),(px,py),(bx,by)=P[i-1],P[i],P[i+1]; la=math.hypot(ax-px,ay-py); lb=math.hypot(bx-px,by-py); q=min(R,la*.48,lb*.48)
        s0=(px+(ax-px)/la*q,py+(ay-py)/la*q); s1=(px+(bx-px)/lb*q,py+(by-py)/lb*q)
        for k in range(9): z=k/8; out.append(((1-z)**2*s0[0]+2*z*(1-z)*px+z*z*s1[0],(1-z)**2*s0[1]+2*z*(1-z)*py+z*z*s1[1]))
    return out+[P[-1]]
def mark_a(small=0):
    """The iris is a ring of tabbed files turning round the pupil."""
    s=Svg(); c=s.clip(UNDER); s.raw(f'<g clip-path="url(#{c})">')
    s.raw(f'<circle cx="{CX}" cy="{CY}" r="196" fill="#0A0B0C"/>')
    N={0:12,1:9,2:7}[small]; r0={0:62,1:66,2:76}[small]; R=181 if small<2 else 176; st=2*math.pi/N; off=.16
    k=s.clip(f'<circle cx="{CX}" cy="{CY}" r="{R}"/>'); s.raw(f'<g clip-path="url(#{k})">')
    tab={0:19,1:24,2:0}[small]; at={0:88,1:78,2:0}[small]
    fr=lambda i:((math.cos(i*st+off),math.sin(i*st+off)),(-math.sin(i*st+off),math.cos(i*st+off)))
    def edge(i,o=0):
        u,t=fr(i); f=lambda al,out:(CX+u[0]*(r0+out+o)+t[0]*al,CY+u[1]*(r0+out+o)+t[1]*al)
        return rounded([f(-30,0),f(at,0),f(at+tab*.55,tab),f(260,tab)],9) if tab else [f(-30,0),f(260,0)]
    L=lambda x,y:max(0,min(1,lit(x,y,178)))*(.34+.66*shade(x,y))
    for i in range(N):
        u,t=fr(i); e=edge(i); g=edge(i+1); mx,my=CX+u[0]*(r0+22)+t[0]*95,CY+u[1]*(r0+22)+t[1]*95; q=L(mx,my)
        ax,ay=CX+u[0]*r0+t[0]*110,CY+u[1]*r0+t[1]*110
        fill=s.grad(ax,ay,ax+u[0]*86,ay+u[1]*86,[(0,ramp(.10+.66*q)),(.30,ramp(.08+.50*q)),(.75,ramp(.04+.22*q)),(1,ramp(.02+.08*q))])
        s.poly(e+[(CX+4*(e[-1][0]-CX),CY+4*(e[-1][1]-CY)),(CX+4*(g[-1][0]-CX),CY+4*(g[-1][1]-CY))]+g[::-1],fill)
    w={0:4.2,1:6.5,2:12}[small]
    for i in range(N):
        u,t=fr(i); e=edge(i)
        a=(CX+u[0]*r0,CY+u[1]*r0); b=(CX+u[0]*(r0+tab)+t[0]*170,CY+u[1]*(r0+tab)+t[1]*170)
        g=s.grad(*a,*b,[(0,ramp(max(.12,L(*a)*1.0))),(.5,ramp(max(.16,.10+L((a[0]+b[0])/2,(a[1]+b[1])/2)*1.05))),(1,ramp(max(.18,.12+L(*b)*1.1)))])
        if small<2:
            s.poly(e+edge(i,-w*2.6)[::-1],'#000','opacity=".30"'); s.poly(e+edge(i,-w*1.5)[::-1],'#000','opacity=".45"'); s.poly(e+edge(i,-w*.6)[::-1],'#050607')
        else: s.poly(e+edge(i,-w*.5)[::-1],'#0A0B0C')
        s.poly(edge(i,w)+e[::-1],g)
        if small<2:
            for d,l0,l1 in ():
                p=[(CX+u[0]*(r0+d)+t[0]*al,CY+u[1]*(r0+d)+t[1]*al) for al in (l0,l1)]
                s.raw(f'<path d="M{p[0][0]:.1f} {p[0][1]:.1f}L{p[1][0]:.1f} {p[1][1]:.1f}" stroke="#07080A" stroke-width="{2.8 if small==0 else 4.5}" stroke-linecap="round" opacity="{.25+.5*L(*p[1]):.2f}"/>')
    s.raw('</g>')
    if small<2: rim(s)
    else: ring(s,186,20,.80,1)
    pupil(s,{0:53,1:56,2:62}[small],collar={0:8,1:10,2:14}[small]); s.raw('</g>'); brow(s); return s

FOLD='M22 66 V352 Q22 384 54 384 H363 Q395 384 395 352 V122 Z'
def mark_b(small=0):
    """The eye looks out of an open folder: the brow is the folder's back edge, a steel pocket closes it below."""
    s=Svg(); c=s.clip(UNDER); s.raw(f'<g clip-path="url(#{c})">')
    b=s.grad(60,80,360,390,[(0,'#0C0D0E'),(.5,'#1A1C1F'),(1,'#33373C')]); s.path('M6 60 V352 Q6 392 46 392 H371 Q411 392 411 352 V120 Z',b)
    e=s.grad(0,100,417,390,[(0,'#3A3E44'),(.5,'#8A9098'),(1,'#E9EBEE')]); s.path('M6 60 V352 Q6 392 46 392 H371 Q411 392 411 352 V120 L403 120 V350 Q403 384 369 384 H48 Q14 384 14 350 V60 Z',e)
    s.raw(f'<g transform="translate({CX+3.3} {CY+2}) scale(.90) translate({-CX} {-CY})">')
    s.raw(f'<circle cx="{CX}" cy="{CY}" r="196" fill="#08090A"/>')
    if small==0: lattice(s,gain=1.95)
    elif small==1: lattice(s,(178,108,64),14,(12,9),1.7)
    else: lattice(s,(178,80),9,(22,),1.9)
    rim(s) if small<2 else ring(s,186,20,.80,1)
    pupil(s,{0:56,1:60,2:70}[small],collar={0:7,1:10,2:14}[small]); s.raw('</g>')
    # the front pocket, its edge parallel to nothing but the brow's opposite, so the two make a stare
    yl,yr=286,246
    sh=s.blur(9); s.raw(f'<path d="M8 {yl-6} L150 {yl-14} L176 {yr+16} L409 {yr-10} V300 H8Z" fill="#000" opacity=".75" filter="url(#{sh})"/>')
    F=f'M6 {yl} H150 Q160 {yl} 166 {yl-9} L180 {yr+9} Q186 {yr} 197 {yr} H411 V352 Q411 392 371 392 H46 Q6 392 6 352 Z'
    g=s.grad(0,0,417,0,[(0,'#4A4F56'),(.18,'#7F868E'),(.38,'#C3C8CD'),(.5,'#F4F5F7'),(.62,'#C9CDD2'),(.8,'#E6E8EB'),(1,'#9AA1A8')])
    s.path(F,g)
    d=s.grad(0,240,0,392,[(0,'#0B0D11',0),(.42,'#0B0D11',.05),(1,'#0B0D11',.55)]); s.path(F,d)
    ck=s.clip(f'<path d="{F}"/>'); lg=s.grad(0,325,0,392,[(0,'#F4F6F8',0),(1,'#F4F6F8',.85)])
    s.raw(f'<g clip-path="url(#{ck})">'); s.path(F,'none',f'stroke="{lg}" stroke-width="6"'); s.raw('</g>')
    if small==0:   # a pressed line that follows the pocket's shape
        ln=lambda o:'M'+'L'.join(f'{x:.2f} {y:.2f}' for x,y in rounded([(30,340),(30,yl+22+o),(166,yl+22+o),(186,yr+23+o),(387,yr+23+o),(387,340)],13))
        w1=s.grad(0,yr,0,345,[(0,'#0B0D11',.42),(1,'#0B0D11',0)]); w2=s.grad(0,yr,0,345,[(0,'#FFFFFF',.65),(1,'#FFFFFF',0)])
        s.path(ln(2.2),'none',f'stroke="{w2}" stroke-width="1.6"'); s.path(ln(0),'none',f'stroke="{w1}" stroke-width="2.6"')
    h=s.grad(0,0,417,0,[(0,'#B9BEC4'),(.45,'#FFFFFF'),(1,'#F2F3F5')])
    w={0:4.5,1:7,2:11}[small]
    s.path(f'M6 {yl} H150 Q160 {yl} 166 {yl-9} L180 {yr+9} Q186 {yr} 197 {yr} H411 V{yr+w} H197 Q190 {yr+w} 186 {yr+w+6} L172 {yl-3+w*.4} Q164 {yl+w} 150 {yl+w} H6 Z',h)
    s.raw('</g>'); brow(s); return s

def layers_b():
    """The chosen mark in pieces that can move: the folder's inside, the eye's ring, its steel, the pupil, the pocket and the brow."""
    L={}
    def new(): return Svg()
    s=new(); b=s.grad(60,80,360,390,[(0,'#0C0D0E'),(.5,'#1A1C1F'),(1,'#33373C')]); s.path('M6 -20 V352 Q6 392 46 392 H371 Q411 392 411 352 V-20 Z',b)
    e=s.grad(0,100,417,390,[(0,'#3A3E44'),(.5,'#8A9098'),(1,'#E9EBEE')]); s.path('M6 -20 V352 Q6 392 46 392 H371 Q411 392 411 352 V-20 L403 -20 V350 Q403 384 369 384 H48 Q14 384 14 350 V-20 Z',e); L['back']=s
    T=f'<g transform="translate({CX+3.3} {CY+2}) scale(.90) translate({-CX} {-CY})">'
    s=new(); s.raw(T); s.raw(f'<circle cx="{CX}" cy="{CY}" r="196" fill="#08090A"/>'); lattice(s,gain=1.95); s.raw('</g>'); L['steel']=s
    s=new(); s.raw(T); rim(s); s.raw('</g>'); L['rim']=s
    s=new(); s.raw(T); pupil(s,56,collar=7); s.raw('</g>'); L['pupil']=s
    s=mark_b(0); i=[k for k,x in enumerate(s.b) if 'filter="url(#' in x][0]; s.b=s.b[i:-5]; L['pocket']=s
    s=new(); brow(s); L['brow']=s
    return L

def mark_c(small=0):
    """Folder inside folder inside folder, each turned a little, down to the pupil: the tower's twist with order in it."""
    s=Svg(); c=s.clip(UNDER); s.raw(f'<g clip-path="url(#{c})">')
    n={0:9,1:6,2:3}[small]; turn={0:10.5,1:14,2:20}[small]; W,H=404,330; y0=228
    def folder(w,h,a,cx,cy,r,grow=0):
        # a folder's outline with its tab, corners rounded, as points
        x0,x1=-w/2-grow,w/2+grow; t0,t1=-h/2-grow,h/2+grow; th=h*.15
        P=[(x0,t1),(x0,t0+th),(x1-w*.50,t0+th),(x1-w*.42,t0),(x1,t0),(x1,t1)]
        R=[r,r*.8,r*.55,r*.55,r*.8,r]; out=[]
        for i,(px,py) in enumerate(P):
            ax,ay=P[i-1]; bx,by=P[(i+1)%6]; la=math.hypot(ax-px,ay-py); lb=math.hypot(bx-px,by-py); q=min(R[i],la*.45,lb*.45)
            s0=(px+(ax-px)/la*q,py+(ay-py)/la*q); s1=(px+(bx-px)/lb*q,py+(by-py)/lb*q)
            for k in range(25):
                z=k/24; out.append(((1-z)**2*s0[0]+2*z*(1-z)*px+z*z*s1[0],(1-z)**2*s0[1]+2*z*(1-z)*py+z*z*s1[1]))
        ca,sa=math.cos(math.radians(a)),math.sin(math.radians(a))
        return [(cx+x*ca-y*sa,cy+x*sa+y*ca) for x,y in out]
    k={0:.805,1:.735,2:.60}[small]; sc=1; a=0; prev=None
    for i in range(n):
        w,h=W*sc,(H*sc if i else 410); cx=CX+(208.5-CX)*(1-i/n); cy=(y0-41) if i==0 else CY+6+46*sc
        th={0:max(3.4,11*sc),1:max(6,19*sc),2:max(15,30*sc)}[small]
        o=folder(w,h,a,cx,cy,30*sc+3); inn=folder(w-2*th,h-2*th,a,cx,cy,24*sc+2)
        # the floor of this folder, darker the deeper it is
        s.poly(o,ramp(.17-.10*i/n))
        m=len(o)
        for j in range(m):
            p,q,r1,r2=o[j],o[(j+1)%m],inn[(j+1)%m],inn[j]
            x,y=(p[0]+q[0])/2,(p[1]+q[1])/2; ex,ey=q[0]-p[0],q[1]-p[1]; l=math.hypot(ex,ey) or 1
            nx,ny=ey/l,-ex/l
            f=.5+.5*(nx*LX+ny*LY)          # which way this side of the frame faces
            t=(.34+.66*f)*(.46+.54*lit(x,y,205))*(.50+.50*shade(x,y))*1.15
            if l<.01: continue
            mid1=((p[0]*.55+r2[0]*.45),(p[1]*.55+r2[1]*.45)); mid2=((q[0]*.55+r1[0]*.45),(q[1]*.55+r1[1]*.45))
            s.poly([p,q,mid2,mid1],ramp(t*1.12),f'stroke="{ramp(t*1.12)}" stroke-width=".35"'); s.poly([mid1,mid2,r1,r2],ramp(t*.46),f'stroke="{ramp(t*.46)}" stroke-width=".35"')
        # the shadow the frame throws inwards
        cl=s.clip('<path d="M'+'L'.join(f'{x:.2f} {y:.2f}' for x,y in inn)+'Z"/>'); bl=s.blur(max(1.5,8*sc))
        s.raw(f'<g clip-path="url(#{cl})"><path d="M'+'L'.join(f'{x:.2f} {y:.2f}' for x,y in inn)+f'Z" fill="none" stroke="#000" stroke-width="{16*sc:.1f}" opacity=".7" filter="url(#{bl})"/></g>')
        sc*=(k if i else {0:.74,1:.70,2:.62}[small]); a+=turn
    pupil(s,{0:42,1:46,2:58}[small],cx=CX+.5,cy=CY+4,collar={0:6,1:9,2:14}[small]); s.raw('</g>'); brow(s); return s
MARKS=dict(a=mark_a,b=mark_b,c=mark_c)
def full(s,pad=0,bg=None): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{-pad} {-pad} {417.03+2*pad} {402+2*pad}">'+(f'<rect x="{-pad}" y="{-pad}" width="100%" height="100%" fill="{bg}"/>' if bg else '')+s.inner()+'</svg>'

OWL=['M44.1 88.2C19.74 88.2 0 68.46 0 44.1C0 19.74 19.74 0 44.1 0C68.46 0 88.2 19.74 88.2 44.1C88.2 68.46 68.46 88.2 44.1 88.2ZM44.1 74.06C60.65 74.06 74.06 60.65 74.06 44.1C74.06 27.55 60.65 14.14 44.1 14.14C27.55 14.14 14.14 27.55 14.14 44.1C14.14 60.65 27.55 74.06 44.1 74.06Z','M135.77 2.1L152.35 2.1L166.66 64.53L178.91 2.1L192.33 2.1L175.85 86.1L158.1 86.1L144.06 24.85L130.02 86.1L112.27 86.1L95.79 2.1L109.21 2.1L121.46 64.53L135.77 2.1Z','M219.24 72.24L250.17 72.24L253.88 86.1L205.38 86.1L205.38 2.1L219.24 2.1L219.24 72.24Z']
FILE=['M315.12 15.68L277.2 15.68L277.2 36.54L306.45 36.54L309.97 49.71L277.2 49.71L277.2 86.1L263.34 86.1L263.34 2.1L311.49 2.1Z','M325.4 2.1H339.26V86.1H325.4Z','M372.86 72.24L403.79 72.24L407.5 86.1L359 86.1L359 2.1L372.86 2.1Z','M468.74 15.68L430.82 15.68L430.82 36.54L460.07 36.54L463.59 49.71L430.82 49.71L430.82 72.52L466.86 72.52L470.5 86.1L416.96 86.1L416.96 2.1L465.11 2.1Z']
WW=470.5
def word(x,y,w,a='#F2F3F4',b='#8E959D'):
    k=w/WW; return f'<g transform="translate({x} {y}) scale({k})">'+''.join(f'<path d="{d}" fill="{a}"/>' for d in OWL)+''.join(f'<path d="{d}" fill="{b}"/>' for d in FILE)+'</g>'
import re
uid=[0]
def place(svg,x,y,w):   # ids are made unique so that several marks can share one drawing
    uid[0]+=1; u=f'u{uid[0]}_'; t=svg.inner(); t=re.sub(r'id="',f'id="{u}',t); t=t.replace('url(#',f'url(#{u}'); k=w/417.03
    return f'<g transform="translate({x} {y}) scale({k})">{t}</g>'
def icon(svg,x,y,q,part=.74,r=.24):
    uid[0]+=1; g=f'bg{uid[0]}'; w=q*part
    return (f'<defs><linearGradient id="{g}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1D1F22"/><stop offset="1" stop-color="#0C0D0E"/></linearGradient></defs>'
      f'<rect x="{x}" y="{y}" width="{q}" height="{q}" rx="{q*r}" fill="url(#{g})" stroke="#33373C" stroke-width="{max(.6,q*.004)}"/>'+place(svg,x+(q-w)/2,y+(q-w*.955)/2-q*.012,w))
