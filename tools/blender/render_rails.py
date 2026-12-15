import bpy,sys,math,mathutils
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
        base=0.05+0.2*v
        r,g,b=base*0.8,base*0.85,base*1.2
        for (cu,cv,hu,hv,gain,col) in ((0.30,0.80,0.10,0.10,14,(1,0.97,0.95)),(0.68,0.62,0.02,0.22,10,(0.85,0.9,1)),(0.92,0.70,0.05,0.12,7,(1,0.8,0.6)),(0.5,0.9,0.18,0.04,5,(1,1,1)),(0.05,0.55,0.03,0.2,6,(0.7,0.8,1))):
            du=abs(u-cu); dv=abs(v-cv)
            if du<hu and dv<hv:
                f=min(1,(hu-du)/(hu*0.25))*min(1,(hv-dv)/(hv*0.25))
                r+=gain*f*col[0]; g+=gain*f*col[1]; b+=gain*f*col[2]
        i=(y*W+x)*4; px[i]=r;px[i+1]=g;px[i+2]=b;px[i+3]=1
img.pixels=px; tex.image=img
bg=nt.nodes.new('ShaderNodeBackground'); o=nt.nodes.new('ShaderNodeOutputWorld')
nt.links.new(tex.outputs[0],bg.inputs[0]); nt.links.new(bg.outputs[0],o.inputs[0])
def steel(name,rough,base=(0.78,0.8,0.85,1)):
    m=bpy.data.materials.new(name); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=base; b.inputs['Metallic'].default_value=1.0; b.inputs['Roughness'].default_value=rough
    return m
wire_m=steel('wire',0.10); tie_m=steel('tie',0.28,(0.45,0.47,0.52,1)); post_m=steel('post',0.2)

def build(sag, wave):
    """Two parallel steel wires along X in a gentle curve, with ties and end posts. Length 1."""
    pts=[]; N=48
    def zy(t): return (wave*math.sin(t*math.pi*2)*0.5, sag*(t-0.5)**2*-4+sag)  # lateral wiggle, rise
    for gap in (-0.055,0.055):
        cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='3D'; cu.bevel_depth=0.0085; cu.bevel_resolution=6
        sp=cu.splines.new('POLY'); sp.points.add(N)
        for i in range(N+1):
            t=i/N; lat,h=zy(t)
            sp.points[i].co=((t-0.5), gap+lat*0.07, 0.06+0.0*h,1)
        ob=bpy.data.objects.new('wire',cu); sc.collection.objects.link(ob); ob.data.materials.append(wire_m)
    # ties: short cross bars under the wires, with a little peg down to the ground
    for k in range(1,12):
        t=k/12; lat,h=zy(t)
        bpy.ops.mesh.primitive_cylinder_add(radius=0.006,depth=0.14,vertices=16,rotation=(math.pi/2,0,0),location=(t-0.5,lat*0.07,0.052))
        bpy.context.object.data.materials.append(tie_m); bpy.ops.object.shade_smooth()
        bpy.ops.mesh.primitive_cylinder_add(radius=0.007,depth=0.05,vertices=12,location=(t-0.5,lat*0.07,0.028))
        bpy.context.object.data.materials.append(tie_m); bpy.ops.object.shade_smooth()
    # end posts: small steel balls where the wires stop
    for x in (-0.5,0.5):
        for gap in (-0.055,0.055):
            bpy.ops.mesh.primitive_uv_sphere_add(radius=0.014,segments=24,ring_count=12,location=(x,gap,0.06))
            bpy.context.object.data.materials.append(post_m); bpy.ops.object.shade_smooth()
def shoot(name,res=(1536,320)):
    cam_d=bpy.data.cameras.new('cam'); cam_d.type='ORTHO'; cam_d.ortho_scale=1.25
    cam=bpy.data.objects.new('cam',cam_d); sc.collection.objects.link(cam); sc.camera=cam
    el=math.radians(40); d=6
    cam.location=(0,-d*math.cos(el),d*math.sin(el))
    cam.rotation_euler=(mathutils.Vector((0,0,0.04))-cam.location).to_track_quat('-Z','Y').to_euler()
    sc.render.resolution_x,sc.render.resolution_y=res
    sc.render.filepath=f'{out}/{name}.png'
    bpy.ops.render.render(write_still=True); print('RENDERED',name)
    bpy.data.objects.remove(cam,do_unlink=True)
def clear():
    for o in list(bpy.data.objects): bpy.data.objects.remove(o,do_unlink=True)
build(0.0,1.0); shoot('rail_a'); clear()
build(0.0,-1.0); shoot('rail_b'); clear()
