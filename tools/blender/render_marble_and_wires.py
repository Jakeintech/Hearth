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
sc.cycles.samples=256; sc.cycles.use_denoising=True; sc.cycles.max_bounces=10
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
ld=bpy.data.lights.new('key','AREA'); ld.energy=700; ld.size=2.5
lo=bpy.data.objects.new('key',ld); sc.collection.objects.link(lo); lo.location=(-2.5,-1.8,4.0)
lo.rotation_euler=(mathutils.Vector((0,0,0))-lo.location).to_track_quat('-Z','Y').to_euler()

def mat(name,base,rough,metal=1.0,coat=0.0):
    m=bpy.data.materials.new(name); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=base; b.inputs['Metallic'].default_value=metal; b.inputs['Roughness'].default_value=rough
    b.inputs['Coat Weight'].default_value=coat
    return m
wire_m=mat('wire',(0.62,0.64,0.72,1),0.18)
nail_m=mat('nail',(0.55,0.57,0.63,1),0.25)

def cam_setup(scale,res):
    cam_d=bpy.data.cameras.new('cam'); cam_d.type='ORTHO'; cam_d.ortho_scale=scale
    cam=bpy.data.objects.new('cam',cam_d); sc.collection.objects.link(cam); sc.camera=cam
    el=math.radians(42); d=8
    cam.location=(0,-d*math.cos(el),d*math.sin(el))
    cam.rotation_euler=(mathutils.Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler()
    sc.render.resolution_x,sc.render.resolution_y=res
    return cam

# ---------------- marble: red with a white band, like the reference ----------------
def marble():
    for o in list(bpy.data.objects):
        if o.type in ('MESH','CURVE'): bpy.data.objects.remove(o,do_unlink=True)
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.15,segments=96,ring_count=48)
    ob=bpy.context.object; ob.name='marble'; bpy.ops.object.shade_smooth()
    # tilt so the band reads as a diagonal stripe
    el=math.radians(42)
    view=mathutils.Vector((0,math.cos(el),-math.sin(el)))
    axis=mathutils.Quaternion(view,math.radians(-32))@mathutils.Vector((1,0,0))
    ob.rotation_mode='QUATERNION'; ob.rotation_quaternion=mathutils.Vector((0,0,1)).rotation_difference(axis)
    m=bpy.data.materials.new('marble'); m.use_nodes=True; nt=m.node_tree
    b=nt.nodes['Principled BSDF']
    tc=nt.nodes.new('ShaderNodeTexCoord'); sep=nt.nodes.new('ShaderNodeSeparateXYZ')
    ab=nt.nodes.new('ShaderNodeMath'); ab.operation='ABSOLUTE'
    lt=nt.nodes.new('ShaderNodeMath'); lt.operation='LESS_THAN'; lt.inputs[1].default_value=0.04
    mix=nt.nodes.new('ShaderNodeMix'); mix.data_type='RGBA'
    mix.inputs[6].default_value=(0.30,0.004,0.004,1); mix.inputs[7].default_value=(0.97,0.96,0.94,1)
    nt.links.new(tc.outputs['Object'],sep.inputs[0]); nt.links.new(sep.outputs['Z'],ab.inputs[0]); nt.links.new(ab.outputs[0],lt.inputs[0])
    nt.links.new(lt.outputs[0],mix.inputs[0]); nt.links.new(mix.outputs[2],b.inputs['Base Color'])
    b.inputs['Roughness'].default_value=0.12; b.inputs['Coat Weight'].default_value=1.0; b.inputs['Coat Roughness'].default_value=0.03
    b.inputs['Specular IOR Level'].default_value=0.6
    ob.data.materials.append(m)
    cam_setup(0.5,(512,512))
    sc.render.filepath=f'{out}/marble_rw.png'; bpy.ops.render.render(write_still=True); print('RENDERED marble')
    bpy.data.objects.remove(bpy.data.objects['cam'],do_unlink=True)

# ---------------- rail: two hairline wires on the floor, thin stakes, as in the reference ----------------
L=1.3
def lat(t): return 0.10*math.sin(t*math.pi*1.4+0.3)         # gentle plan curve
def zf(t): return 0.03+0.05*(1-t)                            # barely off the floor, a little higher at the start
def P(t,side=0.0):
    return mathutils.Vector(((t-0.5)*L, lat(t)+side*0.052, zf(t)))
def rail(theta):
    for o in list(bpy.data.objects):
        if o.type in ('MESH','CURVE'): bpy.data.objects.remove(o,do_unlink=True)
    root=bpy.data.objects.new('track',None); sc.collection.objects.link(root)
    N=120
    for side in (-1,1):
        cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='3D'; cu.bevel_depth=0.0075; cu.bevel_resolution=8
        sp=cu.splines.new('POLY'); sp.points.add(N)
        for i in range(N+1):
            p=P(i/N,side); sp.points[i].co=(p.x,p.y,p.z,1)
        ob=bpy.data.objects.new('wire',cu); sc.collection.objects.link(ob); ob.data.materials.append(wire_m); ob.parent=root
    # a few thin stakes leaning out, with tiny heads: the nails that hold the wire to the floor
    for t,sd,lean in ((0.12,1,0.5),(0.38,-1,-0.5),(0.62,1,0.5),(0.86,-1,-0.5)):
        c=P(t,sd)
        bpy.ops.mesh.primitive_cylinder_add(radius=0.0055,depth=0.17,vertices=12,location=(c.x+lean*0.03,c.y+sd*0.02,c.z-0.0),rotation=(0,math.radians(28)*(1 if lean>0 else -1),math.radians(25)))
        nb=bpy.context.object; nb.data.materials.append(nail_m); bpy.ops.object.shade_smooth(); nb.parent=root
        bpy.ops.mesh.primitive_uv_sphere_add(radius=0.012,segments=16,ring_count=8,location=(c.x+lean*0.03+math.sin(math.radians(28))*0.085*(1 if lean>0 else -1),c.y+sd*0.02,c.z+0.075))
        hd=bpy.context.object; hd.data.materials.append(nail_m); bpy.ops.object.shade_smooth(); hd.parent=root
        # a tiny tie across both wires where the nail stands
        bpy.ops.mesh.primitive_cylinder_add(radius=0.0035,depth=0.12,vertices=10,location=(c.x,P(t,0).y,c.z-0.004),rotation=(math.pi/2,0,0))
        tb=bpy.context.object; tb.data.materials.append(nail_m); tb.parent=root
    root.rotation_euler=(0,0,math.radians(-theta))
    return root
cam=cam_setup(2.6,(2048,1280))
RES=(2048,1280)
manifest={}
marble()
cam=cam_setup(2.6,(2048,1280))
for theta in (16,38,60):
    root=rail(theta)
    bpy.context.view_layer.update()
    def px(v):
        co=world_to_camera_view(sc,cam,root.matrix_world@v)
        return [co.x*RES[0],(1-co.y)*RES[1]]
    manifest[f'rail_{theta}']={'start':px(P(0.0)),'end':px(P(1.0)),'size':list(RES)}
    sc.render.filepath=f'{out}/rail_{theta}.png'; bpy.ops.render.render(write_still=True); print('RENDERED',theta)
json.dump(manifest,open(f'{out}/manifest.json','w'),indent=1)
