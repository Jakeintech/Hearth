"""Renders the parts of the Marble background: the tube (dark, and the two passes a lit one is mixed from), its
soft pool of light on the wall, and the marble's rolling sequence.

    blender -b -P tools/blender/render_instrument.py -- OUT_DIR

The camera looks straight at a wall. Every tube leans out of it at the same angle, its open end down and to the left,
so one picture serves the whole course. All sizes are in pixels of a 1920 by 1080 screen, rendered at SCALE.
"""
import json
import math
import sys

import bpy
from mathutils import Matrix, Vector

out = sys.argv[-1]
SCALE = 1.5
LENGTH, DIAMETER, RIM = 262.0, 92.0, 4.0        # the tube as it shows on the screen
ANGLE = math.radians(40)                         # up and to the right, on the screen
OUTWARD = 0.80                                   # how much of the tube's direction points at the viewer
BOX = (400, 352)                                 # the tube picture, with room for its shadow
MARBLE, FRAMES = 84.0, 48

bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
sc.render.engine = 'CYCLES'
try:
    prefs = bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type = 'METAL'
    prefs.get_devices()
    for d in prefs.devices:
        d.use = True
    sc.cycles.device = 'GPU'
except Exception as e:
    print('rendering on the CPU:', e)
sc.cycles.samples = 256
sc.cycles.use_denoising = True
sc.render.film_transparent = True
sc.cycles.film_transparent_glass = True
sc.cycles.max_bounces = 16
sc.cycles.transmission_bounces = 16
sc.render.image_settings.file_format = 'PNG'
sc.render.image_settings.color_mode = 'RGBA'
sc.view_settings.view_transform = 'Standard'

world = bpy.data.worlds.new('room')
sc.world = world
world.use_nodes = True
ambient = world.node_tree.nodes['Background']
ambient.inputs[0].default_value = (0.75, 0.82, 1.0, 1)


def light(name, at, size, power, colour=(1, 1, 1)):
    d = bpy.data.lights.new(name, 'AREA')
    d.shape = 'RECTANGLE'
    d.size, d.size_y = size
    d.energy, d.color = power, colour
    o = bpy.data.objects.new(name, d)
    sc.collection.objects.link(o)
    o.location = at
    o.rotation_euler = (-Vector(at)).to_track_quat('-Z', 'Y').to_euler()
    return o


# The tube's direction, and the places a light must stand to be seen as a streak down its whole length: the mirror of
# the viewer in the side of the tube that is turned AROUND degrees from facing us (positive is the upper left side).
along = math.sqrt(1 - OUTWARD ** 2)
axis = Vector((-math.cos(ANGLE) * along, -math.sin(ANGLE) * along, OUTWARD))
VIEW = Vector((0, 0, 1))
facing_us = (VIEW - axis * VIEW.dot(axis)).normalized()
aside = facing_us.cross(axis).normalized()
if aside.y < 0:
    aside = -aside


def streak(name, around, width, power, colour=(1, 1, 1)):
    a = math.radians(around)
    n = facing_us * math.cos(a) + aside * math.sin(a)
    to = (2 * n.dot(VIEW) * n - VIEW).normalized()
    o = light(name, to * 30, (width, 16), power, colour)
    # Long side along the tube's own plane, so the streak keeps one width.
    z = -to
    y = (axis - z * axis.dot(z)).normalized()
    o.rotation_euler = Matrix((y.cross(-z), y, -z)).transposed().to_euler()
    return o


# A soft broad streak on the upper left, a thin one nearer the edge, a faint cool one low on the right, and a key for
# the body. Units of 100 screen pixels.
key = light('key', (-5, 8, 12), (8, 6), 900)
LIGHTS = [key, streak('broad', 30, 9, 1250), streak('thin', 52, 1.6, 420), streak('low', -48, 4, 260, (0.7, 0.82, 1.0))]


def lit_room(on):
    ambient.inputs[1].default_value = 0.10 if on else 0.0
    for o in LIGHTS:
        o.hide_render = not on


