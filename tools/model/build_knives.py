"""Builds the Astatin knife models in Blender and exports them as OBJ + MTL.

Run headless:
    LD_LIBRARY_PATH=/tmp/xlibs/lib:/tmp/glibs/usr/lib/x86_64-linux-gnu:/tmp/glstub \\
        /tmp/bpyenv/bin/python tools/model/build_knives.py src/main/resources/assets/astatin/models/knife

Model space is the mod's space: +X is blade thickness, +Y is the spine side and
+Z runs from the grip down the blade, so the OBJ is exported without axis
conversion. Every part gets its own material; the mod reads the MTL colours and
bakes the lighting per vertex.
"""

import math
import os
import sys

import bpy
import bmesh
from mathutils import Matrix, Vector

# Karambit colors - CS2 accurate
K_HANDLE_DARK = (0x08 / 255, 0x09 / 255, 0x0C / 255, 1.0)
K_HANDLE_EDGE = (0x18 / 255, 0x1A / 255, 0x20 / 255, 1.0)
K_BLADE_STEEL = (0xB8 / 255, 0xC0 / 255, 0xCC / 255, 1.0)
K_BLADE_DARK = (0x6A / 255, 0x72 / 255, 0x7C / 255, 1.0)
K_PIN_STEEL = (0x78 / 255, 0x80 / 255, 0x8A / 255, 1.0)
K_EDGE_STEEL = (0xE8 / 255, 0xEC / 255, 0xF4 / 255, 1.0)
K_RING = (0x12 / 255, 0x14 / 255, 0x1A / 255, 1.0)
K_FULLER = (0x90 / 255, 0x98 / 255, 0xA4 / 255, 1.0)

# Butterfly colors - CS2 accurate
BF_HANDLE = (0x0A / 255, 0x0C / 255, 0x10 / 255, 1.0)
BF_HANDLE_EDGE = (0x16 / 255, 0x18 / 255, 0x1E / 255, 1.0)
BF_BLADE = (0x24 / 255, 0xA8 / 255, 0x68 / 255, 1.0)
BF_BLADE_DARK = (0x18 / 255, 0x78 / 255, 0x48 / 255, 1.0)
BF_INLAY = (0x38 / 255, 0xD0 / 255, 0x84 / 255, 1.0)
BF_PIN = (0x78 / 255, 0x80 / 255, 0x8A / 255, 1.0)
BF_EDGE = (0x60 / 255, 0xF0 / 255, 0xA0 / 255, 1.0)
BF_LATCH = (0x50 / 255, 0x58 / 255, 0x62 / 255, 1.0)


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)


def material(name, rgba, metallic=0.85, roughness=0.35):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = rgba
    mat.metallic = metallic
    mat.roughness = roughness
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf is not None:
        bsdf.inputs["Base Color"].default_value = rgba
        bsdf.inputs["Metallic"].default_value = metallic
        bsdf.inputs["Roughness"].default_value = roughness
    return mat


def mesh_object(name, verts, faces, mat, smooth=True):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    mesh.validate()
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    obj.data.materials.append(mat)
    for poly in obj.data.polygons:
        poly.use_smooth = smooth
    return obj


def extrude_outline(name, outline, half_thickness, mat, bevel=0.001):
    count = len(outline)
    verts = []
    for x in (-half_thickness, half_thickness):
        for (z, y) in outline:
            verts.append((x, y, z))
    faces = []
    for i in range(count):
        j = (i + 1) % count
        faces.append((i, j, count + j, count + i))
    faces.append(tuple(range(count - 1, -1, -1)))
    faces.append(tuple(count + i for i in range(count)))
    obj = mesh_object(name, verts, faces, mat, smooth=False)
    if bevel > 0:
        modifier = obj.modifiers.new("bevel", 'BEVEL')
        modifier.width = bevel
        modifier.segments = 1
        modifier.limit_method = 'ANGLE'
        modifier.angle_limit = math.radians(60)
        bpy.context.view_layer.objects.active = obj
        obj.select_set(True)
        bpy.ops.object.modifier_apply(modifier=modifier.name)
        obj.select_set(False)
    return obj


