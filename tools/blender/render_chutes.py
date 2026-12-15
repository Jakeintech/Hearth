import bpy,sys,math,mathutils,json
from bpy_extras.object_utils import world_to_camera_view
out=sys.argv[-1]
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene
sc.render.engine='CYCLES'
try:
    sc.cycles.device='GPU'
    prefs=bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type='METAL'; prefs.get_devices()
    for d in prefs.devices: d.use=True
except Exception as e: print('gpu?',e)
sc.cycles.samples=192; sc.cycles.use_denoising=True; sc.cycles.max_bounces=10
sc.render.film_transparent=True
sc.render.image_settings.file_format='PNG'; sc.render.image_settings.color_mode='RGBA'
sc.view_settings.view_transform='Standard'
w=bpy.data.worlds.new('w'); sc.world=w; w.use_nodes=True
nt=w.node_tree; nt.nodes.clear()
tex=nt.nodes.new('ShaderNodeTexEnvironment')
W,H=1024,512
img=bpy.data.images.new('env',W,H,float_buffer=True)
px=[0.0]*(W*H*4)
for y in range(H):
    v=y/H
    for x in range(W):
        u=x/W
        base=0.04+0.16*v
        r,g,b=base*0.8,base*0.85,base*1.2
        for (cu,cv,hu,hv,gain,col) in ((0.30,0.80,0.10,0.10,12,(1,0.97,0.95)),(0.68,0.62,0.02,0.22,9,(0.85,0.9,1)),(0.92,0.70,0.05,0.12,6,(1,0.8,0.6)),(0.5,0.9,0.18,0.04,4,(1,1,1))):
            du=abs(u-cu); dv=abs(v-cv)
            if du<hu and dv<hv:
                f=min(1,(hu-du)/(hu*0.25))*min(1,(hv-dv)/(hv*0.25))
                r+=gain*f*col[0]; g+=gain*f*col[1]; b+=gain*f*col[2]
        i=(y*W+x)*4; px[i]=r;px[i+1]=g;px[i+2]=b;px[i+3]=1
img.pixels=px; tex.image=img
bg=nt.nodes.new('ShaderNodeBackground'); o=nt.nodes.new('ShaderNodeOutputWorld')
nt.links.new(tex.outputs[0],bg.inputs[0]); nt.links.new(bg.outputs[0],o.inputs[0])
bgnode=bg

def mat(name,base,rough,metal,coat=0.0):
    m=bpy.data.materials.new(name); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=base; b.inputs['Metallic'].default_value=metal; b.inputs['Roughness'].default_value=rough
    b.inputs['Coat Weight'].default_value=coat
    return m
body_m=mat('body',(0.03,0.032,0.042,1),0.30,0.0,0.35)       # the same black glass as the tubes
floor_m=mat('floor',(0.14,0.15,0.19,1),0.22,0.6,0.5)        # a lighter satin steel for the run the marble rides
def emit_mat(name,val):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree; nt.nodes.clear()
    e=nt.nodes.new('ShaderNodeEmission'); e.inputs['Color'].default_value=(val,val,val,1); e.inputs['Strength'].default_value=1.0
    o=nt.nodes.new('ShaderNodeOutputMaterial'); nt.links.new(e.outputs[0],o.inputs['Surface']); return m
glow_floor=emit_mat('gf',1.0); glow_body=emit_mat('gb',0.0)

