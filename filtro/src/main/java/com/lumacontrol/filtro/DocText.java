package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** Text inside WhatsApp documents (PDF pages read with OCR, Word, Excel, PowerPoint, TXT) so they can be searched and previewed. */
class DocText {
    private static JSONObject cache; private static TextRecognizer ocr;
    private static synchronized JSONObject cache(Context c) {
        if (cache != null) return cache;
        try (InputStream in = new FileInputStream(new File(c.getFilesDir(), "doctext.json"))) { cache = new JSONObject(new String(readAll(in), "UTF-8")); } catch (Exception e) { cache = new JSONObject(); }
        return cache;
    }
    static synchronized void save(Context c) { try (OutputStream o = new FileOutputStream(new File(c.getFilesDir(), "doctext.json"))) { o.write(cache(c).toString().getBytes("UTF-8")); } catch (Exception ignored) {} }
    private static String key(File f) { return f.getAbsolutePath() + "|" + f.length(); }
    static synchronized String cached(Context c, File f) { return cache(c).optString(key(f), null); }
    /** Blocking. */
    static String get(Context c, File f) {
        String t = cached(c, f); if (t != null) return t;
        String n = f.getName().toLowerCase(Locale.ROOT); String out = "";
        try {
            if (n.endsWith(".pdf")) out = pdf(f);
            else if (n.endsWith(".docx")) out = zipXml(f, "word/document.xml");
            else if (n.endsWith(".xlsx")) out = zipXml(f, "xl/sharedStrings.xml");
            else if (n.endsWith(".pptx")) out = zipXml(f, "ppt/slides/");
            else if (n.endsWith(".txt") || n.endsWith(".csv") || n.endsWith(".json") || n.endsWith(".vcf")) { try (InputStream in = new FileInputStream(f)) { byte[] b = new byte[20000]; int k = in.read(b); out = k > 0 ? new String(b, 0, k, "UTF-8") : ""; } }
        } catch (Throwable ignored) {}
        out = out.replaceAll("\\s+", " ").trim(); if (out.length() > 4000) out = out.substring(0, 4000);
        synchronized (DocText.class) { try { cache(c).put(key(f), out); } catch (Exception ignored) {} }
        return out;
    }
    static boolean readable(File f) { String n = f.getName().toLowerCase(Locale.ROOT); return n.endsWith(".pdf") || n.endsWith(".docx") || n.endsWith(".xlsx") || n.endsWith(".pptx") || n.endsWith(".txt") || n.endsWith(".csv") || n.endsWith(".json") || n.endsWith(".vcf"); }
    private static String zipXml(File f, String entry) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (ZipFile z = new ZipFile(f)) { for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) { ZipEntry x = e.nextElement();
            if (!x.getName().startsWith(entry) || !x.getName().endsWith(".xml")) continue;
            try (InputStream in = z.getInputStream(x)) { sb.append(new String(readAll(in), "UTF-8").replaceAll("<[^>]+>", " ")).append(' '); } if (sb.length() > 20000) break; } }
        return android.text.Html.fromHtml(sb.toString(), 0).toString();
    }
    /** First 3 pages → image → OCR (works for scanned PDFs too). */
    private static String pdf(File f) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(pfd)) {
            for (int i = 0; i < Math.min(3, r.getPageCount()); i++) { Bitmap b = render(r, i, 1100); if (b == null) continue;
                synchronized (DocText.class) { if (ocr == null) ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); }
                sb.append(Tasks.await(ocr.process(InputImage.fromBitmap(b, 0)), 15, TimeUnit.SECONDS).getText()).append(' '); b.recycle(); }
        }
        return sb.toString();
    }
    private static Bitmap render(PdfRenderer r, int i, int w) {
        try (PdfRenderer.Page p = r.openPage(i)) { int h = Math.max(1, w * p.getHeight() / Math.max(1, p.getWidth()));
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); return b; }
    }
    /** First page of a PDF as a picture. */
    static Bitmap preview(File f, int w) {
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) return null;
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(pfd)) { return r.getPageCount() > 0 ? render(r, 0, w) : null; }
        catch (Throwable e) { return null; }
    }
    static String duration(File f) {
        try { android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever(); m.setDataSource(f.getAbsolutePath());
            long ms = Long.parseLong(m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)); m.release(); long s = ms / 1000; return s / 60 + ":" + String.format(Locale.ROOT, "%02d", s % 60); }
        catch (Exception e) { return ""; }
    }
    private static byte[] readAll(InputStream in) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[1 << 14]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toByteArray(); }
}
