package dev.trellis.studio;

import dev.trellis.core.Probe;
import org.teavm.jso.JSExport;

public final class Bridge {
    @JSExport
    public static String probe(String in) { return Probe.run(in); }

    public static void main(String[] args) {}
}
