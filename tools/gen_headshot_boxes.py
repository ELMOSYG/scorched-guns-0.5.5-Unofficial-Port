"""Generate headshot boxes for vanilla mobs from the Minecraft entity models.

The server cannot read a mob's model, so the boxes have to be tables. Writing them by hand is what the
mod did until now, and it missed mobs (the ravager's head sits far in front and below its eyes). This
script derives the table from the model classes themselves:

  EntityRenderers <clinit>  ->  register(EntityType.X, <Renderer>::new)
  <Renderer> ctor           ->  new <Model>(ctx.bakeLayer(...)), plus its scale() factor
  <Model>.createBodyLayer() ->  the "head" part's cubes and the offset chain down from the root

Model space is 16 px per block with Y down; a living entity model is drawn with scale(-1,-1,1) and a
+24 px (1.5 block) translation, which is why the tables in BoundingBoxManager express everything as
"pixels up from the feet" (24 - model_y), and the model's -Z side is the mob's forward direction.

Output: src/main/java/top/ribs/scguns/common/headshot/GeneratedVanillaHeadshotBoxes.java, which only
fills entity types that the hand-written table does not already cover.
"""

import glob
import os
import re
import subprocess
import sys

JAVAP = r"D:\jdk-21.0.3\bin\javap.exe"
OUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "src", "main", "java", "top", "ribs", "scguns", "common", "headshot",
    "GeneratedVanillaHeadshotBoxes.java",
)


def find_jar():
    root = os.path.expanduser("~/.gradle/caches/neoformruntime")
    jars = glob.glob(os.path.join(root, "**", "compiledWithNeoForge_*_output.jar"), recursive=True)
    if not jars:
        raise SystemExit("no mapped Minecraft jar found under " + root)
    return max(jars, key=os.path.getsize)


class Javap:
    def __init__(self, jar):
        self.jar = jar
        self.cache = {}

    def text(self, cls, verbose=False):
        key = (cls, verbose)
        if key not in self.cache:
            args = [JAVAP, "-p", "-c", "-classpath", self.jar, cls]
            if verbose:
                args.insert(2, "-v")
                args = [JAVAP, "-v", "-p", "-c", "-classpath", self.jar, cls]
            result = subprocess.run(args, capture_output=True, text=True,
                                    encoding="utf-8", errors="replace")
            self.cache[key] = result.stdout or ""
        return self.cache[key]


NUMBER = re.compile(r"^(?:-?\d+):\s+(.*)$")


def instructions(body):
    """Strips the bytecode offsets from a javap -c method body."""
    out = []
    for line in body.split("\n"):
        m = NUMBER.match(line.strip())
        if m:
            out.append(m.group(1).strip())
    return out


def numeric_operand(insn):
    if insn.startswith("fconst_"):
        return float(insn.split("_")[1])
    if insn.startswith("iconst_"):
        return float(insn.split("_")[1])
    if insn.startswith("bipush") or insn.startswith("sipush"):
        return float(insn.split()[-1])
    m = re.search(r"// float (-?[\d.E-]+)f$", insn)
    if m:
        return float(m.group(1))
    m = re.search(r"// double (-?[\d.E-]+)d$", insn)
    if m:
        return float(m.group(1))
    m = re.search(r"// int (-?\d+)$", insn)
    if m:
        return float(m.group(1))
    return None


def method_body(text, name, signature_hint=""):
    lines = text.split("\n")
    for index, line in enumerate(lines):
        stripped = line.strip()
        matches_name = (name + "(" in line) or stripped.startswith(name + ";") or stripped == name + ";"
        if line.startswith("  ") and matches_name and not line.startswith("   "):
            body = []
            for follow in lines[index + 1:]:
                if follow.startswith("  ") and not follow.startswith("   "):
                    break
                body.append(follow)
            return "\n".join(body)
    return ""


