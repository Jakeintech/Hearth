"""LUMEN in Blender: the acrylic, the light inside it, the marble and the dark room. Used by the scripts beside it."""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import track as T  # noqa: E402

RGB = {  # linear light, full on
    'red': (1, 0.012, 0.01), 'orange': (1, 0.19, 0.008), 'amber': (1, 0.26, 0.004), 'green': (0.03, 1, 0.10), 'cyan': (0.01, 0.62, 1),
    'teal': (0.0, 0.80, 0.72), 'blue': (0.02, 0.09, 1), 'violet': (0.24, 0.03, 1), 'magenta': (1, 0.02, 0.62), 'white': (1, 0.9, 0.78),
}


def args():
    return sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []


def fresh():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.unit_settings.system = 'METRIC'
    s.render.engine = 'CYCLES'
    prefs = bpy.context.preferences.addons['cycles'].preferences
    for kind in ('METAL', 'OPTIX', 'CUDA', 'HIP', 'ONEAPI'):
        try:
            prefs.compute_device_type = kind
        except TypeError:
            continue
        prefs.get_devices()
        if any(d.type == kind for d in prefs.devices):
            for d in prefs.devices:
                d.use = d.type == kind
            s.cycles.device = 'GPU'
            break
    c = s.cycles
    c.use_adaptive_sampling, c.adaptive_threshold = True, 0.015
    c.use_denoising, c.denoiser = True, 'OPENIMAGEDENOISE'
    c.max_bounces, c.transmission_bounces, c.glossy_bounces, c.diffuse_bounces, c.volume_bounces, c.transparent_max_bounces = 20, 16, 8, 4, 1, 16
    c.sample_clamp_indirect, c.blur_glossy = 6, 0.6
    c.caustics_reflective = c.caustics_refractive = True
    # Each channel reaches full on its own, as an LED seen by a camera does: amber burns to yellow, magenta to pink. The
    # film-like transforms wash these colours out long before they are bright.
    s.view_settings.view_transform, s.view_settings.look, s.view_settings.exposure = 'Standard', 'None', -0.55
    s.render.resolution_x, s.render.resolution_y, s.render.fps = 1920, 1080, 24
    s.render.use_persistent_data = True
    return s


# ---- materials --------------------------------------------------------------------------------------------------

def _principled(name, **v):
    m = bpy.data.materials.get(name)
    if m:
        return m
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes['Principled BSDF']
    for k, x in v.items():
        b.inputs[k.replace('_', ' ')].default_value = (*x, 1) if isinstance(x, tuple) else x
    return m


def acrylic(haze=2.6):
    """Clear PMMA. It has no colour of its own: what colours it is light, scattered a little on its way through."""
    m = _principled('LUMEN acrylic', Base_Color=(0.985, 0.99, 0.992), Roughness=0.05, IOR=1.49, Transmission_Weight=1.0)
    nt = m.node_tree
    if 'haze' not in nt.nodes:
        s = nt.nodes.new('ShaderNodeVolumeScatter')
        s.name = 'haze'
        s.inputs['Color'].default_value = (0.97, 0.975, 0.98, 1)
        s.inputs['Density'].default_value = haze
        s.inputs['Anisotropy'].default_value = 0.35
        nt.links.new(s.outputs[0], nt.nodes['Material Output'].inputs['Volume'])
    return m


def etched():
    """The same acrylic where it is frosted on purpose, to let light out: round the strips and under the body."""
    m = _principled('LUMEN acrylic, etched', Base_Color=(0.985, 0.99, 0.992), Roughness=0.28, IOR=1.49, Transmission_Weight=1.0)
    nt = m.node_tree
    if 'haze' not in nt.nodes:
        src = acrylic().node_tree.nodes['haze']
        s = nt.nodes.new('ShaderNodeVolumeScatter')
        s.name = 'haze'
        for k in ('Color', 'Density', 'Anisotropy'):
            s.inputs[k].default_value = src.inputs[k].default_value
        nt.links.new(s.outputs[0], nt.nodes['Material Output'].inputs['Volume'])
    return m


