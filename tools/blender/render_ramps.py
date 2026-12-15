import bpy,sys,math,mathutils,json
from bpy_extras.object_utils import world_to_camera_view
src,out=sys.argv[-2],sys.argv[-1]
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

def classify(ob):
    """Split the kit's single palette material into the walls (body) and the run the marble rides (floor), by the palette colour each face samples."""
    me=ob.data
    old=me.materials[0]
    img=None
    for n in old.node_tree.nodes:
        if n.type=='TEX_IMAGE': img=n.image
    iw,ih=img.size; pix=list(img.pixels)
    uv=me.uv_layers.active.data
    me.materials.clear(); me.materials.append(body_m); me.materials.append(floor_m)
    floor_verts=[]
    for poly in me.polygons:
        u=sum(uv[i].uv.x for i in poly.loop_indices)/len(poly.loop_indices); v=sum(uv[i].uv.y for i in poly.loop_indices)/len(poly.loop_indices)
        x=min(iw-1,max(0,int(u*iw))); y=min(ih-1,max(0,int(v*ih))); k=(y*iw+x)*4
        r,g,b=pix[k],pix[k+1],pix[k+2]
        is_floor = r>b+0.15   # orange vs purple
        poly.material_index=1 if is_floor else 0
        if is_floor:
            for vi in poly.vertices: floor_verts.append(me.vertices[vi].co.copy())
    return floor_verts

def end_points(fv):
    ys=[v.y for v in fv]; lo,hi=min(ys),max(ys)
    A=[v for v in fv if v.y<lo+0.18]; B=[v for v in fv if v.y>hi-0.18]
    pa=sum(A,mathutils.Vector())/len(A); pb=sum(B,mathutils.Vector())/len(B)
    return pa,pb

manifest={}
for theta in (24,46,68):
    for o in list(bpy.data.objects):
        if o.type=='MESH': bpy.data.objects.remove(o,do_unlink=True)
    bpy.ops.import_scene.gltf(filepath=f'{src}/ramp-long-a.glb')
    ob=[o for o in bpy.data.objects if o.type=='MESH'][0]
    # bake the importer's transform so the mesh is in world axes
    ob.select_set(True); bpy.context.view_layer.objects.active=ob
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    fv=classify(ob)
    pa,pb=end_points(fv)
    hi,lo=(pa,pb) if pa.z>pb.z else (pb,pa)
    # centre the model on the middle of its run, and turn it so the run goes down and to the right on screen
    mid=(hi+lo)/2
    for v in ob.data.vertices: v.co-=mid
    hi-=mid; lo-=mid
    d=lo-hi; ang=math.atan2(-math.sin(math.radians(theta)),math.cos(math.radians(theta)))-math.atan2(d.y,d.x)
    ob.rotation_mode='XYZ'; ob.rotation_euler=(0,0,ang)
    bpy.context.view_layer.update()
    M=ob.matrix_world
    def pxp(v):
        co=world_to_camera_view(sc,cam,M@v); return [co.x*RES[0],(1-co.y)*RES[1]]
    manifest[f'ramp_{theta}']={'start':pxp(hi),'end':pxp(lo),'size':list(RES)}
    bgnode.inputs[1].default_value=1.0
    sc.render.filepath=f'{out}/ramp_{theta}.png'; bpy.ops.render.render(write_still=True)
    # glow pass: only the run lights, walls stay dark, no world light
    bgnode.inputs[1].default_value=0.0
    ob.data.materials[0]=glow_body; ob.data.materials[1]=glow_floor
    sc.render.filepath=f'{out}/ramp_{theta}_glow.png'; bpy.ops.render.render(write_still=True)
    print('RENDERED',theta)
json.dump(manifest,open(f'{out}/manifest.json','w'),indent=1)
