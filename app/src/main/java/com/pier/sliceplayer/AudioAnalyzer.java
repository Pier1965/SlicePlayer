package com.pier.sliceplayer;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * AudioAnalyzer legge un file audio dall'inizio alla fine per capire dove sono le pause di silenzio.
 *
 * Come funziona in parole semplici:
 * 1. MediaExtractor apre il file (MP3, M4A, WAV, ecc.) e ne estrae i pacchetti audio compressi.
 * 2. MediaCodec li decodifica in campioni audio grezzi (PCM, cioè numeri che rappresentano l'onda sonora).
 * 3. Dividiamo la durata del brano in tanti piccoli pezzetti da ~0,25 secondi ("bin").
 * 4. Per ogni pezzetto calcoliamo il volume medio; dove il volume scende sotto il 25% della media
 *    del brano per almeno ~0,5 secondi, segniamo il punto centrale come punto di silenzio ("snap").
 */
public class AudioAnalyzer {

    private static final String TAG = "AudioAnalyzer";

    /**
     * Contenitore con i tre risultati prodotti dall'analisi.
     */
    public static class Result {
        public final List<Float> silencePoints;     // Secondi in cui c'è silenzio (inclusi 0 e fine)
        public final float[] normalizedLevels;      // Profilo dei volumi (da 0.0 a 1.0) per WaveformView
        public final float normalizedThreshold;     // Soglia normalizzata usata per distinguere i silenzi

        public Result(List<Float> silencePoints, float[] normalizedLevels, float normalizedThreshold) {
            this.silencePoints = silencePoints;
            this.normalizedLevels = normalizedLevels;
            this.normalizedThreshold = normalizedThreshold;
        }
    }

    /**
     * Interfaccia di "richiamo" (callback): serve per avvisare MainActivity quando il lavoro
     * in background è terminato e consegnarle il Result.
     */
    public interface Callback {
        void onResult(Result result);
    }

    /**
     * Avvia l'analisi su un Thread secondario (in background) così l'interfaccia utente
     * non si blocca mentre il file viene decodificato.
     */
    public static void analyzeAsync(Context context, Uri uri, float durationSec, Callback callback) {
        new Thread(() -> {
            Result result = analyze(context, uri, durationSec);
            callback.onResult(result);
        }).start();
    }

    private static Result analyze(Context context, Uri uri, float durationSec) {
        List<Float> points = new ArrayList<>();
        points.add(0f); // L'inizio del file (0.0 s) è sempre il primo punto disponibile

        // Circa 4 intervalli ("bin") al secondo, quindi uno ogni 0,25 secondi
        int numBins = Math.max(20, Math.round(durationSec * 4f));
        double[] binSum = new double[numBins];  // Somma delle ampiezze in ciascun bin
        int[] binCount = new int[numBins];      // Numero di campioni audio finiti in ciascun bin
        float[] normalized = new float[numBins];
        float normalizedThreshold = 0.1f;

        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;

        try {
            // Apriamo il file tramite il suo Uri (content://...)
            extractor.setDataSource(context, uri, null);

            // Cerchiamo la prima traccia audio dentro il file
            int audioTrack = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    format = f;
                    break;
                }
            }
            if (audioTrack < 0 || !format.containsKey(MediaFormat.KEY_DURATION)) {
                points.add(durationSec);
                return new Result(points, normalized, normalizedThreshold);
            }

            extractor.selectTrack(audioTrack);
            long durationUs = Math.max(1L, format.getLong(MediaFormat.KEY_DURATION)); // Durata in microsecondi
            String mime = format.getString(MediaFormat.KEY_MIME);

            // Creiamo il decoder adatto al formato del file (es. audio/mpeg per MP3)
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean sawInputEOS = false;  // True quando abbiamo finito di leggere il file in ingresso
            boolean sawOutputEOS = false; // True quando il decoder ha sputato fuori l'ultimo campione

            // Ciclo principale di decodifica sequenziale dall'inizio alla fine del file
            while (!sawOutputEOS) {
                // 1) Passiamo dati compressi dal file al decoder (se c'è posto in ingresso)
                if (!sawInputEOS) {
                    int inIdx = codec.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        if (sampleSize < 0) {
                            // Fine del file raggiunta: segnaliamo EOS (End Of Stream) al decoder
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            sawInputEOS = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }

                // 2) Ritiriamo i campioni PCM decodificati dal decoder (se disponibili)
                int outIdx = codec.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                    if (outBuf != null && info.size > 0) {
                        // Calcoliamo in quale bin temporale cade questo blocco audio
                        int bin = (int) ((info.presentationTimeUs * numBins) / durationUs);
                        bin = Math.max(0, Math.min(numBins - 1, bin));

                        // Leggiamo i campioni audio a 16 bit (short da -32768 a +32767)
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        outBuf.order(ByteOrder.LITTLE_ENDIAN);
                        double sum = 0;
                        int cnt = 0;
                        while (outBuf.remaining() >= 2) {
                            // Valore assoluto normalizzato tra 0.0 e 1.0
                            sum += Math.abs(outBuf.getShort()) / 32768.0;
                            cnt++;
                        }
                        binSum[bin] += sum;
                        binCount[bin] += cnt;
                    }
                    // Restituiamo il buffer al decoder così può riusarlo
                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true;
                    }
                }
            }

            // Calcoliamo il volume medio di ogni bin e la media globale dell'intero brano
            double totalMeanSum = 0;
            int nonEmptyBins = 0;
            float maxMean = 0f;
            float[] binMean = new float[numBins];
            for (int i = 0; i < numBins; i++) {
                if (binCount[i] > 0) {
                    binMean[i] = (float) (binSum[i] / binCount[i]);
                    totalMeanSum += binMean[i];
                    if (binMean[i] > maxMean) maxMean = binMean[i];
                    nonEmptyBins++;
                }
            }

            if (nonEmptyBins > 0 && maxMean > 0f) {
                // Normalizziamo rispetto al bin più forte (per disegnare bene WaveformView)
                for (int i = 0; i < numBins; i++) {
                    normalized[i] = binMean[i] / maxMean;
                }

                // Soglia adattiva: consideriamo "silenzio" tutto ciò che sta sotto il 25% della media del brano
                float globalMean = (float) (totalMeanSum / nonEmptyBins);
                float threshold = globalMean * 0.25f;
                normalizedThreshold = threshold / maxMean;

                // Cerchiamo sequenze di almeno 2 bin consecutivi (~0,5 s) sotto soglia
                int silenceStart = -1;
                for (int i = 0; i <= numBins; i++) {
                    boolean isSilent = (i < numBins) && (binMean[i] < threshold);
                    if (isSilent && silenceStart < 0) {
                        silenceStart = i; // Inizia una zona silenziosa
                    } else if (!isSilent && silenceStart >= 0) {
                        // Finisce la zona silenziosa: se è durata almeno ~0,5 s ne prendiamo il centro
                        if (i - silenceStart >= 2) {
                            int centerBin = (silenceStart + i - 1) / 2;
                            float rawSec = (centerBin + 0.5f) * durationSec / numBins;
                            // Arrotondiamo a 0,5 s per avere valori puliti
                            float sec = Math.round(rawSec * 2f) / 2f;
                            if (sec > 0f && sec < durationSec && !points.contains(sec)) {
                                points.add(sec);
                            }
                        }
                        silenceStart = -1;
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Errore analisi audio", e);
        } finally {
            // Molto importante: liberiamo sempre decoder ed extractor per non sprecare memoria
            if (codec != null) {
                try {
                    codec.stop();
                    codec.release();
                } catch (Exception ignored) {}
            }
            extractor.release();
        }

        // La fine del brano è sempre l'ultimo punto disponibile
        if (!points.contains(durationSec)) {
            points.add(durationSec);
        }
        return new Result(points, normalized, normalizedThreshold);
    }
}
