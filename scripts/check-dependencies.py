#!/usr/bin/env python3
"""Check Maven dependency groups in all modules, including optional profiles."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
parent = ET.parse(root / "pom.xml").getroot()
violations = []
for pom in sorted(root.rglob("pom.xml")):
    if "target" in pom.relative_to(root).parts:
        continue
    project = ET.parse(pom).getroot()
    properties = {p.tag.split("}")[-1]: p.text for model in (parent, project)
                  for p in model.findall("{*}properties/*")}
    for node in project.findall(".//{*}dependency") + project.findall("{*}parent"):
        group = node.findtext("{*}groupId", "").strip()
        if group.startswith("${") and group.endswith("}"):
            group = properties.get(group[2:-1], group)
        if group == "org.dynamisengine" or group.startswith("org.dynamisengine."):
            violations.append(f"{pom.relative_to(root)}: forbidden {group}:{node.findtext('{*}artifactId')}")
if violations:
    sys.exit("\n".join(violations))
print("PASS: FastNoiseLite Nouveau has no Dynamis dependency")