def sweep(name, centerline, half_width, half_thickness, mat, segments=16, taper=None, power=2.5):
    profile = []
    for i in range(segments):
        angle = 2.0 * math.pi * i / segments
        cos = math.cos(angle)
        sin = math.sin(angle)
        x = math.copysign(abs(cos) ** (2.0 / power), cos) * half_thickness
        y = math.copysign(abs(sin) ** (2.0 / power), sin) * half_width
        profile.append((x, y))
    verts = []
    frames = []
    count = len(centerline)
    for i, (z, y) in enumerate(centerline):
        previous = centerline[max(0, i - 1)]
        following = centerline[min(count - 1, i + 1)]
        tangent = Vector((following[0] - previous[0], following[1] - previous[1]))
        if tangent.length < 1e-6:
            tangent = Vector((1.0, 0.0))
        tangent.normalize()
        normal = Vector((-tangent.y, tangent.x))
        scale = 1.0 if taper is None else taper[i]
        frames.append((Vector((z, y)), normal, scale))

    for frame_index, (center, normal, scale) in enumerate(frames):
        for (px, py) in profile:
            verts.append((
                px * scale,
                center.y + normal.y * py * scale,
                center.x + normal.x * py * scale,
            ))

    faces = []
    for i in range(count - 1):
        for j in range(segments):
            a = i * segments + j
            b = i * segments + (j + 1) % segments
            c = (i + 1) * segments + (j + 1) % segments
            d = (i + 1) * segments + j
            faces.append((a, b, c, d))
    faces.append(tuple(range(segments - 1, -1, -1)))
    last = (count - 1) * segments
    faces.append(tuple(last + j for j in range(segments)))
    return mesh_object(name, verts, faces, mat)


def blade_tri_sweep(name, centerline, spine_half, edge_half, mat, segments=12):
    """Creates a blade with triangular cross-section: thick at spine (top), thin at edge (bottom)."""
    verts = []
    count = len(centerline)
    for i, (z, y) in enumerate(centerline):
        previous = centerline[max(0, i - 1)]
        following = centerline[min(count - 1, i + 1)]
        tangent = Vector((following[0] - previous[0], following[1] - previous[1]))
        if tangent.length < 1e-6:
            tangent = Vector((1.0, 0.0))
        tangent.normalize()
        normal = Vector((-tangent.y, tangent.x))
        # Taper: spine thick at base, thin at tip
        t = i / max(1, count - 1)
        sw = spine_half * (1.0 - t * 0.6)
        eh = edge_half * (1.0 - t * 0.3)
        # Three vertices per frame: spine (top), mid, edge (bottom)
        verts.append((sw, y + normal.y * 0.0, z + normal.x * 0.0))  # spine top
        verts.append((0.0, y - normal.y * sw * 0.3, z - normal.x * sw * 0.3))  # mid
        verts.append((-eh, y - normal.y * sw * 0.6, z - normal.x * sw * 0.6))  # edge bottom
    faces = []
    for i in range(count - 1):
        base = i * 3
        nb = (i + 1) * 3
        # Top face: spine to mid
        faces.append((base, nb, nb + 1, base + 1))
        # Bottom face: mid to edge
        faces.append((base + 1, nb + 1, nb + 2, base + 2))
        # Side face: spine to edge (outer)
        faces.append((base, base + 2, nb + 2, nb))
    # Caps
    faces.append((0, 2, 1))
    last = (count - 1) * 3
    faces.append((last, last + 1, last + 2))
    return mesh_object(name, verts, faces, mat, smooth=False)