def floats_back(insns, end, count):
    values = []
    k = end - 1
    while k >= 0 and len(values) < count:
        value = numeric_operand(insns[k])
        if value is not None:
            values.append(value)
        k -= 1
    values.reverse()
    return values if len(values) == count else None


class Part:
    def __init__(self, name, parent):
        self.name = name
        self.parent = parent
        self.offset = (0.0, 0.0, 0.0)
        self.rotation = (0.0, 0.0, 0.0)
        self.boxes = []


NAME_BEFORE_CREATE = re.compile(r'// String ([A-Za-z_0-9]+)$')


def parse_parts(insns):
    parts = {}
    vars_ = {}
    pending_name = None
    pending_boxes = []
    pending_offset = None
    pending_rotation = None
    last_aload = None

    for index, insn in enumerate(insns):
        m = NAME_BEFORE_CREATE.search(insn)
        if m and index + 1 < len(insns) and "CubeListBuilder.create" in insns[index + 1]:
            pending_name = m.group(1)
            pending_boxes = []
            pending_offset = None
            pending_rotation = None
            continue

        if "CubeListBuilder.addBox" in insn:
            values = floats_back(insns, index, 6)
            if values:
                pending_boxes.append(tuple(values))
            continue

        if "PartPose.offsetAndRotation" in insn:
            values = floats_back(insns, index, 6)
            if values:
                pending_offset = (values[0], values[1], values[2])
                pending_rotation = (values[3], values[4], values[5])
            continue

        if "PartPose.offset" in insn:
            values = floats_back(insns, index, 3)
            if values:
                pending_offset = (values[0], values[1], values[2])
                pending_rotation = (0.0, 0.0, 0.0)
            continue

        m = re.match(r"aload(?:_(\d+)| (\d+))", insn)
        if m:
            last_aload = int(m.group(1) or m.group(2))
            continue

        if "PartDefinition.addOrReplaceChild" in insn:
            if pending_name:
                parent = vars_.get(last_aload)
                part = Part(pending_name, parent)
                if pending_offset:
                    part.offset = pending_offset
                if pending_rotation:
                    part.rotation = pending_rotation
                part.boxes = list(pending_boxes)
                parts[pending_name] = part
            pending_name = None
            continue

        m = re.match(r"astore(?:_(\d+)| (\d+))", insn)
        if m and pending_name is None:
            # the stored value belongs to the part that was just added
            pass
    return parts


def parse_parts_with_vars(insns):
    """Same as parse_parts but also records the local variable each PartDefinition lands in."""
    parts = {}
    vars_ = {}
    pending_name = None
    pending_boxes = []
    pending_offset = None
    pending_rotation = None
    last_aload = None

    for index, insn in enumerate(insns):
        m = NAME_BEFORE_CREATE.search(insn)
        if m and index + 1 < len(insns) and "CubeListBuilder.create" in insns[index + 1]:
            pending_name = m.group(1)
            pending_boxes = []
            pending_offset = None
            pending_rotation = None
            continue

        if "CubeListBuilder.addBox" in insn:
            values = floats_back(insns, index, 6)
            if values:
                pending_boxes.append(tuple(values))
            continue

        if "PartPose.offsetAndRotation" in insn:
            values = floats_back(insns, index, 6)
            if values:
                pending_offset = (values[0], values[1], values[2])
                pending_rotation = (values[3], values[4], values[5])
            continue

        if "PartPose.offset" in insn:
            values = floats_back(insns, index, 3)
            if values:
                pending_offset = (values[0], values[1], values[2])
                pending_rotation = (0.0, 0.0, 0.0)
            continue

        m = re.match(r"aload(?:_(\d+)| (\d+))", insn)
        if m:
            last_aload = int(m.group(1) or m.group(2))
            continue

        if "PartDefinition.addOrReplaceChild" in insn:
            if pending_name:
                parent = vars_.get(last_aload)
                part = Part(pending_name, parent)
                if pending_offset:
                    part.offset = pending_offset
                if pending_rotation:
                    part.rotation = pending_rotation
                part.boxes = list(pending_boxes)
                parts[pending_name] = part
                # the next astore stores this part
                vars_["_pending"] = pending_name
            pending_name = None
            continue

        m = re.match(r"astore(?:_(\d+)| (\d+))", insn)
        if m:
            slot = int(m.group(1) or m.group(2))
            if "_pending" in vars_:
                vars_[slot] = vars_.pop("_pending")
            continue

    return parts


