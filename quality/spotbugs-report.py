"""Prints SpotBugs findings. Exit 0 clean, 1 findings, 2 a module with classes has no report."""
import pathlib, sys, xml.etree.ElementTree as ET
mods = [pathlib.Path(p) for p in sys.argv[1:]] or [p.parent for r in ("services", "platform") for p in pathlib.Path(r).glob("*/pom.xml")]
found = missing = 0
for mod in mods:
    report = mod / "target/spotbugsXml.xml"
    if not report.exists():
        if any((mod / "target/classes").rglob("*.class")):
            print(f"{mod}: no SpotBugs report"); missing = 1
        continue
    for bug in ET.parse(report).getroot().iter("BugInstance"):
        line = bug.find("SourceLine")
        if line is None: line = bug.find(".//SourceLine")
        where = f"{line.get('sourcefile')}:{line.get('start', '?')}" if line is not None else "?"
        print(f"{'HIGH' if bug.get('priority') == '1' else 'MEDIUM'} {mod} {where} {bug.get('type')}"); found = 1
sys.exit(2 if missing else found)
