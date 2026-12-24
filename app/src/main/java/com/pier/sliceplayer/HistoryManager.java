package com.pier.sliceplayer;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * HistoryManager si occupa di due cose:
 * 1) Salvare in un file JSON privato (history.json) lo stato degli ultimi 200 file audio ascoltati:
 *    in questo modo, quando riapri l'app o riselezioni un file già analizzato, il caricamento è istantaneo.
 * 2) Esportare automaticamente un file di testo leggibile dall'utente in:
 *    Documenti/SlicePlayer/SlicePlayer_stato.txt (tramite MediaStore, senza permessi speciali).
 */
public class HistoryManager {

    private static final String FILE_NAME = "history.json"; // File privato dentro getFilesDir()
    private static final String REPORT_NAME = "SlicePlayer_stato.txt";
    private static final String REPORT_REL_PATH = Environment.DIRECTORY_DOCUMENTS + "/SlicePlayer";
    private static final int MAX_ENTRIES = 200; // Numero massimo di file salvati in cronologia

    /**
     * Rappresenta tutte le informazioni salvate per un singolo file audio.
     */
    public static class Entry {
        public String uriString;       // Indirizzo Uri del file (es. content://...)
        public String fileName;        // Nome leggibile (es. lezione01.mp3)
        public float durationSec;      // Durata totale in secondi
        public float startSec;         // Secondo di inizio selezionato
        public float endSec;           // Secondo di fine selezionato
        public int loops;              // Numero di ripetizioni impostato
        public float speed;            // Velocità impostata (es. 0.75f, 1.0f)
        public long lastPlayedMs;      // Data/ora dell'ultimo utilizzo in millisecondi (epoch)
        public List<Float> silencePoints = new ArrayList<>(); // Punti di silenzio trovati
        public float[] normalizedLevels = new float[0];       // Profilo volumi per WaveformView
        public float normalizedThreshold = 0.1f;

        /**
         * Converte questa Entry in un oggetto JSON per poterlo salvare su disco come testo.
         */
        public JSONObject toJson() throws Exception {
            JSONObject obj = new JSONObject();
            obj.put("uri", uriString);
            obj.put("fileName", fileName);
            obj.put("durationSec", durationSec);
            obj.put("startSec", startSec);
            obj.put("endSec", endSec);
            obj.put("loops", loops);
            obj.put("speed", speed);
            obj.put("lastPlayedMs", lastPlayedMs);
            obj.put("threshold", normalizedThreshold);

            JSONArray silences = new JSONArray();
            for (float p : silencePoints) silences.put(p);
            obj.put("silencePoints", silences);

            JSONArray levels = new JSONArray();
            for (float l : normalizedLevels) levels.put(l);
            obj.put("levels", levels);
            return obj;
        }

        /**
         * Ricostruisce una Entry a partire da un oggetto JSON letto dal file.
         * optString / optDouble / optInt usano valori di default se un campo mancasse.
         */
        public static Entry fromJson(JSONObject obj) {
            Entry e = new Entry();
            e.uriString = obj.optString("uri", "");
            e.fileName = obj.optString("fileName", "File audio");
            e.durationSec = (float) obj.optDouble("durationSec", 1.0);
            e.startSec = (float) obj.optDouble("startSec", 0.0);
            e.endSec = (float) obj.optDouble("endSec", e.durationSec);
            e.loops = obj.optInt("loops", 1);
            e.speed = (float) obj.optDouble("speed", 1.0);
            e.lastPlayedMs = obj.optLong("lastPlayedMs", 0L);
            e.normalizedThreshold = (float) obj.optDouble("threshold", 0.1);

            JSONArray silences = obj.optJSONArray("silencePoints");
            if (silences != null) {
                for (int i = 0; i < silences.length(); i++) {
                    e.silencePoints.add((float) silences.optDouble(i, 0.0));
                }
            }

            JSONArray levels = obj.optJSONArray("levels");
            if (levels != null) {
                e.normalizedLevels = new float[levels.length()];
                for (int i = 0; i < levels.length(); i++) {
                    e.normalizedLevels[i] = (float) levels.optDouble(i, 0.0);
                }
            }
            return e;
        }
    }