def led():
    """A strip. Each one reads its own colour ('led', linear RGB) and brightness ('level') from its object."""
    m = bpy.data.materials.get('LUMEN strip')
    if m:
        return m
    m = bpy.data.materials.new('LUMEN strip')
    m.use_nodes = True
    nt = m.node_tree
    b = nt.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (0.30, 0.31, 0.33, 1)
    b.inputs['Roughness'].default_value = 0.45

    def attr(name):
        a = nt.nodes.new('ShaderNodeAttribute')
        a.attribute_type, a.attribute_name = 'OBJECT', name
        return a
    col, lev = attr('led'), attr('level')
    # The core runs a little towards white; seen on its edge the strip keeps its full colour.
    face = nt.nodes.new('ShaderNodeLayerWeight')
    face.inputs[0].default_value = 0.35
    core = nt.nodes.new('ShaderNodeMapRange')
    core.inputs['From Min'].default_value, core.inputs['From Max'].default_value = 0.0, 0.7
    core.inputs['To Min'].default_value, core.inputs['To Max'].default_value = 0.07, 0.0
    mix = nt.nodes.new('ShaderNodeMix')
    mix.data_type = 'RGBA'
    mix.inputs['B'].default_value = (1, 1, 1, 1)
    nt.links.new(face.outputs['Facing'], core.inputs[0])
    nt.links.new(core.outputs[0], mix.inputs['Factor'])
    nt.links.new(col.outputs['Color'], mix.inputs['A'])
    nt.links.new(next(o for o in mix.outputs if o.type == 'RGBA'), b.inputs['Emission Color'])
    nt.links.new(lev.outputs['Fac'], b.inputs['Emission Strength'])
    return m


# ---- the kit ----------------------------------------------------------------------------------------------------

def _mesh(name, v, f, n, mats, kind=None):
    me = bpy.data.meshes.new(name)
    me.from_pydata(v.tolist(), [], f)
    for m in mats:
        me.materials.append(m)
    if kind:
        me.polygons.foreach_set('material_index', [1 if k else 0 for k in kind])
    me.polygons.foreach_set('use_smooth', [True] * len(f))
    me.normals_split_custom_set(n.tolist())
    me.update()
    return me


_made = {}


def module_meshes(name, mirror=1):
    """The meshes of a module, made once: [(body, [(strip mesh, side, zone, middle)])] for each span."""
    key = (name, mirror)
    if key not in _made:
        out = []
        zone = 0
        tag = name + ('' if mirror == 1 else ' mirrored')
        for i, sp in enumerate(T.spans(name, mirror)):
            v, f, n, kind = T.body(sp)
            b = _mesh(f'{tag} body {i}', v, f, n, [acrylic(), etched()], kind)
            strips = []
            for a, z in sp.zones():
                mid = sp.at(np.array([(a + z) / 2]))[0][0]
                for side, s in (('L', 1), ('R', -1)):
                    v, f, n = T.strip(sp, s, a, z)
                    strips.append((_mesh(f'{tag} zone {zone:02d}{side}', v, f, n, [led()]), side, zone, mid))
                zone += 1
            out.append((b, strips))
        _made[key] = out
    return _made[key]


def put(collection, name, mirror=1, origin=(0, 0, 0), heading=0.0, tag=None):
    """Adds a module to [collection]. Returns its zones: {zone: [left strip, right strip]}."""
    tag = tag or name
    m = Matrix.Translation(Vector(origin)) @ Matrix.Rotation(heading, 4, 'Z')
    zones = {}
    for i, (b, strips) in enumerate(module_meshes(name, mirror)):
        o = bpy.data.objects.new(f'{tag}/body{i}', b)
        o.matrix_world = m
        collection.objects.link(o)
        for me, side, zone, _ in strips:
            s = bpy.data.objects.new(f'{tag}/zone{zone:02d}{side}', me)
            s.matrix_world = m
            s['led'] = [1.0, 1.0, 1.0]
            s['level'] = 0.0
            s['zone'], s['side'] = zone, side
            collection.objects.link(s)
            zones.setdefault(zone, []).append(s)
    return zones


def light(strips, colour, level):
    c = RGB.get(colour, colour)
    for s in strips:
        s['led'] = [float(x) for x in c]
        s['level'] = float(level)


def collection(name, parent=None):
    c = bpy.data.collections.new(name)
    (parent or bpy.context.scene.collection).children.link(c)
    return c


