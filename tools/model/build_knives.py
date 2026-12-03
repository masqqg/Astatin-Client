"""Builds the Astatin knife models in Blender and exports them as OBJ + MTL.

Run headless:
    LD_LIBRARY_PATH=/tmp/xlibs/lib:/tmp/glibs/usr/lib/x86_64-linux-gnu:/tmp/glstub \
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
import bmesh  # only importable once bpy has pulled in Blender's modules
from mathutils import Matrix, Vector

HANDLE_DARK = (0x1A / 255, 0x1C / 255, 0x21 / 255, 1.0)
HANDLE_EDGE = (0x2C / 255, 0x30 / 255, 0x38 / 255, 1.0)
BLADE_STEEL = (0xCB / 255, 0xD4 / 255, 0xDE / 255, 1.0)
PIN_STEEL = (0xA6 / 255, 0xAF / 255, 0xB8 / 255, 1.0)
BF_HANDLE = (0x14 / 255, 0x16 / 255, 0x1A / 255, 1.0)
BF_GREEN = (0x2F / 255, 0xBF / 255, 0x7B / 255, 1.0)
BF_GREEN_LIGHT = (0x46 / 255, 0xDE / 255, 0x99 / 255, 1.0)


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


def mesh_object(name, verts, faces, mat):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    mesh.validate()
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    obj.data.materials.append(mat)
    for poly in obj.data.polygons:
        poly.use_smooth = True
    return obj


def superellipse(half_width, half_thickness, segments, power=3.2):
    """Rounded rectangle cross section, so swept parts are not flat boxes."""
    points = []
    for i in range(segments):
        angle = 2.0 * math.pi * i / segments
        cos = math.cos(angle)
        sin = math.sin(angle)
        x = math.copysign(abs(cos) ** (2.0 / power), cos) * half_thickness
        y = math.copysign(abs(sin) ** (2.0 / power), sin) * half_width
        points.append((x, y))
    return points


def sweep(name, centerline, half_width, half_thickness, mat, segments=12, taper=None):
    """Sweeps a rounded profile along a (z, y) centreline."""
    profile = superellipse(half_width, half_thickness, segments)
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
    # Caps, so the swept part is closed solid geometry.
    faces.append(tuple(range(segments - 1, -1, -1)))
    last = (count - 1) * segments
    faces.append(tuple(last + j for j in range(segments)))
    return mesh_object(name, verts, faces, mat)


def extrude_outline(name, outline, half_thickness, mat, bevel=0.0035):
    """Extrudes a (z, y) outline along X and softens every edge with a bevel."""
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
    obj = mesh_object(name, verts, faces, mat)
    if bevel > 0:
        modifier = obj.modifiers.new("bevel", 'BEVEL')
        modifier.width = bevel
        modifier.segments = 3
        modifier.limit_method = 'ANGLE'
        modifier.angle_limit = math.radians(72)
        bpy.context.view_layer.objects.active = obj
        obj.select_set(True)
        bpy.ops.object.modifier_apply(modifier=modifier.name)
        obj.select_set(False)
    # The two big flats shade badly when smoothed, so only the rim and the
    # beveled edge are smooth shaded.
    for poly in obj.data.polygons:
        poly.use_smooth = abs(poly.normal.x) < 0.7
    return obj


def torus(name, center_z, center_y, major, minor, mat, major_segments=48, minor_segments=16):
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


def rotate_z(obj, degrees, pivot=(0.0, 0.0, 0.0)):
    matrix = Matrix.Rotation(math.radians(degrees), 4, 'X')
    # Rotate in the model's YZ plane (around the blade thickness axis).
    for vertex in obj.data.vertices:
        point = vertex.co - Vector((0.0, pivot[1], pivot[2]))
        rotated = matrix @ Vector((0.0, point.y, point.z))
        vertex.co = Vector((vertex.co.x, rotated.y + pivot[1], rotated.z + pivot[2]))


def build_karambit():
    handle_mat = material("karambit_handle", HANDLE_DARK, metallic=0.15, roughness=0.55)
    edge_mat = material("karambit_edge", HANDLE_EDGE, metallic=0.2, roughness=0.5)
    blade_mat = material("karambit_blade", BLADE_STEEL, metallic=0.95, roughness=0.18)
    pin_mat = material("karambit_pin", PIN_STEEL, metallic=0.9, roughness=0.3)
    edge_steel = material("karambit_honed", (0.96, 0.98, 1.0, 1.0), metallic=1.0, roughness=0.08)

    grip = [
        (0.062, 0.014),
        (0.010, -0.010),
        (-0.055, -0.038),
        (-0.118, -0.078),
        (-0.170, -0.134),
        (-0.205, -0.204),
        (-0.226, -0.268),
    ]
    taper = [0.98, 1.0, 1.02, 1.0, 0.97, 0.94, 0.9]
    parts = [sweep("grip", grip, 0.048, 0.030, handle_mat, segments=14, taper=taper)]
    parts.append(torus("finger_ring", -0.278, -0.352, 0.0715, 0.0165, handle_mat))
    # Ring guard: a short bar that overlaps both the handle butt and the ring, so
    # the joint closes instead of leaving a notch.
    parts.append(sweep("guard", [(-0.238, -0.284), (-0.262, -0.320), (-0.278, -0.352)],
                       0.030, 0.024, edge_mat, segments=12))

    blade_outline = [
        (0.030, 0.010),
        (0.120, -0.020),
        (0.220, -0.030),
        (0.310, -0.005),
        (0.372, 0.055),
        (0.405, 0.140),
        (0.410, 0.220),
        (0.402, 0.280),
        (0.386, 0.322),
        (0.372, 0.350),
        (0.356, 0.300),
        (0.344, 0.215),
        (0.305, 0.070),
        (0.245, 0.025),
        (0.160, 0.008),
        (0.065, 0.010),
    ]
    parts.append(extrude_outline("blade", blade_outline, 0.0115, blade_mat, bevel=0.0028))
    # Honed edge: a thin bright band following the concave cutting edge, so the
    # blade shows where it is sharp instead of one flat slab of steel.
    parts.append(sweep("edge", [
        (0.315, 0.098),
        (0.305, 0.070),
        (0.245, 0.025),
        (0.160, 0.008),
        (0.070, 0.010),
    ], 0.0075, 0.0128, edge_steel, segments=10))
    parts.append(cylinder("pivot", 0.030, 0.006, 0.021, 0.033, pin_mat))
    parts.append(cylinder("pivot_screw", 0.030, 0.006, 0.009, 0.038, edge_mat, segments=12))
    return parts


def build_butterfly():
    handle_mat = material("butterfly_handle", BF_HANDLE, metallic=0.25, roughness=0.45)
    green_mat = material("butterfly_blade", BF_GREEN, metallic=0.75, roughness=0.25)
    inlay_mat = material("butterfly_inlay", BF_GREEN_LIGHT, metallic=0.5, roughness=0.35)
    pin_mat = material("butterfly_pin", PIN_STEEL, metallic=0.9, roughness=0.3)

    blade_outline = [
        (0.030, 0.028),
        (0.140, 0.036),
        (0.280, 0.040),
        (0.400, 0.036),
        (0.500, 0.026),
        (0.570, 0.010),
        (0.596, -0.003),
        (0.556, -0.014),
        (0.460, -0.022),
        (0.330, -0.026),
        (0.170, -0.022),
        (0.040, -0.014),
    ]
    parts = [extrude_outline("blade", blade_outline, 0.011, green_mat, bevel=0.0026)]
    parts.append(sweep("edge", [
        (0.080, -0.014),
        (0.240, -0.020),
        (0.420, -0.019),
        (0.545, -0.008),
    ], 0.007, 0.0125, material("butterfly_honed", (0.72, 1.0, 0.85, 1.0), metallic=1.0, roughness=0.1),
        segments=10))

    handle = [
        (0.030, 0.000),
        (-0.050, -0.010),
        (-0.150, -0.035),
        (-0.240, -0.075),
        (-0.300, -0.120),
    ]
    taper = [1.05, 1.0, 0.97, 0.94, 0.9]
    inlay = [
        (-0.010, -0.004),
        (-0.080, -0.020),
        (-0.160, -0.045),
        (-0.245, -0.088),
    ]
    for angle in (36.0, -36.0):
        bar = sweep("handle", handle, 0.058, 0.026, handle_mat, segments=12, taper=taper)
        rotate_z(bar, angle)
        parts.append(bar)
        strip = sweep("inlay", inlay, 0.022, 0.0285, inlay_mat, segments=10)
        rotate_z(strip, angle)
        parts.append(strip)
        screw = cylinder("butt_screw", -0.300, -0.120, 0.015, 0.030, pin_mat, segments=16)
        rotate_z(screw, angle)
        parts.append(screw)

    parts.append(cylinder("pivot", 0.010, 0.000, 0.028, 0.040, pin_mat, segments=20))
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
    triangles = sum(len(o.evaluated_get(bpy.context.evaluated_depsgraph_get()).data.loop_triangles)
                    for o in parts if o.type == 'MESH')
    print(f"{name}: {path} parts={len(parts)}")


def main():
    directory = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(directory, exist_ok=True)

    reset_scene()
    export(build_karambit(), directory, "karambit")

    reset_scene()
    export(build_butterfly(), directory, "butterfly")
    print("done")


main()