def torus(name, center_z, center_y, major, minor, mat, major_segments=64, minor_segments=24):
    verts = []
    faces = []
    for i in range(major_segments):
        a = 2.0 * math.pi * i / major_segments
        for j in range(minor_segments):
            b = 2.0 * math.pi * j / minor_segments
            radius = major + minor * math.cos(b)
            verts.append((
                minor * math.sin(b),
                center_y + radius * math.sin(a),
                center_z + radius * math.cos(a),
            ))
    for i in range(major_segments):
        for j in range(minor_segments):
            i2 = (i + 1) % major_segments
            j2 = (j + 1) % minor_segments
            faces.append((i * minor_segments + j, i2 * minor_segments + j,
                          i2 * minor_segments + j2, i * minor_segments + j2))
    return mesh_object(name, verts, faces, mat)


def cylinder(name, center_z, center_y, radius, half_length, mat, segments=24):
    verts = []
    for x in (-half_length, half_length):
        for i in range(segments):
            a = 2.0 * math.pi * i / segments
            verts.append((x, center_y + radius * math.sin(a), center_z + radius * math.cos(a)))
    faces = []
    for i in range(segments):
        j = (i + 1) % segments
        faces.append((i, j, segments + j, segments + i))
    faces.append(tuple(range(segments - 1, -1, -1)))
    faces.append(tuple(segments + i for i in range(segments)))
    return mesh_object(name, verts, faces, mat)


def translate(obj, dx=0.0, dy=0.0, dz=0.0):
    offset = Vector((dx, dy, dz))
    for vertex in obj.data.vertices:
        vertex.co = vertex.co + offset


def shorten(obj, factor, pivot_z=0.0):
    """Scales a part along the blade axis so the knife reads shorter in hand."""
    for vertex in obj.data.vertices:
        vertex.co = Vector((vertex.co.x, (vertex.co.y - pivot_z) * factor + pivot_z, vertex.co.z))


def rotate_z(obj, degrees, pivot=(0.0, 0.0, 0.0)):
    matrix = Matrix.Rotation(math.radians(degrees), 4, 'X')
    for vertex in obj.data.vertices:
        point = vertex.co - Vector((0.0, pivot[1], pivot[2]))
        rotated = matrix @ Vector((0.0, point.y, point.z))
        vertex.co = Vector((vertex.co.x, rotated.y + pivot[1], rotated.z + pivot[2]))


