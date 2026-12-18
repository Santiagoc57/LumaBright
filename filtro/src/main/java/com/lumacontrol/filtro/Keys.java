package com.lumacontrol.filtro;

import java.io.*;
import java.util.*;
import java.util.function.Function;

/**
 * What the app knows about a photo hangs from Android's number for it, and another phone gives other numbers.
 * This finds the same photo again by name + size, and rewrites the numbers. Plain Java, covered by unit tests.
 */
final class Keys implements Function<String, String> {
    private final Map<String, String> was, now; private final Map<String, Deque<String>> byFile = new HashMap<>(); private final Set<String> bin, dear; private final Map<String, String> memo = new HashMap<>();
    /** was / now: number → «name|size» then and today · bin: numbers in this phone's trash · dear: examples of your people and pets, never dropped. */
    Keys(Map<String, String> was, Map<String, String> now, Set<String> bin, Set<String> dear) {
        this.was = was; this.now = now; this.bin = bin; this.dear = dear; Set<String> same = new HashSet<>();
        for (Map.Entry<String, String> e : was.entrySet()) if (e.getValue().equals(now.get(e.getKey()))) same.add(e.getKey());
        for (String id : new TreeSet<>(now.keySet())) if (!same.contains(id)) byFile.computeIfAbsent(now.get(id), x -> new ArrayDeque<>()).add(id);
    }
    /** Today's number, «b…» for an example whose photo is gone (its face or look is still useful), or null: forget it. */
    @Override public String apply(String id) {
        if (memo.containsKey(id)) return memo.get(id); String r = null, f = was.get(id);
        if (f != null) { if (f.equals(now.get(id))) r = id; else { Deque<String> q = byFile.get(f); if (q != null && !q.isEmpty()) r = q.poll(); } }
        if (r == null && bin.contains(id)) r = id;
        if (r == null && dear.contains(id)) r = id.startsWith("b") ? id : "b" + id;
        memo.put(id, r); return r;
    }
    Set<String> set(Collection<String> s) { Set<String> o = new HashSet<>(); for (String x : s) { int i = x.indexOf('|'); String k = apply(i < 0 ? x : x.substring(0, i)); if (k != null) o.add(i < 0 ? k : k + x.substring(i)); } return o; }
    /** Text files: the number is the line, or what comes before the space. */
    void lines(InputStream in, OutputStream out) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8")); Writer w = new BufferedWriter(new OutputStreamWriter(out, "UTF-8")); String l;
        while ((l = r.readLine()) != null) { l = l.trim(); if (l.isEmpty()) continue; int i = l.indexOf(' '); String k = apply(i < 0 ? l : l.substring(0, i)); if (k != null) w.write(k + (i < 0 ? "" : l.substring(i)) + "\n"); } w.flush();
    }
    /** Binary files: number + bytes. each > 0: that many; each < 0: a count byte, then count × −each. A half-written last record is left out. */
    void records(InputStream in, OutputStream out, int each) throws IOException {
        DataInputStream i = new DataInputStream(new BufferedInputStream(in)); DataOutputStream o = new DataOutputStream(new BufferedOutputStream(out));
        try { while (true) { String id = i.readUTF(); int n = each < 0 ? i.readUnsignedByte() : 1; byte[] b = new byte[n * Math.abs(each)]; i.readFully(b); String k = apply(id); if (k == null) continue; o.writeUTF(k); if (each < 0) o.writeByte(n); o.write(b); } } catch (EOFException ignored) {}
        o.flush();
    }
}
