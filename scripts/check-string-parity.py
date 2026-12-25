import re
import sys
import xml.etree.ElementTree as ET

PATTERN = re.compile(
    r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaAtT%]")


def load(path):
    root = ET.parse(path).getroot()
    out = {}
    for element in root:
        if element.tag == "string":
            out[element.attrib["name"]] = "".join(element.itertext())
    return out


def main():
    english = load("res/values/strings.xml")
    arabic = load("res/values-ar/strings.xml")
    missing = sorted(set(english) - set(arabic))
    extra = sorted(set(arabic) - set(english))
    mismatches = [
        (key, sorted(PATTERN.findall(english[key])),
         sorted(PATTERN.findall(arabic[key])))
        for key in sorted(set(english) & set(arabic))
        if sorted(PATTERN.findall(english[key]))
        != sorted(PATTERN.findall(arabic[key]))
    ]
    if missing or extra or mismatches:
        print("Missing in AR:", missing)
        print("Extra in AR:", extra)
        print("Placeholder mismatches:", mismatches)
        return 1
    print("String parity OK: %d strings" % len(english))
    return 0


if __name__ == "__main__":
    sys.exit(main())