def candidate_methods(text):
    """Every static method name in a class, so a model that builds its mesh in a helper is still found."""
    names = []
    for line in text.split("\n"):
        m = re.match(r"\s+(?:public|private|protected)\s+static\s+\S+\s+(\w+)\(", line)
        if m and m.group(1) not in names:
            names.append(m.group(1))
    return names


def geometry_from_text(text):
    for name in candidate_methods(text):
        body = method_body(text, name)
        if not body or "PartDefinition.addOrReplaceChild" not in body:
            continue
        parts = parse_parts_with_vars(instructions(body))
        head = None
        for part_name, part in parts.items():
            if part_name.lower() == "head" and part.boxes:
                head = part
                break
        if head is None:
            candidates = [p for p in parts.values() if "head" in p.name.lower() and p.boxes]
            if candidates:
                candidates.sort(key=lambda p: len(p.name))
                head = candidates[0]
        if head is None or not head.boxes:
            continue

        ox = oy = oz = 0.0
        node = head
        seen = set()
        while node is not None and node.name not in seen:
            seen.add(node.name)
            ox += node.offset[0]
            oy += node.offset[1]
            oz += node.offset[2]
            node = parts.get(node.parent) if node.parent else None

        x0 = y0 = z0 = float("inf")
        x1 = y1 = z1 = float("-inf")
        for cube in head.boxes:
            bx, by, bz, sx, sy, sz = cube
            x0, x1 = min(x0, bx + ox), max(x1, bx + sx + ox)
            y0, y1 = min(y0, by + oy), max(y1, by + sy + oy)
            z0, z1 = min(z0, bz + oz), max(z1, bz + sz + oz)
        return x0, y0, z0, x1, y1, z1
    return None


def head_geometry(javap, model_class):
    queue = [model_class]
    seen = set()
    while queue:
        cls = queue.pop(0)
        if cls in seen or not cls.startswith("net.minecraft"):
            continue
        seen.add(cls)
        text = javap.text(cls)
        if not text:
            continue
        geometry = geometry_from_text(text)
        if geometry:
            return geometry
        parent = None
        for line in text.split("\n"):
            if " class " in line and " extends " in line:
                tail = line[line.rfind(" extends ") + len(" extends "):]
                parent = tail.split("<")[0].split(" ")[0].strip()
                break
        if parent:
            queue.append(parent)
    return None


def renderer_scale(javap, renderer_class):
    text = javap.text(renderer_class)
    body = method_body(text, "scale")
    if not body:
        return 1.0
    # The scale() body usually computes its factor from a constant (the villager's 0.9375) or an entity value
    # (the phantom's 1 + 0.15 * size). Take the first numeric literal before PoseStack.scale, which is that base.
    for insn in instructions(body):
        if "PoseStack.scale:(FFF)V" in insn:
            break
        value = numeric_operand(insn)
        if value is not None:
            return value
    return 1.0


def entity_classes(javap):
    """EntityType field -> the entity class it is typed with, from the field declarations."""
    text = javap.text("net.minecraft.world.entity.EntityType")
    mapping = {}
    for line in text.split("\n"):
        m = re.search(r"EntityType<([^>]+)> ([A-Z_0-9]+);", line)
        if m:
            mapping[m.group(2)] = m.group(1)
    return mapping


