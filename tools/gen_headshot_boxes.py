"""Generate headshot boxes for vanilla mobs from the Minecraft entity models.

The server cannot read a mob's model, so the boxes have to be tables. This script derives them from the
model classes themselves:

  EntityRenderers <clinit>  ->  register(EntityType.X, <Renderer>::new)      (bootstrap MethodHandle)
  <Renderer> ctor           ->  new <Model>(ctx.bakeLayer(...)), plus its scale() factor
  <Model>.createBodyLayer() ->  the "head" part's cubes and its offset chain down to the root

Model space is 16 px per block with Y down; a living entity model is drawn with scale(-1,-1,1) and a
+24 px (1.5 block) translation, so the table is expressed as pixels up from the feet (24 - model_y)
with the model's -Z side as the mob's forward direction.

Output: src/main/java/top/ribs/scguns/common/headshot/GeneratedVanillaHeadshotBoxes.java, which only
fills entity types the hand-written table in BoundingBoxManager does not already cover.
"""

import glob
import os
import re
import subprocess
import sys

JAVAP = r"D:\jdk-21.0.3\bin\javap.exe"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "java", "top", "ribs", "scguns", "common", "headshot",
                   "GeneratedVanillaHeadshotBoxes.java")
MANAGER = os.path.join(ROOT, "src", "main", "java", "top", "ribs", "scguns", "common",
                       "BoundingBoxManager.java")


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
            args = [JAVAP, "-v" if verbose else "-p", "-c", "-classpath", self.jar, cls]
            result = subprocess.run(args, capture_output=True, text=True,
                                    encoding="utf-8", errors="replace")
            self.cache[key] = result.stdout or ""
        return self.cache[key]


NUMBER = re.compile(r"^(?:-?\d+):\s+(.*)$")


def instructions(body):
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


def method_body(text, name):
    lines = text.split("\n")
    for index, line in enumerate(lines):
        stripped = line.strip()
        matches = (name + "(" in line) or stripped.startswith(name + ";") or stripped == name + ";"
        if line.startswith("  ") and matches and not line.startswith("   "):
            body = []
            for follow in lines[index + 1:]:
                if follow.startswith("  ") and not follow.startswith("   "):
                    break
                body.append(follow)
            return "\n".join(body)
    return ""


def candidate_methods(text):
    """Every static method name in a class, so a model that builds its mesh in a helper is still found."""
    names = []
    for line in text.split("\n"):
        m = re.match(r"\s+(?:public|private|protected)\s+static\s+\S+\s+(\w+)\(", line)
        if m and m.group(1) not in names:
            names.append(m.group(1))
    return names


def superclass_of(text):
    for line in text.split("\n"):
        if " class " in line and " extends " in line:
            tail = line[line.rfind(" extends ") + len(" extends "):]
            return tail.split("<")[0].split(" ")[0].strip()
    return None


class Part:
    def __init__(self, name, parent):
        self.name = name
        self.parent = parent
        self.offset = (0.0, 0.0, 0.0)
        self.rotation = (0.0, 0.0, 0.0)
        self.boxes = []


NAME_BEFORE_CREATE = re.compile(r"// String ([A-Za-z_0-9]+)$")


def pop_numbers(stack, count):
    if len(stack) < count:
        return None
    values = stack[-count:]
    del stack[-count:]
    return values


