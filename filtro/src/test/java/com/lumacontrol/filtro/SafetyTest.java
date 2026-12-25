package com.lumacontrol.filtro;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.Environment;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Where a mistake costs photos: the trash, the rules, the copies and the backup. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34, application = android.app.Application.class)
public class SafetyTest {
    private Context c; private File sd;
    private static final String WA = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/";
    @Before public void clean() { c = RuntimeEnvironment.getApplication(); sd = Environment.getExternalStorageDirectory(); wipe(new File(sd, "LumaFiltro")); wipe(new File(sd, "Android/media")); }
    private static void wipe(File f) { File[] l = f.listFiles(); if (l != null) for (File x : l) wipe(x); f.delete(); }
    private static void write(File f, String s) throws IOException { f.getParentFile().mkdirs(); Files.write(f.toPath(), s.getBytes("UTF-8")); }
    private static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), "UTF-8"); }
    private Media.Item photo(long id, String name, String content) throws IOException { write(new File(sd, WA + name), content); Media.Item it = new Media.Item(); it.id = id; it.name = name; it.path = WA; it.size = content.length(); it.date = 1000; return it; }

    // ---- trash ----
    @Test public void trashAndBack() throws Exception {
        List<Media.Item> l = new ArrayList<>(); for (int i = 0; i < 250; i++) l.add(photo(i + 1, "IMG-20240101-WA" + (1000 + i) + ".jpg", "foto " + i));
        assertEquals(250, Bin.put(c, l).size()); assertFalse(new File(sd, WA + l.get(0).name).exists()); List<Media.Item> bin = Bin.list(); assertEquals(250, bin.size());
        assertEquals(250, Bin.restore(c, bin)); for (int i = 0; i < 250; i++) assertEquals("foto " + i, read(new File(sd, WA + l.get(i).name))); assertTrue(Bin.list().isEmpty());
    }
    @Test public void missingFileIsNotReportedAsMoved() throws Exception { Media.Item a = photo(1, "a.jpg", "a"), b = photo(2, "b.jpg", "b"); new File(sd, WA + "b.jpg").delete(); assertEquals(Collections.singletonList(a), Bin.put(c, Arrays.asList(a, b))); assertEquals(1, Bin.list().size()); }
    @Test public void filesTheListForgotComeBack() throws Exception { // what hid 455 files once
        write(new File(Bin.dir(), "1700000000000_42_IMG-20240101-WA0001.jpg"), "perdida"); List<Media.Item> l = Bin.list(); assertEquals(1, l.size()); assertEquals("42", l.get(0).key());
        assertTrue(l.get(0).expires > System.currentTimeMillis() + 29L * 86400_000); Bin.restore(c, l); assertEquals("perdida", read(new File(sd, WA + "IMG-20240101-WA0001.jpg")));
    }
    @Test public void brokenListLosesNothing() throws Exception { Bin.put(c, Arrays.asList(photo(1, "IMG-20240101-WA0001.jpg", "a"), photo(2, "IMG-20240101-WA0002.jpg", "b"))); write(new File(Bin.dir(), "index.json"), "{\"a\":"); assertEquals(2, Bin.list().size()); }
    @Test public void restoreNeverOverwrites() throws Exception {
        Bin.put(c, Collections.singletonList(photo(1, "IMG-20240101-WA0001.jpg", "vieja"))); write(new File(sd, WA + "IMG-20240101-WA0001.jpg"), "nueva"); assertEquals(1, Bin.restore(c, Bin.list()));
        assertEquals("nueva", read(new File(sd, WA + "IMG-20240101-WA0001.jpg"))); assertEquals(2, new File(sd, WA).list().length);
    }
    // ---- copies ----
    @Test public void onlyWholeCopiesCount() throws Exception {
        Media.copyWhole(new ByteArrayInputStream(new byte[70000]), new ByteArrayOutputStream(), 70000);
        for (Object[] x : new Object[][]{{new byte[69999], 70000L}, {new byte[0], 0L}}) try { Media.copyWhole(new ByteArrayInputStream((byte[]) x[0]), new ByteArrayOutputStream(), (long) x[1]); fail("incomplete copy accepted"); } catch (IOException ok) { }
    }
    @Test public void onlyARealCopyGetsTheCheck() {
        Map<String, Set<Long>> m = new HashMap<>(); m.put(Media.plainName("IMG-20240101-WA0001 (1).jpg"), new HashSet<>(Collections.singletonList(500L))); m.put("vid-1.mp4", new HashSet<>(Collections.singletonList(90L)));
        assertTrue(Media.hasCopy(m, "IMG-20240101-WA0001.jpg", 500, false)); assertFalse("same name, another photo", Media.hasCopy(m, "IMG-20240101-WA0001.jpg", 501, false)); assertFalse(Media.hasCopy(m, "IMG-20240101-WA0002.jpg", 500, false)); assertTrue("compressed on the way", Media.hasCopy(m, "VID-1.mp4", 900, true));
    }
    @Test public void startingHalfwaySkipsNothing() {
        List<String> l = new ArrayList<>(Arrays.asList("a", "b", "c", "d")); assertTrue(ReviewActivity.startAt(l, "c", x -> x)); assertEquals(Arrays.asList("c", "d", "a", "b"), l); assertFalse(ReviewActivity.startAt(l, "gone", x -> x)); assertEquals(4, l.size());
    }
    // ---- one by one ----
    @Test public void decisionsOutliveTheApp() throws Exception { // Android closes it halfway: what you swiped is still there
        Media.prefs(c).edit().clear().commit(); Decided.forget(); Media.Item a = photo(901, "IMG-20240101-WA0001.jpg", "a"), b = photo(902, "IMG-20240101-WA0002.jpg", "bb"); a.uri = b.uri = android.net.Uri.parse("content://x/1");
        Decided.add(c, a, Decided.TRASH); Decided.add(c, b, Decided.KEPT); Decided.forget(); Media.MOVED.clear();
        assertEquals(set("901", "902"), Decided.keys(c)); assertEquals("a", read(new File(sd, WA + a.name))); // nothing has moved yet
        List<Media.Item> l = Decided.list(c, 0); long[] r = Media.trashedNow(c, Bin.put(c, l)); Decided.remove(c, l, 0); assertEquals("the original of a saved copy isn't rubbish", 1, r[0]); assertEquals(1, r[1]); assertEquals(2, Bin.list().size()); assertTrue(Decided.keys(c).isEmpty()); assertTrue(Media.done(c).containsAll(set("901", "902"))); assertEquals(1, Media.prefs(c).getInt("trashed", 0));
    }
    @Test public void undoLeavesItAsItWas() throws Exception {
        Media.prefs(c).edit().clear().commit(); Decided.forget(); Media.Item a = photo(903, "IMG-20240101-WA0003.jpg", "a"); a.uri = android.net.Uri.parse("content://x/1");
        Decided.add(c, a, Decided.TRASH); Decided.remove(c, Collections.singletonList(a), Decided.KEPT); assertEquals("only the kind asked for", set("903"), Decided.keys(c)); Decided.remove(c, Collections.singletonList(a), Decided.TRASH); assertTrue(Decided.keys(c).isEmpty()); assertTrue(new File(sd, WA + a.name).exists());
        Media.markDone(c, Collections.singletonList(a), true); Media.unkeep(c, a); assertFalse("pending again", Media.done(c).contains("903")); assertTrue(new File(sd, WA + a.name).exists());
    }
    @Test public void waysIn() {
        java.time.LocalDate d = java.time.LocalDate.of(2026, 12, 25); java.util.function.Function<java.time.LocalDate, Long> at = x -> x.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertTrue(ReviewActivity.fits("day", at.apply(d.minusYears(2)), d)); assertFalse("not today's", ReviewActivity.fits("day", at.apply(d), d)); assertFalse(ReviewActivity.fits("day", at.apply(d.minusYears(1).minusDays(1)), d));
        assertTrue(ReviewActivity.fits("recent", at.apply(d.minusDays(30)), d)); assertFalse(ReviewActivity.fits("recent", at.apply(d.minusDays(31)), d)); assertTrue(ReviewActivity.fits("random", 0, d));
    }
    @Test public void oldOrderSettingStillCounts() {
        Media.prefs(c).edit().clear().putBoolean("oldest", true).commit(); String old = ReviewActivity.order(c); Media.prefs(c).edit().putBoolean("oldest", false).commit(); assertNotEquals(old, ReviewActivity.order(c));
    }
    @Test public void weeksAndStreak() {
        JSONObject h = new JSONObject(); java.time.LocalDate fri = java.time.LocalDate.of(2026, 12, 25); Tally.put(h, fri.minusDays(1), 3, 1, 100); Tally.put(h, fri.minusDays(2), 1, 0, 50); Tally.put(h, fri.minusDays(5), 9, 0, 900);
        assertArrayEquals(new long[]{4, 1, 150}, Tally.week(h, fri, 0)); assertArrayEquals("Sunday belongs to the week before", new long[]{9, 0, 900}, Tally.week(h, fri, 1));
        assertEquals("today doesn't break it", 2, Tally.streak(h, fri)); Tally.put(h, fri, 0, 1, 0); assertEquals(3, Tally.streak(h, fri)); Tally.put(h, fri, 0, -5, 0); assertEquals("never below zero", 0, Tally.day(h, fri)[1]);
    }
    @Test public void filterSentence() {
        assertEquals("Se ve solo: Personas o Animales + Último mes, menos Capturas", Ui.sentence(Arrays.asList(Arrays.asList("Personas", "Animales"), Arrays.asList("Último mes")), Arrays.asList("Capturas"))); assertEquals("Se ve todo, menos Memes", Ui.sentence(new ArrayList<>(), Arrays.asList("Memes")));
    }
    // ---- rules ----
    private static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }
    @Test public void rules() throws Exception {
        JSONArray r = new JSONArray("[{\"if\":\"🐾 Michi\",\"do\":\"keep\"},{\"if\":\"" + Jobs.F_MEME + "\",\"do\":\"trash\"}]");
        assertEquals("first one wins", 0, Auto.decide(r, "1", set("🐾 Michi", Jobs.F_MEME), true, set())); assertEquals(1, Auto.decide(r, "1", set(Jobs.F_MEME), false, set())); assertEquals(-1, Auto.decide(r, "1", set(Jobs.F_CAP), false, set()));
        assertEquals("never trashes someone of yours", -1, Auto.decide(r, "1", set(Jobs.F_MEME), true, set())); assertEquals("never trashes an important document", -1, Auto.decide(r, "1", set(Jobs.F_MEME, Jobs.F_IMPORTANT), false, set()));
        assertEquals("once is enough", -1, Auto.decide(r, "1", set(Jobs.F_MEME), false, set("1"))); assertEquals("a pet recognized later still counts", 0, Auto.decide(r, "1", set("🐾 Michi"), true, set("1"))); assertEquals(-1, Auto.decide(r, "1", set("🐾 Michi"), true, set("1|🐾 Michi")));
    }
    @Test public void asksByDefault() { assertTrue(Auto.ask(c)); }
    // ---- search words ----
    @Test public void without() { for (String q : new String[]{"gatos sin carro", "gatos pero no carro", "gatos, no carro", "gatos -carro"}) { List<String> no = new ArrayList<>(); assertEquals(q, "gatos", Find.split(q, no).trim()); assertEquals(q, Collections.singletonList("carro"), no); } }
    // ---- backup ----
    private static final Backup.Progress QUIET = s -> { };
    private byte[] backup(String pass) throws Exception { ByteArrayOutputStream o = new ByteArrayOutputStream(); Backup.write(c, o, pass.toCharArray(), false, () -> false, QUIET); return o.toByteArray(); }
    @Test public void backupAndBack() throws Exception {
        File learned = new File(c.getFilesDir(), "wa_times.tsv"); write(learned, "a.jpg\t5\n"); Media.prefs(c).edit().clear().putString("rules", "[]").putInt("cols", 4).putLong("freed", 5_000_000_000L).putBoolean("daily", false).putStringSet("pets", set("Michi")).putStringSet("pet_Michi", set("77")).commit();
        byte[] f = backup("clave larga"); Backup.check(new ByteArrayInputStream(f), "clave larga".toCharArray(), 0); write(learned, "otra cosa"); Media.prefs(c).edit().clear().putInt("cols", 1).putString("extra", "x").commit();
        Backup.restore(c, new ByteArrayInputStream(f), "clave larga".toCharArray(), () -> false, QUIET); android.content.SharedPreferences p = Media.prefs(c);
        assertEquals("a.jpg\t5\n", read(learned)); assertEquals(4, p.getInt("cols", 0)); assertEquals(5_000_000_000L, p.getLong("freed", 0)); assertFalse(p.getBoolean("daily", true)); assertEquals(set("Michi"), p.getStringSet("pets", null)); assertEquals("the example outlives its photo", set("b77"), p.getStringSet("pet_Michi", null)); assertFalse(p.contains("extra"));
    }
    @Test public void aBadBackupChangesNothing() throws Exception {
        File learned = new File(c.getFilesDir(), "wa_times.tsv"); write(learned, "copia"); byte[] f = backup("clave larga"); write(learned, "actual"); Media.prefs(c).edit().putInt("cols", 6).commit();
        for (Object[] x : new Object[][]{{f, "otra clave"}, {Arrays.copyOf(f, f.length - 5), "clave larga"}}) { try { Backup.restore(c, new ByteArrayInputStream((byte[]) x[0]), ((String) x[1]).toCharArray(), () -> false, QUIET); fail("accepted"); } catch (Box.Bad ok) { } assertEquals("actual", read(learned)); assertEquals(6, Media.prefs(c).getInt("cols", 0)); assertFalse(new File(c.getFilesDir(), "restore_tmp").exists()); }
    }
}