def is_living(javap, entity_class):
    queue = [entity_class]
    seen = set()
    while queue:
        cls = queue.pop(0)
        if cls in seen or not cls.startswith("net.minecraft"):
            continue
        seen.add(cls)
        if cls == "net.minecraft.world.entity.LivingEntity":
            return True
        text = javap.text(cls)
        if not text:
            continue
        for line in text.split("\n"):
            if " class " in line and " extends " in line:
                tail = line[line.rfind(" extends ") + len(" extends "):]
                queue.append(tail.split("<")[0].split(" ")[0].strip())
                break
    return False


def parse_renderers(javap):
    text = javap.text("net.minecraft.client.renderer.entity.EntityRenderers")
    clinit = method_body(text, "static {}") or method_body(text, "static")
    if not clinit:
        return {}
    clinit_insns = instructions(clinit)

    # bootstrap index -> lambda method, from the verbose dump
    verbose = javap.text("net.minecraft.client.renderer.entity.EntityRenderers", verbose=True)
    boot = {}
    if "BootstrapMethods:" in verbose:
        section = verbose.split("BootstrapMethods:", 1)[1]
        current = None
        for line in section.split("\n"):
            m = re.match(r"\s*(\d+): #\d+", line)
            if m:
                current = int(m.group(1))
                boot[current] = None
                continue
            if current is None:
                continue
            if "lambda$static$" in line:
                mm = re.search(r"lambda\$static\$(\d+)", line)
                if mm:
                    boot[current] = "LAMBDA:" + mm.group(1)
                continue
            mm = re.search(r"REF_newInvokeSpecial (\S+?)\." , line)
            if mm:
                boot[current] = "NEW:" + mm.group(1).split("/")[-1]
                continue
            mm = re.search(r"REF_invokeStatic (\S+?)\.(\S+?):", line)
            if mm:
                boot[current] = "STATIC:" + mm.group(1).replace("/", ".") + "." + mm.group(2)
    lambda_bodies = {}
    for value in boot.values():
        if value and value.startswith("LAMBDA:"):
            name = "lambda$static$" + value.split(":")[1]
            lambda_bodies[value] = method_body(text, name)

    result = {}
    last_type = None
    for insn in clinit_insns:
        m = re.search(r"EntityType\.([A-Z_0-9]+):", insn)
        if m and "getstatic" in insn:
            last_type = m.group(1)
            continue
        m = re.search(r"// InvokeDynamic #(\d+):", insn)
        if m and "invokedynamic" in insn and last_type:
            value = boot.get(int(m.group(1)))
            renderer = None
            if value and value.startswith("NEW:"):
                renderer = value[4:]
            elif value and value.startswith("LAMBDA:"):
                body = lambda_bodies.get(value, "")
                cm = re.search(r"new \S*?/?([A-Za-z0-9_$]+Renderer)", body)
                if cm:
                    renderer = cm.group(1)
            if renderer:
                result[last_type] = renderer
            last_type = None
    return result


def model_of_renderer(javap, renderer_simple):
    candidates = [
        "net.minecraft.client.renderer.entity." + renderer_simple,
    ]
    text = ""
    for cls in candidates:
        text = javap.text(cls)
        if text:
            break
    if not text:
        return None
    body = method_body(text, renderer_simple.split(".")[-1]) or method_body(text, renderer_simple)
    # constructor: javap prints "public net...FooRenderer(net...Context);"
    ctor = ""
    for line in text.split("\n"):
        if line.startswith("  public ") and "(" in line and line.rstrip().endswith(";"):
            ctor = method_body(text, line.strip().split("(")[0].split()[-1])
            break
    model_ref = re.compile(r"(?:class|Method) ([A-Za-z0-9_$/]+Model)")
    for chunk in (ctor, text):
        m = model_ref.search(chunk)
        if m:
            return m.group(1)
    return None


def simple(name):
    return name.split("/")[-1].split(".")[-1]