def parse_parts(insns):
    """Simulates the numeric operand stack so texOffs/bipush noise cannot leak into addBox/PartPose values."""
    parts = {}
    vars_ = {}
    stack = []
    pending_name = None
    pending_parent = None
    pending_boxes = []
    pending_offset = None
    last_aload = None

    for index, insn in enumerate(insns):
        m = NAME_BEFORE_CREATE.search(insn)
        if m and index + 1 < len(insns) and "CubeListBuilder.create" in insns[index + 1]:
            pending_name = m.group(1)
            pending_parent = last_aload
            pending_boxes = []
            pending_offset = None
            stack = []
            continue

        if "CubeListBuilder.create" in insn:
            stack = []
            continue

        if "CubeDeformation.\"<init>\":(FFF)V" in insn:
            pop_numbers(stack, 3)
            continue

        if "CubeDeformation.\"<init>\":(F)V" in insn:
            pop_numbers(stack, 1)
            continue

        if "CubeListBuilder.texOffs" in insn:
            pop_numbers(stack, 2)
            continue

        if "CubeListBuilder.addBox" in insn:
            values = pop_numbers(stack, 6)
            if values:
                pending_boxes.append(tuple(values))
            continue

        if "PartPose.offsetAndRotation" in insn:
            values = pop_numbers(stack, 6)
            if values:
                pending_offset = (values[0], values[1], values[2])
            continue

        if "PartPose.offset" in insn:
            values = pop_numbers(stack, 3)
            if values:
                pending_offset = (values[0], values[1], values[2])
            continue

        m = re.match(r"aload_?\s*(\d+)", insn)
        if m:
            last_aload = int(m.group(1))
            continue

        if "PartDefinition.addOrReplaceChild" in insn:
            if pending_name:
                part = Part(pending_name, vars_.get(pending_parent) if pending_parent is not None else None)
                if pending_offset:
                    part.offset = pending_offset
                part.boxes = list(pending_boxes)
                parts[pending_name] = part
                vars_["_pending"] = pending_name
            pending_name = None
            stack = []
            continue

        m = re.match(r"astore_?\s*(\d+)", insn)
        if m:
            slot = int(m.group(1))
            if "_pending" in vars_:
                vars_[slot] = vars_.pop("_pending")
            continue

        value = numeric_operand(insn)
        if value is not None:
            stack.append(value)

    return parts


def head_of(parts):
    for name, part in parts.items():
        if name.lower() == "head" and part.boxes:
            return part
    candidates = [p for p in parts.values() if "head" in p.name.lower() and p.boxes]
    if candidates:
        candidates.sort(key=lambda p: len(p.name))
        return candidates[0]
    return None


def geometry_from_text(text):
    for name in candidate_methods(text):
        body = method_body(text, name)
        if not body or "PartDefinition.addOrReplaceChild" not in body:
            continue
        parts = parse_parts(instructions(body))
        head = head_of(parts)
        if head is None:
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
        parent = superclass_of(text)
        if parent:
            queue.append(parent)
    return None


def renderer_scale(javap, renderer_class):
    text = javap.text(renderer_class)
    body = method_body(text, "scale")
    if not body:
        return 1.0
    # The body computes its factor from a literal (the villager's 0.9375) or from an entity value with a literal
    # base (the phantom's 1 + 0.15 * size). Take the first number before PoseStack.scale.
    for insn in instructions(body):
        if "PoseStack.scale:(FFF)V" in insn:
            break
        value = numeric_operand(insn)
        if value is not None:
            return value
    return 1.0


def parse_renderers(javap):
    text = javap.text("net.minecraft.client.renderer.entity.EntityRenderers")
    clinit = method_body(text, "static {}")
    if not clinit:
        return {}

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
            mm = re.search(r"REF_newInvokeSpecial (\S+?)\.", line)
            if mm:
                boot[current] = "NEW:" + mm.group(1).split("/")[-1].split(".")[-1]
                continue
            mm = re.search(r"REF_invokeStatic (\S+?)\.(\S+?):", line)
            if mm:
                boot[current] = "STATIC:" + mm.group(1).split("/")[-1] + "." + mm.group(2)

    lambda_bodies = {}
    for value in boot.values():
        if value and value.startswith("LAMBDA:"):
            lambda_bodies[value] = method_body(text, "lambda$static$" + value.split(":")[1])

    result = {}
    last_type = None
    for insn in instructions(clinit):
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
                cm = re.search(r"// class (\S*?/?[A-Za-z0-9_$]+Renderer)$", lambda_bodies.get(value, ""), re.M)
                if cm:
                    renderer = cm.group(1).split("/")[-1]
            if renderer:
                result[last_type] = renderer
            last_type = None
    return result


def model_of_renderer(javap, renderer_simple):
    model_ref = re.compile(r"(?:class|Method) ([A-Za-z0-9_$/]+/[A-Za-z0-9_$]+Model)")
    declaration = javap.text("net.minecraft.client.renderer.entity." + renderer_simple)
    if declaration:
        for line in declaration.split("\n"):
            if " class " in line and "extends" in line:
                m = re.search(r"extends\s+\S+?<[^,>]+,\s*([A-Za-z0-9_$./]+Model)", line)
                if m:
                    return m.group(1)
                break
    queue = ["net.minecraft.client.renderer.entity." + renderer_simple]
    seen = set()
    while queue:
        cls = queue.pop(0)
        if cls in seen:
            continue
        seen.add(cls)
        text = javap.text(cls)
        if not text:
            continue
        ctor = ""
        for line in text.split("\n"):
            if line.startswith("  public ") and "(" in line and line.rstrip().endswith(";"):
                ctor = method_body(text, line.strip().split("(")[0].split()[-1])
                break
        m = model_ref.search(ctor)
        if m:
            return m.group(1)
        parent = superclass_of(text)
        if parent and parent.startswith("net.minecraft.client.renderer.entity"):
            queue.append(parent)
    return None