    /**
     * Carica tutta la cronologia salvata in history.json, dal più recente al più vecchio.
     */
    public static List<Entry> loadAll(Context context) {
        List<Entry> list = new ArrayList<>();
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (!file.exists()) return list;

        // "try-with-resources": chiude automaticamente FileInputStream alla fine del blocco
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                baos.write(buf, 0, n);
            }
            JSONArray arr = new JSONArray(baos.toString(StandardCharsets.UTF_8.name()));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) list.add(Entry.fromJson(obj));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    /**
     * Cerca se un file (identificato dal suo Uri) è già stato analizzato e salvato in precedenza.
     */
    public static Entry findByUri(Context context, String uriString) {
        if (uriString == null) return null;
        for (Entry e : loadAll(context)) {
            if (uriString.equals(e.uriString)) return e;
        }
        return null;
    }

    /**
     * Inserisce o aggiorna una voce mettendola in cima alla lista (posizione 0)
     * e salva sia il JSON interno sia il file di testo pubblico in Documenti/SlicePlayer/.
     */
    public static void saveOrUpdate(Context context, Entry entry) {
        if (entry == null || entry.uriString == null || entry.uriString.isEmpty()) return;

        entry.lastPlayedMs = System.currentTimeMillis();
        List<Entry> list = loadAll(context);
        // Se questo file era già in lista, lo togliamo dalla vecchia posizione per rimetterlo in cima
        for (int i = list.size() - 1; i >= 0; i--) {
            if (entry.uriString.equals(list.get(i).uriString)) {
                list.remove(i);
            }
        }
        list.add(0, entry);
        // Se superiamo MAX_ENTRIES, eliminiamo i più vecchi in fondo alla lista
        while (list.size() > MAX_ENTRIES) {
            list.remove(list.size() - 1);
        }

        // Scriviamo il JSON aggiornato nella memoria privata dell'app
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                arr.put(e.toJson());
            }
            File file = new File(context.getFilesDir(), FILE_NAME);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }

        // Aggiorniamo anche il file di testo leggibile in Documenti/SlicePlayer/
        exportReadableReport(context, list);
    }

    /**
     * Scrive o sovrascrive Documenti/SlicePlayer/SlicePlayer_stato.txt usando MediaStore.
     * Su Android 10+ (API 29+) MediaStore consente alle app di creare i propri file
     * nelle cartelle pubbliche (Documenti) senza chiedere permessi di scrittura globali.
     */
    private static void exportReadableReport(Context context, List<Entry> list) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;

        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        sb.append("SlicePlayer - Stato riproduzioni (").append(list.size()).append(" file)\n");
        sb.append("==================================================\n\n");

        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            String dateStr = e.lastPlayedMs > 0 ? fmt.format(new Date(e.lastPlayedMs)) : "-";
            sb.append(i + 1).append(") ").append(e.fileName).append("\n");
            sb.append("   Ultimo ascolto: ").append(dateStr).append("\n");
            sb.append(String.format(Locale.US,
                    "   Durata: %.0f s | Intervallo: %.1f - %.1f s | Ripetizioni: %d | Velocità: %.2fx\n",
                    e.durationSec, e.startSec, e.endSec, Math.max(1, e.loops), e.speed));
            sb.append("   Silenzi (s): ");
            for (int j = 0; j < e.silencePoints.size(); j++) {
                if (j > 0) sb.append(", ");
                sb.append(String.format(Locale.US, "%.1f", e.silencePoints.get(j)));
            }
            sb.append("\n\n");
        }

        byte[] data = sb.toString().getBytes(StandardCharsets.UTF_8);
        ContentResolver resolver = context.getContentResolver();
        Uri collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);

        try {
            // Cerchiamo se il file esiste già per sovrascriverlo invece di creare copie "(1)", "(2)"
            Uri targetUri = null;
            String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                    + MediaStore.MediaColumns.RELATIVE_PATH + "=?";
            String[] args = new String[]{REPORT_NAME, REPORT_REL_PATH + "/"};
            try (Cursor c = resolver.query(collection, new String[]{MediaStore.MediaColumns._ID}, selection, args, null)) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    targetUri = ContentUris.withAppendedId(collection, id);
                }
            }

            // Se non esiste ancora, lo creiamo nella cartella Documenti/SlicePlayer
            if (targetUri == null) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, REPORT_NAME);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, REPORT_REL_PATH);
                targetUri = resolver.insert(collection, values);
            }

            // "wt" = write truncate (scrive svuotando il contenuto precedente)
            if (targetUri != null) {
                try (OutputStream os = resolver.openOutputStream(targetUri, "wt")) {
                    if (os != null) os.write(data);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
