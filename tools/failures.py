"""Prints failed tests from Gradle's XML reports."""
import pathlib, xml.etree.ElementTree as E
for f in pathlib.Path(__file__).resolve().parent.parent.glob("*/build/test-results/test/*.xml"):
    for c in E.parse(f).getroot().iter("testcase"):
        for x in c.findall("failure") + c.findall("skipped"): # MockBukkit skips a test when it lacks a method
            t = x.text.splitlines()
            print("##", c.get("classname").split(".")[-1], c.get("name"), "\n  ", x.get("message", "")[:700], "\n  ", *[l.strip() for l in t if "dev.trellis" in l][:5])
