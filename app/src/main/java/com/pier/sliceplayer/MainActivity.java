package com.pier.sliceplayer;

import android.content.Intent;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.slider.RangeSlider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MainActivity è la schermata principale (e unica) di SlicePlayer.
 * In Android una "Activity" rappresenta una schermata con cui l'utente interagisce.
 * Qui colleghiamo i pulsanti/slider dell'XML (activity_main.xml) al codice Java
 * che carica l'audio, trova i silenzi e gestisce Play / Pausa / Stop e le ripetizioni.
 */
public class MainActivity extends AppCompatActivity {

    // Motore audio di Android per riprodurre il file scelto
    private MediaPlayer mediaPlayer;
    // Generatore di toni integrato in Android (usato per il "beep" di fine spezzone)
    private ToneGenerator toneGenerator;

    // Riferimenti ai componenti grafici definiti in res/layout/activity_main.xml
    private TextView tvFileInfo, tvRange, tvPosition, tvLoopProgress, tvIntervalInfo;
    private RangeSlider rangeSlider;
    private WaveformView waveformView;
    private EditText etLoops, etStartSec, etEndSec;
    private Button[] speedButtons;
    private Button btnPlayPause;

    // Dati del file corrente e stato dell'interfaccia
    private final List<Float> silencePoints = new ArrayList<>(); // Lista dei tagli (in secondi)
    private float totalDurationSec = 100f;
    private float playbackSpeed = 1.0f;
    private HistoryManager.Entry currentEntry;

    // Handler serve per eseguire codice "tra X millisecondi" sul thread principale (UI)
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int remainingLoops = 0;  // Quante ripetizioni mancano ancora
    private int currentLoop = 0;     // Ripetizione attuale (1, 2, 3...)
    private int totalLoops = 0;      // Totale ripetizioni richieste
    private int startMs = 0;         // Inizio spezzone in millisecondi
    private int endMs = 0;           // Fine spezzone in millisecondi
    private boolean isPaused = false;       // True se l'utente ha premuto Pausa
    private boolean isInTransition = false; // True durante la pausa "1s -> Beep -> 1s" tra un giro e l'altro

