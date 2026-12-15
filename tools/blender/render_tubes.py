import bpy,sys,math,mathutils,bmesh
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
sc.cycles.samples=192; sc.cycles.use_denoising=True; sc.cycles.max_bounces=12
sc.render.film_transparent=True
sc.render.image_settings.file_format='PNG'; sc.render.image_settings.color_mode='RGBA'
sc.view_settings.view_transform='Standard'
# world: dark studio with softboxes (same as the pad studio)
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
        base=0.03+0.18*v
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

def mat(name,base,rough,metal=0,coat=0,emit=0,ecol=(1,1,1,1),alpha=1.0):
    m=bpy.data.materials.new(name); m.use_nodes=True
    b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=base; b.inputs['Roughness'].default_value=rough
    b.inputs['Metallic'].default_value=metal; b.inputs['Coat Weight'].default_value=coat
    b.inputs['Alpha'].default_value=alpha
    b.inputs['Emission Color'].default_value=ecol; b.inputs['Emission Strength'].default_value=emit
    return m
def tube(lit):
    pass
    objs=[]
    R=0.16; L=1.0; T=0.018
    # shell: a cylinder with no end caps, thickened, bevelled
    bpy.ops.mesh.primitive_cylinder_add(radius=R,depth=L,vertices=96,end_fill_type='NOTHING',rotation=(0,math.pi/2,0))
    shell=bpy.context.object; shell.name='shell'
    s=shell.modifiers.new('s','SOLIDIFY'); s.thickness=T; s.offset=0
    bv=shell.modifiers.new('b','BEVEL'); bv.width=0.006; bv.segments=3
    bpy.ops.object.shade_smooth()
    shell.data.materials.append(mat('shell',(1,1,1,1),0.10,0,1.0,emit=0.22,alpha=0.7) if lit else mat('shell',(0.025,0.027,0.035,1),0.12,0,1.0))
    if lit: shell.active_material.blend_method='BLEND' if hasattr(shell.active_material,'blend_method') else None
    objs.append(shell)
    # the glowing inside: a sleeve just inside the wall and a cap at the far end
    bpy.ops.mesh.primitive_cylinder_add(radius=R-T*0.9,depth=L*0.98,vertices=96,end_fill_type='NGON',rotation=(0,math.pi/2,0),location=(0,0,0))
    inner=bpy.context.object; inner.name='inner'
    bpy.ops.object.shade_smooth()
    if lit: inner.data.materials.append(mat('inner',(1,1,1,1),0.3,0,emit=1.5))
    else: inner.data.materials.append(mat('inner',(0.012,0.012,0.016,1),0.5))
    objs.append(inner)
    return objs
def shoot(name,lit,res=(1024,512)):
    for o in list(bpy.data.objects):
        if o.type=='MESH': bpy.data.objects.remove(o,do_unlink=True)
    tube(lit)
    # ground shadow catcher is not wanted: transparent background
    cam_d=bpy.data.cameras.new('cam'); cam_d.type='ORTHO'; cam_d.ortho_scale=1.6
    cam=bpy.data.objects.new('cam',cam_d); sc.collection.objects.link(cam); sc.camera=cam
    az=math.radians(-28); el=math.radians(42); d=6
    cam.location=(d*math.cos(el)*math.sin(az)*-1, -d*math.cos(el)*math.cos(az), d*math.sin(el))
    cam.rotation_euler=(mathutils.Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler()
    sc.render.resolution_x,sc.render.resolution_y=res
    sc.render.filepath=f'{out}/{name}.png'
    bpy.ops.render.render(write_still=True); print('RENDERED',name)
    bpy.data.objects.remove(cam,do_unlink=True)
shoot('tube_dark',False)
GLOW=True
def glowpass():
    for o in list(bpy.data.objects):
        if o.type=='MESH': bpy.data.objects.remove(o,do_unlink=True)
    R=0.16;L=1.0;T=0.018
    bpy.ops.mesh.primitive_cylinder_add(radius=R-T*0.5,depth=L*0.98,vertices=96,end_fill_type='NGON',rotation=(0,math.pi/2,0))
    inner=bpy.context.object; bpy.ops.object.shade_smooth()
    m=bpy.data.materials.new('glow'); m.use_nodes=True; nt=m.node_tree; nt.nodes.clear()
    tc=nt.nodes.new('ShaderNodeTexCoord'); sep=nt.nodes.new('ShaderNodeSeparateXYZ')
    ramp=nt.nodes.new('ShaderNodeValToRGB'); em=nt.nodes.new('ShaderNodeEmission'); outn=nt.nodes.new('ShaderNodeOutputMaterial')
    nt.links.new(tc.outputs['Object'],sep.inputs[0]); nt.links.new(sep.outputs['X'],ramp.inputs[0])
    ramp.color_ramp.elements[0].position=-0.45; ramp.color_ramp.elements[0].color=(0.18,0.18,0.18,1)
    ramp.color_ramp.elements[1].position=0.49; ramp.color_ramp.elements[1].color=(1,1,1,1)
    nt.links.new(ramp.outputs[0],em.inputs['Color']); em.inputs['Strength'].default_value=1.0
    nt.links.new(em.outputs[0],outn.inputs['Surface'])
    inner.data.materials.append(m)
    # black world: only the glow
    wn=bpy.data.worlds['w'].node_tree; 
    for n in wn.nodes:
        if n.type=='BACKGROUND': n.inputs[1].default_value=0.0
    cam_d=bpy.data.cameras.new('cam2'); cam_d.type='ORTHO'; cam_d.ortho_scale=1.6
    cam=bpy.data.objects.new('cam2',cam_d); sc.collection.objects.link(cam); sc.camera=cam
    az=math.radians(-28); el=math.radians(42); d=6
    cam.location=(d*math.cos(el)*math.sin(az)*-1, -d*math.cos(el)*math.cos(az), d*math.sin(el))
    cam.rotation_euler=(mathutils.Vector((0,0,0))-cam.location).to_track_quat('-Z','Y').to_euler()
    sc.render.resolution_x,sc.render.resolution_y=(1024,512)
    sc.render.filepath=f'{out}/tube_glow.png'
    bpy.ops.render.render(write_still=True); print('RENDERED glow')
glowpass()
