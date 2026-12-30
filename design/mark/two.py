"""The chosen mark, number 2: every size of it, its one-colour form, and the pieces that move."""
from vid import *
import base
def mark(small=0):
    if small<=1: return mark_2(small)
    s=Svg(); tip=413; ym=201
    if small==2:   # about 24 to 60 px: the play sign in heavy steel, the eye reduced to its ring and pupil
        wA,wB=70,17; s.n+=1; k='c%d'%s.n
        s.d.append(f'<clipPath id="{k}"><path d="M0 {wA-4}L{tip} {ym-10+wB-6}V{ym+10-wB+6}L0 {402-wA+4}Z"/></clipPath>')
        g=s.grad(0,40,0,370,[(0,'#5A6068'),(.45,'#C8CCD1'),(.7,'#F4F5F7'),(1,'#848A92')])
        s.raw(f'<g clip-path="url(#{k})"><rect width="420" height="402" fill="#0B0C0D"/><rect width="44" height="402" fill="{g}"/>')
        cx,cy=158,201; s.raw(f'<circle cx="{cx}" cy="{cy}" r="97" fill="#0B0C0D"/>')
        n=180
        for i in range(n):
            a,b=2*math.pi*i/n,2*math.pi*(i+1.6)/n; m=(a+b)/2; t=.52+.48*(.5+.5*math.cos(m-math.radians(50)))
            s.poly([(cx+q*math.cos(z),cy+q*math.sin(z)) for q,z in ((76,a),(97,a),(97,b),(76,b))],ramp(t))
        s.raw(f'<circle cx="{cx}" cy="{cy}" r="54" fill="#50565E"/><circle cx="{cx}" cy="{cy}" r="46" fill="#050506"/>'); s.raw('</g>')
        glint(s,cx,cy,62)
        beam(s,(0,402),(tip,ym+10),wA,wB,-1,.86,cap=(0,0)); beam(s,(0,0),(tip,ym-10),wA,wB,1,1,cap=(0,0)); return s
    # below that: one steel play sign with a pupil in it
    P=[(6,8),(6,394),(410,214),(414,201),(410,188)]
    g=s.grad(0,0,120,402,[(0,'#FFFFFF'),(.5,'#D9DCE0'),(1,'#A5ABB2')]); s.path('M14 6Q2 0 2 16V386Q2 402 14 396L404 212Q420 201 404 190Z',g)
    s.raw('<circle cx="142" cy="201" r="78" fill="#0B0C0D"/>'); s.raw('<circle cx="116" cy="173" r="20" fill="#fff"/>'); return s
def mono(fill='#fff',detail=True):
    """one colour, no light: for the notification, the themed icon and stamps"""
    s=Svg(); s.n+=1; k='m%d'%s.n; w=26 if detail else 32
    s.d.append(f'<mask id="{k}"><rect width="420" height="402" fill="#000"/><path d="M0 0L417 191V211L0 402Z" fill="#fff"/><path d="M44 78L330 201L44 324Z" fill="#000"/><path d="M0 {60 if detail else 64}" fill="none"/>'
      +f'<circle cx="142" cy="201" r="96" fill="#000"/><circle cx="142" cy="201" r="82" fill="#fff"/><circle cx="142" cy="201" r="{82-w*.72:.0f}" fill="#000"/><circle cx="142" cy="201" r="44" fill="#fff"/><circle cx="126" cy="184" r="13" fill="#000"/></mask>')
    s.raw(f'<rect width="420" height="402" fill="{fill}" mask="url(#{k})"/>'); return s
def part(name):
    """the moving pieces, all on the mark's own canvas"""
    s=Svg(); wA,wB=58,9; ex,ey,q=165,201,.735
    if name=='up': beam(s,(0,0),(417,191),wA,wB,1)
    if name=='down': beam(s,(0,402),(417,211),wA,wB,-1,.80)
    if name=='post':
        g=s.grad(0,40,0,370,[(0,'#1B1D20'),(.35,'#6B727A'),(.62,'#C8CCD1'),(.8,'#8A9098'),(1,'#33373C')]); s.raw(f'<rect x="0" y="0" width="27" height="402" fill="{g}"/><rect x="27" y="0" width="8.6" height="402" fill="#17191B"/><rect width="2.4" height="402" fill="#fff" opacity=".45"/>')
    if name in('steel','rim','pupil'):
        s.raw(f'<g transform="translate({ex} {ey}) scale({q}) translate({-CX} {-CY})">'); old=base.brow_y; base.brow_y=lambda x:-60
        if name=='steel': s.raw(f'<circle cx="{CX}" cy="{CY}" r="190" fill="#08090A"/>'); lattice(s,gain=1.5)
        if name=='rim': rim(s)
        if name=='pupil': pupil(s,56,collar=7)
        base.brow_y=old; s.raw('</g>')
    return s
if __name__=='__main__':
    b='<rect width="1500" height="900" fill="#0E0F10"/><rect y="600" width="1500" height="300" fill="#F2F3F4"/>'
    for k,(q,z) in enumerate(((256,0),(256,1),(256,2),(256,3))): b+=icon(mark(z),30+k*290,30,q,.72)
    x=30
    for q,z in ((96,1),(72,1),(60,2),(48,2),(40,2),(32,2),(24,3),(20,3),(16,3)):
        b+=icon(mark(z),x,340,q,.80); b+=place(mark(z),x,470,q); x+=q+30
    b+=place(mono('#fff'),1230,60,200)+place(mono('#fff'),1230,300,48)+place(mono('#fff'),1300,300,24)
    x=30
    for q,z in ((96,1),(48,2),(32,2),(24,3),(16,3)): b+=icon(mark(z),x,640,q,.80); x+=q+30
    b+=place(mono('#0E0F10'),700,640,200)
    open('t2.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1500 900">{b}</svg>'); subprocess.run(['rsvg-convert','-w','1500','t2.svg','-o','t2.png'],check=True)