    /**
     * onCreate viene chiamato da Android appena l'app si apre.
     * Qui carichiamo il layout XML, colleghiamo le View e impostiamo i comportamenti dei pulsanti.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Collega questa classe Java al file grafico res/layout/activity_main.xml
        setContentView(R.layout.activity_main);

        // Recuperiamo i vari testi e campi dall'XML usando il loro android:id
        tvFileInfo = findViewById(R.id.tvFileInfo);
        tvRange = findViewById(R.id.tvRange);
        tvPosition = findViewById(R.id.tvPosition);
        tvLoopProgress = findViewById(R.id.tvLoopProgress);
        tvIntervalInfo = findViewById(R.id.tvIntervalInfo);
        etLoops = findViewById(R.id.etLoops);
        etStartSec = findViewById(R.id.etStartSec);
        etEndSec = findViewById(R.id.etEndSec);
        waveformView = findViewById(R.id.waveformView);
        rangeSlider = findViewById(R.id.rangeSlider);

        // Inizializziamo il generatore di beep sul canale multimedia (volume 60%)
        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
        } catch (Exception ignored) {}

        // Configuriamo le due caselle di inserimento manuale dei secondi
        setupManualRangeInput(etStartSec);
        setupManualRangeInput(etEndSec);

        // Sostituiamo le palline tonde del RangeSlider con la nostra lineetta verticale (thumb_line.xml)
        rangeSlider.setCustomThumbDrawable(R.drawable.thumb_line);
        rangeSlider.setValues(20f, 80f);

        // Questo blocco viene eseguito ogni volta che cambiano i due valori dello slider
        rangeSlider.addOnChangeListener((slider, value, fromUser) -> {
            List<Float> vals = slider.getValues();
            if (fromUser) {
                // Se l'utente tocca lo slider con il dito: togliamo il focus dalle caselle di testo
                // (così si possono aggiornare) e azzeriamo eventuale pausa/conteggio ripetizioni
                etStartSec.clearFocus();
                etEndSec.clearFocus();
                isPaused = false;
                resetLoopProgress();
            }
            // Se l'utente sta trascinando lo slider e abbiamo già trovato i silenzi,
            // agganciamo ("snap") subito le maniglie ai punti di silenzio più vicini
            if (fromUser && silencePoints.size() >= 2) {
                float s0 = nearestSilence(vals.get(0));
                float s1 = nearestSilence(vals.get(1));
                if (s0 != vals.get(0) || s1 != vals.get(1)) {
                    slider.setValues(s0, s1);
                    return; // setValues richiamerà questo stesso listener con fromUser=false
                }
            }

            // Aggiorniamo etichette, caselle di testo e parte evidenziata sulla WaveformView
            updateRangeLabel(null);
            updateIntervalInfo();
            if (!etStartSec.hasFocus()) {
                etStartSec.setText(String.format(Locale.US, "%.1f", vals.get(0)));
            }
            if (!etEndSec.hasFocus()) {
                etEndSec.setText(String.format(Locale.US, "%.1f", vals.get(1)));
            }
            if (totalDurationSec > 0f) {
                waveformView.setSelection(vals.get(0) / totalDurationSec, vals.get(1) / totalDurationSec);
            }
        });

        // 4 bottoni per spostare inizio e fine esattamente da un silenzio al successivo/precedente
        findViewById(R.id.btnStartPrev).setOnClickListener(v -> stepSilence(true, -1));
        findViewById(R.id.btnStartNext).setOnClickListener(v -> stepSilence(true, 1));
        findViewById(R.id.btnEndPrev).setOnClickListener(v -> stepSilence(false, -1));
        findViewById(R.id.btnEndNext).setOnClickListener(v -> stepSilence(false, 1));

        // 4 bottoni rapidi per cambiare la velocità di riproduzione
        Button btnS05 = findViewById(R.id.btnSpeed05);
        Button btnS075 = findViewById(R.id.btnSpeed075);
        Button btnS10 = findViewById(R.id.btnSpeed10);
        Button btnS125 = findViewById(R.id.btnSpeed125);
        speedButtons = new Button[]{btnS05, btnS075, btnS10, btnS125};
        btnS05.setOnClickListener(v -> setSpeed(0.5f, btnS05));
        btnS075.setOnClickListener(v -> setSpeed(0.75f, btnS075));
        btnS10.setOnClickListener(v -> setSpeed(1.0f, btnS10));
        btnS125.setOnClickListener(v -> setSpeed(1.25f, btnS125));
        setSpeed(1.0f, btnS10); // Velocità predefinita: normale (1.0x)

        // Pulsanti principali in alto e in basso
        Button btnPickFile = findViewById(R.id.btnPickFile);
        btnPickFile.setOnClickListener(v -> openFilePicker());

        findViewById(R.id.btnRecent).setOnClickListener(v -> showRecentDialog());

        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPlayPause.setOnClickListener(v -> togglePlayPause());

        Button btnStop = findViewById(R.id.btnStop);
        btnStop.setOnClickListener(v -> stopPlayback());

        // Se esiste una cronologia salvata, ricarichiamo automaticamente l'ultimo file usato
        List<HistoryManager.Entry> history = HistoryManager.loadAll(this);
        if (!history.isEmpty()) {
            restoreEntry(history.get(0));
        }
    }

    /**
     * Launcher moderno di Android per ricevere il risultato dal selettore file di sistema.
     * Quando l'utente sceglie un file, Android ci consegna il suo Uri.
     */
    private final ActivityResultLauncher<Intent> pickAudio =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        // Chiediamo ad Android di mantenere il permesso di lettura anche dopo la chiusura dell'app
                        try {
                            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) {}
                        loadAudio(uri);
                    }
                }
            });

    /**
     * Se c'è già un file aperto, chiede conferma prima di aprire il file browser di sistema
     * (per evitare di aprirlo per sbaglio con un tocco accidentale).
     */
    private void openFilePicker() {
        if (currentEntry != null) {
            new AlertDialog.Builder(this)
                    .setTitle("Scegli file audio")
                    .setMessage("Vuoi aprire un altro file audio?")
                    .setNegativeButton("Annulla", null)
                    .setPositiveButton("Scegli", (d, w) -> launchDocumentPicker())
                    .show();
        } else {
            launchDocumentPicker();
        }
    }

    /**
     * Apre il selettore file di sistema filtrando solo i file audio ("audio/*")
     * e suggerendo di partire dalla posizione dell'ultimo file aperto.
     */
    private void launchDocumentPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        if (currentEntry != null && currentEntry.uriString != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(currentEntry.uriString));
        }
        pickAudio.launch(intent);
    }

    /**
     * Carica un file audio dato il suo Uri.
     * Se il file è già presente in cronologia, lo ripristina all'istante senza rianalizzarlo.
     */
    private void loadAudio(Uri uri) {
        HistoryManager.Entry cached = HistoryManager.findByUri(this, uri.toString());
        if (cached != null && cached.silencePoints.size() >= 2) {
            restoreEntry(cached);
            return;
        }
        try {
            // Fermiamo sempre eventuali timer/riproduzioni prima di rilasciare il vecchio MediaPlayer
            stopPlayback();
            if (mediaPlayer != null) {
                mediaPlayer.release();
                mediaPlayer = null;
            }
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(this, uri);
            mediaPlayer.prepare();

            float durationSec = Math.max(1f, Math.round(mediaPlayer.getDuration() / 1000f));
            totalDurationSec = durationSec;
            silencePoints.clear();
            rangeSlider.setValueFrom(0f);
            rangeSlider.setValueTo(durationSec);
            rangeSlider.setValues(0f, durationSec);
            waveformView.setSelection(0f, 1f);
            waveformView.setData(new float[0], 0.1f, silencePoints, durationSec);

            String fileName = getFileName(uri);
            tvFileInfo.setText(fileName + " (" + (int) durationSec + " s) - analisi silenzi...");

            // Prepariamo la voce da salvare in cronologia non appena finisce l'analisi
            HistoryManager.Entry entry = new HistoryManager.Entry();
            entry.uriString = uri.toString();
            entry.fileName = fileName;
            entry.durationSec = durationSec;
            entry.startSec = 0f;
            entry.endSec = durationSec;
            entry.loops = readLoops();
            entry.speed = playbackSpeed;
            currentEntry = entry;

            // Avviamo l'analisi dei silenzi in background
            AudioAnalyzer.analyzeAsync(this, uri, durationSec, result ->
                    runOnUiThread(() -> {
                        // runOnUiThread riporta il risultato sul thread grafico per aggiornare la UI
                        silencePoints.clear();
                        silencePoints.addAll(result.silencePoints);
                        waveformView.setData(result.normalizedLevels, result.normalizedThreshold, silencePoints, durationSec);
                        int internalSilences = Math.max(0, silencePoints.size() - 2);
                        tvFileInfo.setText(fileName + " (" + (int) durationSec + " s, " + internalSilences + " silenzi)");
                        updateIntervalInfo();

                        entry.silencePoints = new ArrayList<>(result.silencePoints);
                        entry.normalizedLevels = result.normalizedLevels;
                        entry.normalizedThreshold = result.normalizedThreshold;
                        HistoryManager.saveOrUpdate(this, entry);
                    }));
        } catch (Exception e) {
            tvFileInfo.setText("Errore caricamento: " + e.getMessage());
        }
    }

    /**
     * Ripristina un file già analizzato dalla cronologia (intervallo, ripetizioni, velocità e silenzi).
     */
    private void restoreEntry(HistoryManager.Entry entry) {
        try {
            stopPlayback();
            if (mediaPlayer != null) {
                mediaPlayer.release();
                mediaPlayer = null;
            }
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(this, Uri.parse(entry.uriString));
            mediaPlayer.prepare();

            float durationSec = Math.max(1f, entry.durationSec);
            totalDurationSec = durationSec;
            silencePoints.clear();
            silencePoints.addAll(entry.silencePoints);

            float s0 = Math.max(0f, Math.min(durationSec, entry.startSec));
            float s1 = Math.max(s0, Math.min(durationSec, entry.endSec));
            rangeSlider.setValueFrom(0f);
            rangeSlider.setValueTo(durationSec);
            rangeSlider.setValues(s0, s1);

            waveformView.setData(entry.normalizedLevels, entry.normalizedThreshold, silencePoints, durationSec);
            waveformView.setSelection(s0 / durationSec, s1 / durationSec);

            etLoops.setText(String.valueOf(Math.max(1, entry.loops)));
            selectSpeed(entry.speed);

            int internalSilences = Math.max(0, silencePoints.size() - 2);
            tvFileInfo.setText(entry.fileName + " (" + (int) durationSec + " s, " + internalSilences + " silenzi)");
            updateIntervalInfo();
            resetLoopProgress();

            currentEntry = entry;
            HistoryManager.saveOrUpdate(this, entry);
        } catch (Exception e) {
            tvFileInfo.setText("File non più accessibile: " + entry.fileName);
        }
    }

    /**
     * Mostra una finestra di dialogo scorrevole con tutti i file della cronologia.
     */
    private void showRecentDialog() {
        List<HistoryManager.Entry> list = HistoryManager.loadAll(this);
        if (list.isEmpty()) {
            Toast.makeText(this, "Nessun file recente", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            HistoryManager.Entry e = list.get(i);
            labels[i] = String.format(Locale.US, "%s (%.0f s) · %.1f–%.1f s", e.fileName, e.durationSec, e.startSec, e.endSec);
        }
        new AlertDialog.Builder(this)
                .setTitle("Cronologia file audio (" + list.size() + ")")
                .setItems(labels, (dialog, which) -> restoreEntry(list.get(which)))
                .show();
    }

    /**
     * Salva nella cronologia lo stato corrente (intervallo, ripetizioni, velocità).
     */
    private void saveCurrentState() {
        if (currentEntry == null) return;
        List<Float> vals = rangeSlider.getValues();
        currentEntry.startSec = vals.get(0);
        currentEntry.endSec = vals.get(1);
        currentEntry.loops = readLoops();
        currentEntry.speed = playbackSpeed;
        HistoryManager.saveOrUpdate(this, currentEntry);
    }

    private int readLoops() {
        String loopsText = etLoops.getText().toString().trim();
        if (loopsText.isEmpty()) return 1;
        try {
            return Math.max(1, Integer.parseInt(loopsText));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /**
     * Evidenzia il pulsante velocità più vicino al valore salvato.
     */
    private void selectSpeed(float speed) {
        float[] speeds = new float[]{0.5f, 0.75f, 1.0f, 1.25f};
        int bestIdx = 2;
        float minDiff = Math.abs(speed - speeds[2]);
        for (int i = 0; i < speeds.length; i++) {
            float d = Math.abs(speed - speeds[i]);
            if (d < minDiff) {
                minDiff = d;
                bestIdx = i;
            }
        }
        setSpeed(speeds[bestIdx], speedButtons[bestIdx]);
    }

    /**
     * Collega l'azione "Fine" della tastiera e la perdita di focus sulle caselle manuali
     * all'aggiornamento dello slider.
     */
    private void setupManualRangeInput(EditText field) {
        field.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                field.clearFocus();
                applyManualRange();
                return true;
            }
            return false;
        });
        field.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) applyManualRange();
        });
    }

    /**
     * Legge i valori scritti a mano nelle caselle Inizio/Fine, controlla che Fine > Inizio
     * e aggiorna lo slider. Restituisce false se i valori non sono coerenti.
     */
    private boolean applyManualRange() {
        if (totalDurationSec <= 0f) return false;
        etStartSec.setError(null);
        etEndSec.setError(null);

        List<Float> current = rangeSlider.getValues();
        float s0 = parseSec(etStartSec.getText().toString(), current.get(0));
        float s1 = parseSec(etEndSec.getText().toString(), current.get(1));

        s0 = Math.max(0f, Math.min(totalDurationSec, s0));
        s1 = Math.max(0f, Math.min(totalDurationSec, s1));

        if (s1 <= s0) {
            etEndSec.setError("Deve essere > inizio");
            Toast.makeText(this, "Errore: il secondo finale deve essere maggiore di quello iniziale", Toast.LENGTH_SHORT).show();
            return false;
        }

        if (Math.abs(s0 - current.get(0)) > 0.01f || Math.abs(s1 - current.get(1)) > 0.01f) {
            isPaused = false;
            resetLoopProgress();
            rangeSlider.setValues(s0, s1);
        } else {
            etStartSec.setText(String.format(Locale.US, "%.1f", s0));
            etEndSec.setText(String.format(Locale.US, "%.1f", s1));
        }
        return true;
    }

    private float parseSec(String text, float fallback) {
        try {
            String clean = text.trim().replace(',', '.');
            return clean.isEmpty() ? fallback : Float.parseFloat(clean);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Imposta la velocità scelta e la applica subito se l'audio sta suonando.
     */
    private void setSpeed(float speed, Button selected) {
        playbackSpeed = speed;
        for (Button b : speedButtons) {
            b.setAlpha(b == selected ? 1.0f : 0.45f);
        }
        if (isPlayingSafe()) {
            try {
                mediaPlayer.setPlaybackParams(mediaPlayer.getPlaybackParams().setSpeed(playbackSpeed));
            } catch (Exception ignored) {}
        }
    }

    /**
     * Sposta la maniglia di inizio (moveStart=true) o di fine (moveStart=false)
     * al punto di silenzio precedente (delta=-1) o successivo (delta=+1).
     */
    private void stepSilence(boolean moveStart, int delta) {
        if (silencePoints.size() < 2) return;
        etStartSec.clearFocus();
        etEndSec.clearFocus();
        isPaused = false;
        resetLoopProgress();
        List<Float> vals = rangeSlider.getValues();
        int startIdx = nearestSilenceIndex(vals.get(0));
        int endIdx = nearestSilenceIndex(vals.get(1));

        if (moveStart) {
            int nextIdx = Math.max(0, Math.min(endIdx - 1, startIdx + delta));
            rangeSlider.setValues(silencePoints.get(nextIdx), silencePoints.get(endIdx));
        } else {
            int nextIdx = Math.min(silencePoints.size() - 1, Math.max(startIdx + 1, endIdx + delta));
            rangeSlider.setValues(silencePoints.get(startIdx), silencePoints.get(nextIdx));
        }
    }

    private int nearestSilenceIndex(float target) {
        int bestIdx = 0;
        float minDist = Math.abs(target - silencePoints.get(0));
        for (int i = 1; i < silencePoints.size(); i++) {
            float d = Math.abs(target - silencePoints.get(i));
            if (d < minDist) {
                minDist = d;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private float nearestSilence(float target) {
        return silencePoints.get(nearestSilenceIndex(target));
    }

    /**
     * Ricava il nome del file reale interrogando il ContentResolver di Android.
     */
    private String getFileName(Uri uri) {
        String name = "File audio";
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = cursor.getString(idx);
            }
        }
        return name;
    }

    /**
     * Controlla in sicurezza se MediaPlayer sta suonando (evita crash se è stato rilasciato).
     */
    private boolean isPlayingSafe() {
        try {
            return mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /**
     * Timer eseguito ogni 100 millisecondi mentre l'audio suona:
     * aggiorna la posizione corrente e verifica se siamo arrivati alla fine dello spezzone (endMs).
     */
    private final Runnable checkPosition = new Runnable() {
        @Override
        public void run() {
            if (isPlayingSafe()) {
                int posMs = mediaPlayer.getCurrentPosition();
                if (posMs >= endMs) {
                    onSliceFinished();
                    return;
                }
                updateRangeLabel(posMs / 1000f);
                handler.postDelayed(this, 100);
            }
        }
    };

    private void updateRangeLabel(Float currentSec) {
        List<Float> vals = rangeSlider.getValues();
        float dur = Math.max(0f, vals.get(1) - vals.get(0));
        tvRange.setText(String.format(Locale.US, "Intervallo: %.1f s - %.1f s (dur: %.1f s)", vals.get(0), vals.get(1), dur));
        if (currentSec != null) {
            float rel = Math.max(0f, currentSec - vals.get(0));
            tvPosition.setText(String.format(Locale.US, "[%.1f s]  (rel: %.1f s)", currentSec, rel));
        } else {
            tvPosition.setText("");
        }
    }

    private void playEndBeep() {
        if (toneGenerator != null) {
            try {
                toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            } catch (Exception ignored) {}
        }
    }

    /**
     * Chiamato quando lo spezzone raggiunge endMs (o la fine naturale del file):
     * esegue 1 secondo di silenzio -> Beep -> 1 secondo di silenzio, poi riparte o si ferma.
     */
    private void onSliceFinished() {
        if (isPlayingSafe()) {
            mediaPlayer.pause();
        }
        remainingLoops--;
        isInTransition = true;

        handler.postDelayed(() -> {
            playEndBeep();
            if (remainingLoops > 0) {
                handler.postDelayed(() -> {
                    if (mediaPlayer == null || !isInTransition) return;
                    isInTransition = false;
                    currentLoop++;
                    tvLoopProgress.setText("Ripetizione: " + currentLoop + " / " + totalLoops);
                    mediaPlayer.seekTo(startMs);
                    mediaPlayer.start();
                    try {
                        mediaPlayer.setPlaybackParams(mediaPlayer.getPlaybackParams().setSpeed(playbackSpeed));
                    } catch (Exception ignored) {}
                    handler.postDelayed(checkPosition, 100);
                }, 1000);
            } else {
                handler.postDelayed(this::stopPlayback, 1000);
            }
        }, 1000);
    }

    private void updateIntervalInfo() {
        if (silencePoints.size() < 2) {
            tvIntervalInfo.setText("");
            return;
        }
        List<Float> vals = rangeSlider.getValues();
        int startIdx = nearestSilenceIndex(vals.get(0));
        int endIdx = nearestSilenceIndex(vals.get(1));
        int totalIntervals = silencePoints.size() - 1;
        int firstInt = Math.min(totalIntervals, startIdx + 1);
        int lastInt = Math.max(firstInt, endIdx);
        tvIntervalInfo.setText("Intervalli: " + firstInt + " - " + lastInt + " (su " + totalIntervals + ")");
    }

    private void resetLoopProgress() {
        currentLoop = 0;
        totalLoops = 0;
        tvLoopProgress.setText("");
    }

    private void togglePlayPause() {
        if (isPlayingSafe() || isInTransition) {
            pausePlayback();
        } else {
            startPlayback();
        }
    }

    private void startPlayback() {
        if (mediaPlayer == null) return;
        if (isPlayingSafe()) stopPlayback();
        if (!applyManualRange()) return;

        List<Float> vals = rangeSlider.getValues();
        int newStartMs = (int) (vals.get(0) * 1000);
        int newEndMs = (int) (vals.get(1) * 1000);
        if (newEndMs <= newStartMs) return;

        // Se eravamo in pausa sullo stesso identico intervallo, riprendiamo da dove eravamo
        if (isPaused && newStartMs == startMs && newEndMs == endMs) {
            isPaused = false;
            mediaPlayer.start();
            btnPlayPause.setText("Pausa");
            try {
                mediaPlayer.setPlaybackParams(mediaPlayer.getPlaybackParams().setSpeed(playbackSpeed));
            } catch (Exception ignored) {}
            handler.postDelayed(checkPosition, 100);
            return;
        }

        // Altrimenti iniziamo un nuovo ciclo da capo
        isPaused = false;
        startMs = newStartMs;
        endMs = newEndMs;
        totalLoops = readLoops();
        currentLoop = 1;
        remainingLoops = totalLoops;
        tvLoopProgress.setText("Ripetizione: " + currentLoop + " / " + totalLoops);
        saveCurrentState();

        mediaPlayer.setOnCompletionListener(mp -> onSliceFinished());
        mediaPlayer.seekTo(startMs);
        mediaPlayer.start();
        btnPlayPause.setText("Pausa");
        try {
            mediaPlayer.setPlaybackParams(mediaPlayer.getPlaybackParams().setSpeed(playbackSpeed));
        } catch (Exception ignored) {}
        handler.postDelayed(checkPosition, 100);
    }

    private void pausePlayback() {
        if (isPlayingSafe() || isInTransition) {
            handler.removeCallbacksAndMessages(null); // Annulla timer e pause di transizione
            isInTransition = false;
            if (isPlayingSafe()) mediaPlayer.pause();
            isPaused = true;
            btnPlayPause.setText("Play");
            if (mediaPlayer != null) {
                updateRangeLabel(mediaPlayer.getCurrentPosition() / 1000f);
            }
        }
    }

    private void stopPlayback() {
        handler.removeCallbacksAndMessages(null);
        isInTransition = false;
        isPaused = false;
        resetLoopProgress();
        if (btnPlayPause != null) btnPlayPause.setText("Play");
        if (isPlayingSafe()) {
            mediaPlayer.pause();
        }
        updateRangeLabel(null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Salviamo sempre lo stato quando l'app passa in background o sta per essere chiusa
        saveCurrentState();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayback();
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
    }
}
