package com.pier.sliceplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.Collections;
import java.util.List;

/**
 * WaveformView è una "View" personalizzata (cioè un componente grafico disegnato da noi).
 * Il suo compito è mostrare sopra lo slider una versione semplificata del volume del brano:
 * - le zone con audio dentro l'intervallo scelto sono blu/azzurre;
 * - le zone fuori dall'intervallo sono grigio scuro;
 * - le zone di silenzio sono evidenziate con uno sfondo rosso scuro tenue;
 * - in basso compaiono delle tacche rosse nei punti esatti di aggancio ("snap") dello slider.
 */
public class WaveformView extends View {

    // Oggetti "Paint" = i pennelli con cui disegniamo sul Canvas (colore, spessore, ecc.)
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint silencePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint snapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Dati da disegnare: array di volumi normalizzati tra 0.0 e 1.0
    private float[] levels = new float[0];
    // Lista dei punti di silenzio (in secondi) dove si aggancia lo slider
    private List<Float> silencePoints = Collections.emptyList();
    private float durationSec = 1f;
    // Porzione attualmente selezionata dallo slider (espressa da 0.0 a 1.0)
    private float startRatio = 0f;
    private float endRatio = 1f;
    // Soglia sotto la quale un segmento viene considerato silenzio
    private float silenceThreshold = 0.1f;

    /**
     * Costruttore chiamato automaticamente da Android quando legge <com.pier.sliceplayer.WaveformView> nell'XML.
     */
    public WaveformView(Context context, AttributeSet attrs) {
        super(context, attrs);
        activePaint.setColor(Color.parseColor("#82B1FF"));    // Azzurro chiaro (look dark)
        inactivePaint.setColor(Color.parseColor("#455A64"));  // Grigio-blu spento
        silencePaint.setColor(Color.parseColor("#3B2327"));   // Rosso scuro tenue per i silenzi
        snapPaint.setColor(Color.parseColor("#FF5252"));      // Rosso vivo per le tacche di snap
        snapPaint.setStrokeWidth(2f);
    }

    /**
     * Riceve i nuovi dati calcolati da AudioAnalyzer e chiede ad Android di ridisegnare la vista.
     */
    public void setData(float[] levels, float silenceThreshold, List<Float> silencePoints, float durationSec) {
        this.levels = levels != null ? levels : new float[0];
        this.silenceThreshold = silenceThreshold;
        this.silencePoints = silencePoints != null ? silencePoints : Collections.emptyList();
        this.durationSec = Math.max(1f, durationSec);
        invalidate(); // Dice ad Android: "i dati sono cambiati, richiama onDraw() appena puoi"
    }

    /**
     * Aggiorna la zona evidenziata quando l'utente sposta le due maniglie dello slider.
     */
    public void setSelection(float startRatio, float endRatio) {
        this.startRatio = Math.max(0f, Math.min(1f, startRatio));
        this.endRatio = Math.max(0f, Math.min(1f, endRatio));
        invalidate();
    }

    /**
     * Metodo chiamato da Android ogni volta che la View va disegnata sullo schermo.
     * Canvas è la "tela" su cui disegniamo linee e rettangoli usando coordinate (x, y) in pixel.
     */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (levels.length == 0) return; // Se non c'è ancora nessun file analizzato, non disegna nulla

        int w = getWidth();   // Larghezza attuale della View in pixel
        int h = getHeight();  // Altezza attuale della View in pixel
        float centerY = h / 2f;
        float stepX = (float) w / levels.length; // Spazio orizzontale per ogni barretta
        float barWidth = Math.max(2f, stepX * 0.7f);

        // Disegniamo una barretta verticale per ciascun campione di volume
        for (int i = 0; i < levels.length; i++) {
            float ratio = (float) i / levels.length; // Posizione normalizzata (0.0 = inizio, 1.0 = fine)
            boolean inside = ratio >= startRatio && ratio <= endRatio;
            float amp = levels[i];
            float x = i * stepX + stepX / 2f;

            if (amp < silenceThreshold) {
                // Se il volume è sotto soglia, coloriamo l'intera altezza come zona di silenzio
                silencePaint.setStrokeWidth(Math.max(barWidth, stepX));
                canvas.drawLine(x, 0, x, h, silencePaint);
            } else {
                // Altrimenti disegniamo una barretta centrata verticalmente, alta in base al volume
                Paint p = inside ? activePaint : inactivePaint;
                p.setStrokeWidth(barWidth);
                float barH = Math.max(6f, amp * (h * 0.85f));
                canvas.drawLine(x, centerY - barH / 2f, x, centerY + barH / 2f, p);
            }
        }

        // Disegniamo in basso le piccole tacche rosse sui punti esatti dove si aggancia lo slider
        for (float sec : silencePoints) {
            float x = (sec / durationSec) * w;
            canvas.drawLine(x, h * 0.7f, x, h, snapPaint);
        }
    }
}