RES=(1536,1152)
cam_d=bpy.data.cameras.new('cam'); cam_d.type='ORTHO'; cam_d.ortho_scale=3.4
cam=bpy.data.objects.new('cam',cam_d); sc.collection.objects.link(cam); sc.camera=cam
el=math.radians(42); d=10
cam.location=(0,-d*math.cos(el),d*math.sin(el))
cam.rotation_euler=(mathutils.Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler()
sc.render.resolution_x,sc.render.resolution_y=RES

def load():
    for o in list(bpy.data.objects):
        if o.type=='MESH': bpy.data.objects.remove(o,do_unlink=True)
    bpy.ops.import_scene.gltf(filepath=f'{src}/ramp-long-a.glb')
    ms=[o for o in bpy.data.objects if o.type=='MESH']
    return ms


wire_m=mat('wire',(0.72,0.74,0.80,1),0.14,1.0,0.0)   # black polished steel, as on the bingo cage
hoop_m=mat('hoop',(0.55,0.57,0.63,1),0.2,1.0,0.0)
def curve_obj(points,radius,material,parent=None):
    cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='3D'; cu.bevel_depth=radius; cu.bevel_resolution=6
    sp=cu.splines.new('POLY'); sp.points.add(len(points)-1)
    for i,p in enumerate(points): sp.points[i].co=(p.x,p.y,p.z,1)
    ob=bpy.data.objects.new('w',cu); sc.collection.objects.link(ob); ob.data.materials.append(material)
    if parent: ob.parent=parent
    return ob
LEN=2.0; HI=1.0       # run length along X and the height it falls: steep at the top, level at the bottom
WID=0.30              # half width of the trough
def path(t):
    # a quarter-pipe swoop: it starts steep and curves out to run level, so the marble leaves it moving, not stopping
    return mathutils.Vector(((t-0.5)*LEN, 0.0, HI*(1-math.sin(t*math.pi/2))-HI*0.5))
def tangent(t):
    e=0.003; a=path(max(0,t-e)); b=path(min(1,t+e)); return (b-a).normalized()
def at(t,w):
    p=path(t); tg=tangent(t); n=mathutils.Vector((-tg.z,0,tg.x))  # up-ish normal in the XZ plane
    lift=(abs(w)/WID)**2*0.09                                        # the sides curl up: a U section
    return mathutils.Vector((p.x, w, p.z))+n*lift*1.0
manifest={}
cam_d.ortho_scale=3.6
for theta in (24,46,68):
    for o in list(bpy.data.objects):
        if o.type in ('MESH','CURVE','EMPTY'): bpy.data.objects.remove(o,do_unlink=True)
    root=bpy.data.objects.new('chute',None); sc.collection.objects.link(root)
    N=60
    widths=[-WID,-WID*0.66,-WID*0.33,0,WID*0.33,WID*0.66,WID]
    for w in widths:
        curve_obj([at(i/N,w) for i in range(N+1)],0.02,wire_m,root)
    # hoops across the trough every so often, following the U
    for k in range(1,15):
        t=k/15
        pts=[at(t,-WID+2*WID*i/24) for i in range(25)]
        curve_obj(pts,0.016,hoop_m,root)
    # a pair of side rails that stand a little higher, like the guard of the cage's chute
    for sd in (-1,1):
        curve_obj([at(i/N,sd*WID)+mathutils.Vector((0,sd*0.012,0.07)) for i in range(N+1)],0.026,hoop_m,root)
    # two simple legs to the floor
    for t in (0.18,0.62):
        p=path(t)
        for sd in (-1,1):
            curve_obj([mathutils.Vector((p.x,sd*WID*1.05,p.z-0.04)),mathutils.Vector((p.x+0.05*sd,sd*WID*1.3,-HI*0.5-0.55))],0.022,hoop_m,root)
    top=path(0.0)+mathutils.Vector((0,0,0.06)); bot=path(1.0)+mathutils.Vector((0,0,0.06))
    root.rotation_euler=(0,0,math.radians(-theta)*1.0)
    bpy.context.view_layer.update()
    M=root.matrix_world
    def pxp(v):
        co=world_to_camera_view(sc,cam,M@v); return [co.x*RES[0],(1-co.y)*RES[1]]
    manifest[f'chute_{theta}']={'start':pxp(top),'end':pxp(bot),'size':list(RES)}
    bgnode.inputs[1].default_value=1.0
    sc.render.filepath=f'{out}/chute_{theta}.png'; bpy.ops.render.render(write_still=True)
    # glow pass: every wire lights, world dark
    bgnode.inputs[1].default_value=0.0
    for o in bpy.data.objects:
        if o.type=='CURVE':
            o.data.materials[0]=glow_floor
    sc.render.filepath=f'{out}/chute_{theta}_glow.png'; bpy.ops.render.render(write_still=True)
    print('RENDERED',theta)
json.dump(manifest,open(f'{out}/manifest.json','w'),indent=1)