def entity_classes(javap):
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
        parent = superclass_of(text) if text else None
        if parent:
            queue.append(parent)
    return False


def hand_written_types():
    types = set()
    if not os.path.exists(MANAGER):
        return types
    with open(MANAGER, encoding="utf-8") as handle:
        for line in handle:
            if "registerHeadshotBox" in line:
                m = re.search(r"EntityType\.([A-Z_0-9]+)", line)
                if m:
                    types.add(m.group(1))
    return types


def simple(name):
    return name.split("/")[-1].split(".")[-1]


def fmt(value):
    if value == int(value):
        return "%dF" % int(value)
    return ("%.4f" % value).rstrip("0").rstrip(".") + "F"


def main():
    jar = find_jar()
    javap = Javap(jar)
    renderers = parse_renderers(javap)
    print("entity types with a renderer: %d" % len(renderers))

    hand = hand_written_types()
    entity_types = entity_classes(javap)
    living_cache = {}
    rows = []
    for field, renderer in sorted(renderers.items()):
        if field in hand or not renderer.endswith("Renderer"):
            continue
        entity_class = entity_types.get(field)
        if not entity_class:
            continue
        if field not in living_cache:
            living_cache[field] = is_living(javap, entity_class)
        if not living_cache[field]:
            continue
        model = model_of_renderer(javap, renderer)
        if not model:
            continue
        geometry = head_geometry(javap, model.replace("/", "."))
        if not geometry:
            continue
        x0, y0, z0, x1, y1, z1 = geometry
        scale = renderer_scale(javap, "net.minecraft.client.renderer.entity." + renderer)
        rows.append(dict(field=field, model=simple(model), scale=scale,
                         width=x1 - x0, height=y1 - y0, bottom=24.0 - y1,
                         forward=-((z0 + z1) / 2.0)))

    print("models with a head and no hand-written box: %d" % len(rows))
    for row in rows:
        if row["field"] in ("RAVAGER", "BREEZE", "DOLPHIN", "ALLAY", "GUARDIAN"):
            print("  %-10s %-18s w=%5.1f h=%5.1f bottom=%5.1f forward=%5.1f scale=%.3f"
                  % (row["field"], row["model"], row["width"], row["height"],
                     row["bottom"], row["forward"], row["scale"]))

    lines = [
        "package top.ribs.scguns.common.headshot;",
        "",
        "import net.minecraft.world.entity.EntityType;",
        "import top.ribs.scguns.common.BoundingBoxManager;",
        "",
        "/**",
        " * Generated by {@code tools/gen_headshot_boxes.py} from the vanilla entity models - do not edit by hand.",
        " *",
        " * <p>Each box is measured from the model's {@code head} part: width/height in model pixels, its bottom",
        " * as pixels above the feet (the renderer's +24 px / 1.5 block translation), and how far in front of",
        " * the entity centre it sits (the model's -Z direction). The last value is the renderer's own",
        " * {@code scale()} factor, which shrinks a few models (the villager's 0.9375, for example).</p>",
        " *",
        " * <p>Only entity types the hand-written table in {@link BoundingBoxManager} does not already cover are",
        " * registered here, so this can never override a tuned entry.</p>",
        " */",
        "public final class GeneratedVanillaHeadshotBoxes {",
        "   private GeneratedVanillaHeadshotBoxes() {",
        "   }",
        "",
        "   public static void register() {",
    ]
    for row in rows:
        lines.append("      BoundingBoxManager.registerHeadshotBox(EntityType.%s,"
                     % row["field"])
        lines.append("         new ModelHeadshotBox(%s, %s, %s, %s, %s));"
                     % (fmt(row["width"]), fmt(row["height"]), fmt(row["bottom"]),
                        fmt(row["forward"]), fmt(row["scale"])))
    lines.append("   }")
    lines.append("}")

    with open(OUT, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(lines) + "\n")
    print("wrote " + OUT)


if __name__ == "__main__":
    main()