def support(col, at, floor, radius=0.007):
    """A clear rod from just under a body to the floor, on a small dark foot."""
    x, y, z = at
    h = z + T.BASE - 0.0005 - floor
    if h < 0.03:
        return
    clear = _principled('LUMEN rod', Base_Color=(0.96, 0.97, 0.98), Roughness=0.06, IOR=1.49, Transmission_Weight=1.0)
    foot = _principled('LUMEN foot', Base_Color=(0.02, 0.021, 0.024), Roughness=0.3, Metallic=0.8)
    for r, a, b, m in ((radius, floor + 0.0085, floor + h, clear), (radius * 2.6, floor, floor + 0.008, foot)):
        bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=r, depth=b - a, location=(x, y, (a + b) / 2))
        o = bpy.context.object
        o.data.materials.append(m)
        for p in o.data.polygons:
            p.use_smooth = len(p.vertices) == 4
        for c in o.users_collection:
            c.objects.unlink(o)
        col.objects.link(o)


# ---- the marble -------------------------------------------------------------------------------------------------

def marble(col):
    """Clear glass over a swirl of red and ivory. Returns the empty that turns it."""
    pivot = bpy.data.objects.new('Marble', None)
    col.objects.link(pivot)
    pivot.rotation_mode = 'QUATERNION'
    glass = _principled('LUMEN marble glass', Base_Color=(1, 1, 1), Roughness=0.025, IOR=1.5, Transmission_Weight=1.0)

    def ball(name, r, mat, seg=128):
        bpy.ops.mesh.primitive_uv_sphere_add(segments=seg, ring_count=seg // 2, radius=r)
        o = bpy.context.object
        o.name = name
        o.data.materials.append(mat)
        for p in o.data.polygons:
            p.use_smooth = True
        for c in o.users_collection:
            c.objects.unlink(o)
        col.objects.link(o)
        o.parent = pivot
        return o

    ball('Marble shell', T.R, glass)
    core = bpy.data.materials.get('LUMEN marble swirl')
    if not core:
        core = bpy.data.materials.new('LUMEN marble swirl')
        core.use_nodes = True
        nt = core.node_tree
        b = nt.nodes['Principled BSDF']
        b.inputs['Roughness'].default_value = 0.16
        b.inputs['Subsurface Weight'].default_value = 0.35
        b.inputs['Subsurface Radius'].default_value = (0.012, 0.004, 0.003)
        b.inputs['Subsurface Scale'].default_value = 1.0
        tc = nt.nodes.new('ShaderNodeTexCoord')
        sep = nt.nodes.new('ShaderNodeSeparateXYZ')
        nt.links.new(tc.outputs['Object'], sep.inputs[0])

        def op(kind, a, c=None):
            n = nt.nodes.new('ShaderNodeMath')
            n.operation = kind
            for i, x in enumerate((a, c)):
                if x is None:
                    continue
                if isinstance(x, (int, float)):
                    n.inputs[i].default_value = x
                else:
                    nt.links.new(x, n.inputs[i])
            return n.outputs[0]
        noise = nt.nodes.new('ShaderNodeTexNoise')
        noise.inputs['Scale'].default_value, noise.inputs['Detail'].default_value = 9, 2
        nt.links.new(tc.outputs['Object'], noise.inputs['Vector'])
        wob = op('SUBTRACT', noise.outputs[0], 0.5)
        # One broad ivory ribbon that winds once round from pole to pole, and thin threads of it in the red beside it.
        ang = op('ARCTAN2', sep.outputs['Y'], sep.outputs['X'])
        wind = op('ADD', op('ADD', ang, op('MULTIPLY', sep.outputs['Z'], 44.0)), op('MULTIPLY', wob, 1.5))
        wave = op('COSINE', wind)
        ramp = nt.nodes.new('ShaderNodeValToRGB')
        e = ramp.color_ramp.elements
        e[0].position, e[0].color = 0.0, (0.16, 0.002, 0.003, 1)
        e[1].position, e[1].color = 1.0, (0.95, 0.86, 0.70, 1)
        for p, c in ((0.30, (0.46, 0.006, 0.006, 1)), (0.55, (0.70, 0.016, 0.010, 1)), (0.575, (0.85, 0.50, 0.32, 1)), (0.595, (0.62, 0.012, 0.010, 1)),
                     (0.86, (0.40, 0.005, 0.005, 1)), (0.88, (0.92, 0.78, 0.60, 1))):
            x = e.new(p)
            x.color = c
        nt.links.new(op('MULTIPLY', op('ADD', wave, 1.0), 0.5), ramp.inputs[0])
        nt.links.new(ramp.outputs[0], b.inputs['Base Color'])
    ball('Marble swirl', T.R * 0.93, core)
    return pivot


# ---- the room ---------------------------------------------------------------------------------------------------

def room(floor=0.0, rim=1.0):
    s = bpy.context.scene
    w = bpy.data.worlds.new('LUMEN room')
    w.use_nodes = True
    bg = w.node_tree.nodes['Background']
    bg.inputs[0].default_value, bg.inputs[1].default_value = (0.55, 0.6, 0.75, 1), 0.0035
    s.world = w
    col = collection('LUMEN studio')
    satin = _principled('LUMEN floor', Base_Color=(0.006, 0.006, 0.007), Roughness=0.2, IOR=2.3)
    nt = satin.node_tree
    if 'grain' not in nt.nodes:
        n = nt.nodes.new('ShaderNodeTexNoise')
        n.name = 'grain'
        n.inputs['Scale'].default_value, n.inputs['Detail'].default_value = 9, 6
        r = nt.nodes.new('ShaderNodeMapRange')
        r.inputs['To Min'].default_value, r.inputs['To Max'].default_value = 0.13, 0.27
        nt.links.new(n.outputs[0], r.inputs[0])
        nt.links.new(r.outputs[0], nt.nodes['Principled BSDF'].inputs['Roughness'])
        tc = nt.nodes.new('ShaderNodeTexCoord')
        nt.links.new(tc.outputs['Object'], n.inputs['Vector'])
    bpy.ops.mesh.primitive_plane_add(size=80, location=(0, 0, floor))
    o = bpy.context.object
    o.name = 'Floor'
    o.data.materials.append(satin)
    for c in o.users_collection:
        c.objects.unlink(o)
    col.objects.link(o)
    return col


def lamp(col, name, at, target, size, watts, colour=(1, 1, 1), seen=False):
    d = bpy.data.lights.new(name, 'AREA')
    d.shape, (d.size, d.size_y), d.energy, d.color = 'ELLIPSE', size, watts, colour
    o = bpy.data.objects.new(name, d)
    col.objects.link(o)
    o.location = at
    o.rotation_euler = (Vector(target) - Vector(at)).to_track_quat('-Z', 'Y').to_euler()
    o.visible_camera = False
    o.visible_glossy = seen
    return o


def only(lamp_object, *objects):
    """Lets a lamp light these objects and nothing else."""
    c = bpy.data.collections.new(lamp_object.name + ' lights')
    for o in objects:
        c.objects.link(o)
    lamp_object.light_linking.receiver_collection = c


def camera(at, look, lens=50, focus=None, stop=5.6, name='Camera'):
    d = bpy.data.cameras.new(name)
    o = bpy.data.objects.new(name, d)
    bpy.context.scene.collection.objects.link(o)
    o.location = at
    o.rotation_euler = (Vector(look) - Vector(at)).to_track_quat('-Z', 'Y').to_euler()
    d.lens, d.clip_start, d.clip_end = lens, 0.01, 200
    if focus is not None:
        d.dof.use_dof, d.dof.aperture_fstop = True, stop
        d.dof.focus_distance = (Vector(focus) - Vector(at)).length
    bpy.context.scene.camera = o
    return o


def bloom(strength=0.12, threshold=1.6, size=0.45):
    """A little glare round the brightest light, in the compositor."""
    s = bpy.context.scene
    g = bpy.data.node_groups.new('LUMEN bloom', 'CompositorNodeTree')
    g.interface.new_socket('Image', in_out='OUTPUT', socket_type='NodeSocketColor')
    r, n, o = g.nodes.new('CompositorNodeRLayers'), g.nodes.new('CompositorNodeGlare'), g.nodes.new('NodeGroupOutput')
    n.inputs['Type'].default_value = 'Bloom'
    n.inputs['Quality'].default_value = 'High'
    n.inputs['Threshold'].default_value = threshold
    n.inputs['Strength'].default_value = strength
    n.inputs['Size'].default_value = size
    g.links.new(r.outputs['Image'], n.inputs['Image'])
    g.links.new(n.outputs['Image'], o.inputs[0])
    s.compositing_node_group = g


def render(path, samples=64, scale=100):
    s = bpy.context.scene
    s.cycles.samples, s.render.resolution_percentage = samples, scale
    s.render.image_settings.file_format = 'PNG'
    s.render.filepath = path
    bpy.ops.render.render(write_still=True)
    print('RENDERED', path, flush=True)