def build_karambit():
    handle_mat = material("karambit_handle", K_HANDLE_DARK, metallic=0.15, roughness=0.55)
    edge_mat = material("karambit_edge", K_HANDLE_EDGE, metallic=0.2, roughness=0.5)
    blade_mat = material("karambit_blade", K_BLADE_STEEL, metallic=0.95, roughness=0.1)
    blade_dark = material("karambit_blade_dark", K_BLADE_DARK, metallic=0.9, roughness=0.18)
    pin_mat = material("karambit_pin", K_PIN_STEEL, metallic=0.9, roughness=0.2)
    edge_steel = material("karambit_honed", K_EDGE_STEEL, metallic=1.0, roughness=0.04)
    ring_mat = material("karambit_ring", K_RING, metallic=0.1, roughness=0.65)
    fuller_mat = material("karambit_fuller", K_FULLER, metallic=0.9, roughness=0.15)

    parts = []

    # === HANDLE ===
    grip = [
        (0.050, 0.010),
        (0.005, -0.006),
        (-0.042, -0.006),
        (-0.095, -0.028),
        (-0.145, -0.060),
        (-0.178, -0.105),
        (-0.195, -0.155),
        (-0.205, -0.205),
        (-0.210, -0.255),
        (-0.212, -0.300),
    ]
    taper = [0.92, 1.0, 1.02, 1.0, 0.95, 0.90, 0.85, 0.80, 0.76, 0.72]
    parts.append(sweep("grip", grip, 0.038, 0.024, handle_mat, segments=24, taper=taper, power=3.0))

    for gz, gy in [(-0.02, -0.006), (-0.08, -0.025), (-0.13, -0.055)]:
        groove = cylinder("groove", gz, gy, 0.008, 0.015, edge_mat, segments=12)
        parts.append(groove)

    parts.append(torus("finger_ring", -0.270, -0.340, 0.065, 0.013, ring_mat, 72, 28))

    parts.append(sweep("guard", [(-0.215, -0.290), (-0.235, -0.312), (-0.255, -0.330)],
                       0.026, 0.020, edge_mat, segments=18, power=2.5))

    # === BLADE === (flat extrusion with sharp tip)
    blade_outline = [
        (0.018, 0.002),
        (0.032, 0.003),
        (0.045, 0.002),
        (0.075, -0.003),
        (0.130, -0.006),
        (0.200, -0.005),
        (0.275, 0.001),
        (0.340, 0.012),
        (0.385, 0.025),
        (0.410, 0.040),
        (0.425, 0.060),
        (0.430, 0.080),
        (0.420, 0.095),
        (0.405, 0.110),
        (0.385, 0.125),
        (0.370, 0.130),
        (0.355, 0.125),
        (0.340, 0.110),
        (0.320, 0.090),
        (0.300, 0.070),
        (0.280, 0.050),
        (0.265, 0.030),
        (0.255, 0.012),
        (0.240, 0.001),
        (0.210, -0.003),
        (0.140, -0.004),
        (0.070, -0.002),
        (0.025, 0.001),
    ]
    # Blade as flat extrusion with sharp, narrow talon profile
    blade_outline = [
        (0.018, 0.002),
        (0.032, 0.003),
        (0.045, 0.002),
        (0.075, -0.003),
        (0.130, -0.006),
        (0.200, -0.005),
        (0.275, 0.001),
        (0.340, 0.008),
        (0.385, 0.015),
        (0.410, 0.025),
        (0.425, 0.040),
        (0.430, 0.055),
        (0.420, 0.065),
        (0.405, 0.075),
        (0.385, 0.085),
        (0.370, 0.090),
        (0.355, 0.085),
        (0.340, 0.075),
        (0.320, 0.060),
        (0.300, 0.045),
        (0.280, 0.030),
        (0.265, 0.018),
        (0.255, 0.008),
        (0.240, 0.001),
        (0.210, -0.002),
        (0.140, -0.003),
        (0.070, -0.001),
        (0.025, 0.001),
    ]
    # Blade as flat extrusion with narrow talon profile
    blade_outline = [
        (0.018, 0.001),
        (0.032, 0.002),
        (0.045, 0.001),
        (0.075, -0.002),
        (0.130, -0.004),
        (0.200, -0.003),
        (0.275, 0.001),
        (0.340, 0.006),
        (0.385, 0.012),
        (0.410, 0.018),
        (0.425, 0.028),
        (0.430, 0.038),
        (0.420, 0.045),
        (0.405, 0.052),
        (0.385, 0.058),
        (0.370, 0.060),
        (0.355, 0.058),
        (0.340, 0.052),
        (0.320, 0.042),
        (0.300, 0.032),
        (0.280, 0.022),
        (0.265, 0.012),
        (0.255, 0.005),
        (0.240, 0.001),
        (0.210, -0.002),
        (0.140, -0.003),
        (0.070, -0.001),
        (0.025, 0.001),
    ]
    # Blade as a 3D shape with thick triangular cross-section (thick spine, thin edge)
    blade_centerline = [
        (0.030, 0.001),
        (0.080, -0.002),
        (0.150, -0.003),
        (0.230, 0.000),
        (0.300, 0.005),
        (0.360, 0.012),
        (0.390, 0.018),
        (0.410, 0.025),
        (0.420, 0.032),
        (0.425, 0.040),
        (0.420, 0.048),
        (0.410, 0.055),
        (0.395, 0.060),
        (0.375, 0.062),
        (0.355, 0.060),
        (0.335, 0.052),
        (0.315, 0.042),
        (0.295, 0.032),
        (0.275, 0.020),
        (0.260, 0.012),
        (0.250, 0.004),
        (0.235, -0.001),
        (0.200, -0.002),
        (0.140, -0.003),
        (0.070, -0.001),
    ]
    parts.append(blade_tri_sweep("blade", blade_centerline, 0.025, 0.005, blade_mat, segments=8))

    # Spine and edge sweeps removed to simplify blade profile

    fuller_outline = [
        (0.120, -0.005),
        (0.180, -0.008),
        (0.250, 0.000),
        (0.320, 0.025),
        (0.370, 0.065),
        (0.400, 0.120),
        (0.415, 0.175),
        (0.410, 0.230),
        (0.395, 0.275),
        (0.375, 0.305),
    ]
    parts.append(sweep("fuller", fuller_outline, 0.0025, 0.0015, fuller_mat, segments=14, power=2.0))

    choil_outline = [
        (0.012, 0.004),
        (0.025, 0.007),
        (0.038, 0.009),
        (0.048, 0.007),
        (0.042, 0.003),
        (0.028, 0.002),
        (0.015, 0.003),
    ]
    parts.append(extrude_outline("choil", choil_outline, 0.005, blade_dark, bevel=0.0005))

    parts.append(cylinder("pivot", 0.022, 0.005, 0.016, 0.028, pin_mat, segments=20))
    parts.append(cylinder("pivot_screw", 0.022, 0.005, 0.007, 0.032, edge_mat, segments=12))

    return parts