def principled(name, colour, metallic, roughness, coat=0.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (*colour, 1)
    b.inputs['Metallic'].default_value = metallic
    b.inputs['Roughness'].default_value = roughness
    b.inputs['Coat Weight'].default_value = coat
    b.inputs['Coat Roughness'].default_value = 0.1
    return m


def emission(name, value):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    e = nt.nodes.new('ShaderNodeEmission')
    e.inputs[0].default_value = (value, value, value, 1)
    o = nt.nodes.new('ShaderNodeOutputMaterial')
    nt.links.new(e.outputs[0], o.inputs[0])
    return m


def glow_along(name, near, far):
    """Light that is even round the tube and a little stronger towards the open end (local +Z)."""
    m = emission(name, 1)
    nt = m.node_tree
    e = next(n for n in nt.nodes if n.type == 'EMISSION')
    tc = nt.nodes.new('ShaderNodeTexCoord')
    sep = nt.nodes.new('ShaderNodeSeparateXYZ')
    ramp = nt.nodes.new('ShaderNodeValToRGB')
    nt.links.new(tc.outputs['Generated'], sep.inputs[0])
    nt.links.new(sep.outputs['Z'], ramp.inputs[0])
    ramp.color_ramp.elements[0].color = (far, far, far, 1)
    ramp.color_ramp.elements[1].color = (near, near, near, 1)
    # Deeper at the edges, as light through a wall of coloured glass is: it keeps the tube round when it is lit.
    facing = nt.nodes.new('ShaderNodeLayerWeight')
    facing.inputs[0].default_value = 0.35
    limb = nt.nodes.new('ShaderNodeMapRange')
    limb.inputs['From Min'].default_value, limb.inputs['From Max'].default_value = 0.25, 1.0
    limb.inputs['To Min'].default_value, limb.inputs['To Max'].default_value = 1.0, 0.62
    scale = nt.nodes.new('ShaderNodeVectorMath')
    scale.operation = 'SCALE'
    nt.links.new(facing.outputs['Facing'], limb.inputs[0])
    nt.links.new(ramp.outputs[0], scale.inputs[0])
    nt.links.new(limb.outputs[0], scale.inputs['Scale'])
    nt.links.new(scale.outputs[0], e.inputs[0])
    return m


def camera(width, height):
    d = bpy.data.cameras.new('cam')
    d.type = 'ORTHO'
    d.ortho_scale = max(width, height) / 100
    o = bpy.data.objects.new('cam', d)
    sc.collection.objects.link(o)
    o.location = (0, 0, 30)
    sc.camera = o
    sc.render.resolution_x, sc.render.resolution_y = round(width * SCALE), round(height * SCALE)


def shoot(name):
    sc.render.filepath = f'{out}/{name}.png'
    bpy.ops.render.render(write_still=True)
    print('RENDERED', name)


# ---- the tube -------------------------------------------------------------------------------------------------
camera(*BOX)
r = DIAMETER / 200
real = LENGTH / 100 / along
turn = axis.to_track_quat('Z', 'Y').to_matrix().to_4x4()
mid = axis * real / 2
centre = Matrix.Translation(Vector((-axis.x, -axis.y, 0)) * real / 2)   # the picture is centred on the tube


def lathe(name, profile, steps=128):
    """A surface of revolution about local Z from (radius, z) pairs."""
    verts, faces = [], []
    n = len(profile)
    for s in range(steps):
        a = 2 * math.pi * s / steps
        for rad, z in profile:
            verts.append((rad * math.cos(a), rad * math.sin(a), z))
    for s in range(steps):
        t = (s + 1) % steps
        for k in range(n - 1):
            faces.append((s * n + k, t * n + k, t * n + k + 1, s * n + k + 1))
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], faces)
    me.validate()
    for p in me.polygons:
        p.use_smooth = True
    o = bpy.data.objects.new(name, me)
    sc.collection.objects.link(o)
    o.matrix_world = centre @ turn
    return o


