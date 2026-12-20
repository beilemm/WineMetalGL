#!/usr/bin/env python3
"""Generate the exported OpenGL entry points of the iOS bridge.

Reads the Khronos registry and writes:
  gl_names.gen.h  - the list of command names and their count
  gl_exports.gen.S - one tiny arm64 stub per command (jump through a lazily filled slot table)
"""
import re
import sys

registry, out_dir = sys.argv[1], sys.argv[2]
text = open(registry, encoding="utf-8").read()
names = sorted(set(re.findall(r"<command[^>]*>\s*<proto[^>]*>.*?<name>(\w+)</name>", text, re.S)))
if not names or len(names) > 8000:
    sys.exit("unexpected command count: %d" % len(names))

with open(out_dir + "/gl_names.gen.h", "w") as h:
    h.write("#pragma once\n")
    h.write("#define WMGL_BRIDGE_GL_COUNT %d\n" % len(names))
    h.write("static const char *const bridge_gl_names[WMGL_BRIDGE_GL_COUNT] = {\n")
    for n in names:
        h.write('    "%s",\n' % n)
    h.write("};\n")

with open(out_dir + "/gl_exports.gen.S", "w") as s:
    s.write(".text\n")
    for i, n in enumerate(names):
        s.write(".globl _%s\n.p2align 2\n_%s:\n" % (n, n))
        s.write("    adrp x17, _bridge_slots@PAGE\n")
        s.write("    add x17, x17, _bridge_slots@PAGEOFF\n")
        s.write("    mov x16, #%d\n" % (i * 8))
        s.write("    ldr x16, [x17, x16]\n")
        s.write("    cbz x16, Lslow_%d\n" % i)
        s.write("    br x16\n")
        s.write("Lslow_%d:\n" % i)
        s.write("    mov x16, #%d\n" % i)
        s.write("    b _wmgl_bridge_slow_path\n")
print("generated %d entry points" % len(names))