def build_butterfly():
    handle_mat = material("butterfly_handle", BF_HANDLE, metallic=0.15, roughness=0.5)
    handle_edge = material("butterfly_handle_edge", BF_HANDLE_EDGE, metallic=0.2, roughness=0.45)
    blade_mat = material("butterfly_blade", BF_BLADE, metallic=0.8, roughness=0.12)
    blade_dark = material("butterfly_blade_dark", BF_BLADE_DARK, metallic=0.75, roughness=0.18)
    inlay_mat = material("butterfly_inlay", BF_INLAY, metallic=0.55, roughness=0.22)
    pin_mat = material("butterfly_pin", BF_PIN, metallic=0.85, roughness=0.18)
    edge_mat = material("butterfly_edge", BF_EDGE, metallic=1.0, roughness=0.04)
    latch_mat = material("butterfly_latch", BF_LATCH, metallic=0.6, roughness=0.3)

    parts = []

    # === BLADE ===
    blade_outline = [
        (0.350, 0.000),
        (0.335, 0.012),
        (0.300, 0.020),
        (0.230, 0.022),
        (0.150, 0.020),
        (0.075, 0.016),
        (0.025, 0.010),
        (0.010, 0.003),
        (-0.005, -0.003),
        (0.000, -0.008),
        (0.015, -0.005),
        (0.035, -0.012),
        (0.085, -0.016),
        (0.170, -0.018),
        (0.255, -0.016),
        (0.310, -0.010),
        (0.340, -0.003),
        (0.350, 0.000),
    ]
    parts.append(extrude_outline("blade", blade_outline, 0.004, blade_mat, bevel=0.0))

    spine_outline = [
        (0.025, 0.010),
        (0.075, 0.016),
        (0.150, 0.020),
        (0.230, 0.022),
        (0.300, 0.020),
        (0.335, 0.012),
        (0.350, 0.000),
    ]
    parts.append(sweep("spine", spine_outline, 0.0035, 0.002, blade_dark, segments=14, power=2.0))

    edge_outline = [
        (0.035, -0.012),
        (0.085, -0.016),
        (0.170, -0.018),
        (0.255, -0.016),
        (0.310, -0.010),
        (0.340, -0.003),
        (0.350, 0.000),
        (0.335, 0.012),
    ]
    parts.append(sweep("edge", edge_outline, 0.003, 0.005, edge_mat, segments=16, power=2.0))

    fuller_outline = [
        (0.050, 0.002),
        (0.110, 0.004),
        (0.180, 0.005),
        (0.245, 0.004),
        (0.300, 0.002),
    ]
    parts.append(sweep("fuller", fuller_outline, 0.002, 0.0012, blade_dark, segments=10, power=2.0))

    # === HANDLES ===
    handle = [
        (0.020, 0.000),
        (-0.025, -0.006),
        (-0.075, -0.022),
        (-0.135, -0.048),
        (-0.190, -0.078),
        (-0.240, -0.112),
        (-0.275, -0.145),
        (-0.295, -0.175),
        (-0.305, -0.200),
    ]
    taper = [1.0, 0.98, 0.95, 0.92, 0.90, 0.88, 0.86, 0.84, 0.82]
    inlay = [
        (-0.015, -0.003),
        (-0.060, -0.016),
        (-0.120, -0.042),
        (-0.180, -0.072),
        (-0.240, -0.110),
        (-0.280, -0.145),
    ]

    # Straight open/close: both handles fold in line with the blade instead of
    # being splayed into a wide V. They sit either side of the tang, parallel.
    for angle, side in ((7.0, 1.0), (-7.0, -1.0)):
        bar = sweep("handle", handle, 0.044, 0.020, handle_mat, segments=18, taper=taper, power=2.5)
        rotate_z(bar, angle)
        translate(bar, 0.026 * side, 0.0, 0.0)
        parts.append(bar)

        strip = sweep("inlay", inlay, 0.016, 0.022, inlay_mat, segments=14, power=2.0)
        rotate_z(strip, angle)
        translate(strip, 0.024 * side, 0.0, 0.0)
        parts.append(strip)

        screw = cylinder("butt_screw", -0.275, -0.170, 0.011, 0.022, pin_mat, segments=16)
        rotate_z(screw, angle)
        translate(screw, 0.026 * side, 0.0, 0.0)
        parts.append(screw)

        bolt = cylinder("handle_bolt", -0.280, -0.160, 0.007, 0.010, handle_edge, segments=10)
        rotate_z(bolt, angle)
        translate(bolt, 0.026 * side, 0.0, 0.0)
        parts.append(bolt)

        latch = cylinder("latch", -0.262, -0.150, 0.006, 0.012, latch_mat, segments=8)
        rotate_z(latch, angle)
        translate(latch, 0.026 * side, 0.0, 0.0)
        parts.append(latch)

    parts.append(cylinder("pivot", 0.012, 0.000, 0.022, 0.034, pin_mat, segments=28))
    parts.append(cylinder("pivot_washer_1", 0.012, 0.000, 0.016, 0.006, handle_edge, segments=16))
    parts.append(cylinder("pivot_washer_2", 0.012, 0.000, 0.016, 0.006, handle_edge, segments=16))

    # Shorter overall profile: the blade tip and the handle ends are pulled in.
    for part in parts:
        shorten(part, 0.86, 0.012)

    return parts


def export(parts, directory, name):
    for obj in bpy.context.scene.objects:
        obj.select_set(obj in parts)
    bpy.context.view_layer.objects.active = parts[0]
    path = os.path.join(directory, name + ".obj")
    bpy.ops.wm.obj_export(
        filepath=path,
        export_selected_objects=True,
        apply_modifiers=True,
        export_materials=True,
        export_normals=True,
        export_triangulated_mesh=True,
        export_uv=False,
        forward_axis='Y',
        up_axis='Z',
    )
    verts = sum(len(o.data.vertices) for o in parts if o.type == 'MESH')
    tris = sum(len(o.evaluated_get(bpy.context.evaluated_depsgraph_get()).data.loop_triangles)
               for o in parts if o.type == 'MESH')
    print(f"{name}: {path} parts={len(parts)} verts={verts} tris={tris}")


def main():
    directory = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(directory, exist_ok=True)

    reset_scene()
    export(build_karambit(), directory, "karambit")

    reset_scene()
    export(build_butterfly(), directory, "butterfly")

    print("done")


main()