def main():
    jar = find_jar()
    javap = Javap(jar)
    renderers = parse_renderers(javap)
    print("entity types with a renderer: %d" % len(renderers))

    hand_written = set()
    manager_path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                                "src", "main", "java", "top", "ribs", "scguns", "common",
                                "BoundingBoxManager.java")
    if os.path.exists(manager_path):
        with open(manager_path, encoding="utf-8") as handle:
            for line in handle:
                if "registerHeadshotBox" in line:
                    m = re.search(r"EntityType\.([A-Z_0-9]+)", line)
                    if m:
                        hand_written.add(m.group(1))

    entity_types = entity_classes(javap)
    living = {}
    rows = []
    for entity_field, renderer in sorted(renderers.items()):
        entity_class = entity_types.get(entity_field)
        if not entity_class:
            continue
        if entity_field in hand_written:
            continue
        if entity_field not in living:
            living[entity_field] = is_living(javap, entity_class)
        if not living[entity_field]:
            continue
        if not renderer.endswith("Renderer"):
            continue
        model = model_of_renderer(javap, renderer)
        if not model:
            continue
        geometry = head_geometry(javap, model.replace("/", "."))
        if not geometry:
            continue
        x0, y0, z0, x1, y1, z1 = geometry
        scale = renderer_scale(javap, "net.minecraft.client.renderer.entity." + renderer)
        width = (x1 - x0)
        height = (y1 - y0)
        bottom = 24.0 - y1
        forward = -((z0 + z1) / 2.0)
        if height <= 0 or width <= 0:
            continue
        rows.append(dict(field=entity_field, model=simple(model.replace("/", ".")), scale=scale,
                         width=width, height=height, bottom=bottom, forward=forward))

    print("models with a head: %d" % len(rows))
    # sanity check against a few hand-written entries
    for row in rows:
        if row["field"] in ("ZOMBIE", "SKELETON", "RAVAGER", "VILLAGER", "PIG"):
            print("  %-12s model=%-22s w=%5.1f h=%5.1f bottom=%5.1f forward=%5.1f scale=%.3f"
                  % (row["field"], row["model"], row["width"], row["height"],
                     row["bottom"], row["forward"], row["scale"]))

    lines = []
    lines.append("package top.ribs.scguns.common.headshot;")
    lines.append("")
    lines.append("import net.minecraft.world.entity.EntityType;")
    lines.append("import top.ribs.scguns.common.BoundingBoxManager;")
    lines.append("")
    lines.append("/**")
    lines.append(" * Generated by {@code tools/gen_headshot_boxes.py} from the vanilla entity models - do not edit by hand.")
    lines.append(" *")
    lines.append(" * <p>Each box is measured from the model's {@code head} part: width/height in model pixels, its bottom")
    lines.append(" * as pixels above the feet (the renderer's +24 px / 1.5 block translation), and how far in front of")
    lines.append(" * the entity centre it sits (the model's -Z direction). The factor after the box is the renderer's own")
    lines.append(" * {@code scale()} value, which shrinks some models (the villager's 0.9375, for example).</p>")
    lines.append(" *")
    lines.append(" * <p>Only entity types the hand-written table in {@link BoundingBoxManager} does not already cover are")
    lines.append(" * registered here, so this can never override a tuned entry.</p>")
    lines.append(" */")
    lines.append("public final class GeneratedVanillaHeadshotBoxes {")
    lines.append("   private GeneratedVanillaHeadshotBoxes() {")
    lines.append("   }")
    lines.append("")
    lines.append("   public static void register() {")
    for row in rows:
        lines.append("      BoundingBoxManager.registerHeadshotBox(EntityType.%s,"
                     % row["field"])
        lines.append("         new ModelHeadshotBox(%s, %s, %s, %s, %s));"
                     % (fmt(row["width"]), fmt(row["height"]), fmt(row["bottom"]),
                        fmt(row["forward"]), fmt(row["scale"])))
    lines.append("   }")
    lines.append("}")
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(lines) + "\n")
    print("wrote " + OUT)


def fmt(value):
    return ("%.4f" % value).rstrip("0").rstrip(".") + "F" if value != int(value) else "%dF" % int(value)


if __name__ == "__main__":
    main()