wall_t = 0.035
body = lathe('body', [(r, 0.0), (r, real - 0.05)])
inside = lathe('inside', [(0.0, 0.06), (r - wall_t, 0.06), (r - wall_t, real - 0.01)])
# A rounded dark ring at the open end, and a thin one where the tube meets the wall.
w = RIM / 100
ring = [(r - wall_t, real - 0.04), (r - wall_t, real + 0.01), (r - wall_t * 0.5, real + 0.025), (r + w * 0.35, real + 0.012), (r + w * 0.5, real - 0.02), (r + w * 0.35, real - 0.06), (r, real - 0.065)]
rim = lathe('rim', ring)
foot = lathe('foot', [(r, 0.07), (r + w * 0.45, 0.06), (r + w * 0.5, 0.02), (r + w * 0.3, 0.0), (r, 0.0)])
# Unlit, the tube is smoked glass: dark, but with the wall, the far side and the inside showing through.
smoke = principled('smoke', (0.42, 0.43, 0.47), 0.0, 0.14, 0.2)
smoke.node_tree.nodes['Principled BSDF'].inputs['Transmission Weight'].default_value = 0.88
smoke.node_tree.nodes['Principled BSDF'].inputs['IOR'].default_value = 1.28
deep = principled('deep', (0.34, 0.35, 0.385), 0.10, 0.32)
rim_m = principled('rim', (0.05, 0.053, 0.062), 0.7, 0.22, 0.4)
gloss = principled('gloss', (0, 0, 0), 0.0, 0.22)
black = emission('black', 0.0)


def wear(b, i, e):
    for o, m in ((body, b), (inside, i), (rim, e), (foot, e)):
        o.data.materials.clear()
        o.data.materials.append(m)


lit_room(True)
wear(smoke, deep, rim_m)
shoot('tube_dark')
# Lit: how much of the tube's colour shows (its own light), and how much white lies over it (reflections, the rim).
wear(gloss, gloss, rim_m)
shoot('tube_white')
lit_room(False)
wear(glow_along('shine', 0.92, 0.74), glow_along('shine in', 1.0, 0.9), black)
shoot('tube_colour')
wear(black, emission('pale', 1.0), black)
shoot('tube_pale')
for o in (body, inside, rim, foot):
    o.hide_render = True

# ---- the marble: one whole turn, rolling to the right over tubes that point at the viewer ------------------------
bpy.data.objects.remove(sc.camera, do_unlink=True)
camera(MARBLE + 3.5, MARBLE + 3.5)
bpy.ops.mesh.primitive_uv_sphere_add(radius=MARBLE / 200, segments=128, ring_count=64)
ball = bpy.context.object
bpy.ops.object.shade_smooth()
paint = principled('paint', (0.86, 0.012, 0.006), 0.0, 0.15, 0.8)
nt = paint.node_tree
tc = nt.nodes.new('ShaderNodeTexCoord')
sep = nt.nodes.new('ShaderNodeSeparateXYZ')
size = nt.nodes.new('ShaderNodeMath')
size.operation = 'ABSOLUTE'
edge = nt.nodes.new('ShaderNodeMapRange')
half = MARBLE / 200 * 0.22
edge.inputs['From Min'].default_value = half + 0.004
edge.inputs['From Max'].default_value = half - 0.004
mix = nt.nodes.new('ShaderNodeMix')
mix.data_type = 'RGBA'
mix.inputs['A'].default_value = (0.86, 0.012, 0.006, 1)
mix.inputs['B'].default_value = (0.92, 0.90, 0.84, 1)
nt.links.new(tc.outputs['Object'], sep.inputs[0])
nt.links.new(sep.outputs['Z'], size.inputs[0])
nt.links.new(size.outputs[0], edge.inputs[0])
nt.links.new(edge.outputs[0], mix.inputs['Factor'])
nt.links.new(next(o for o in mix.outputs if o.type == 'RGBA'), nt.nodes['Principled BSDF'].inputs['Base Color'])
ball.data.materials.append(paint)
lit_room(True)
ambient.inputs[1].default_value = 0.12
ambient.inputs[0].default_value = (1, 1, 1, 1)
key.data.energy = 1900
sc.cycles.samples = 96
tilt = Matrix.Rotation(math.radians(62), 4, 'X') @ Matrix.Rotation(math.radians(24), 4, 'Y')
for f in range(FRAMES):
    ball.matrix_world = Matrix.Rotation(-2 * math.pi * f / FRAMES, 4, axis) @ tilt
    shoot(f'marble_{f:02d}')

json.dump({'scale': SCALE, 'length': LENGTH, 'box': BOX, 'frames': FRAMES}, open(f'{out}/manifest.json', 'w'))
