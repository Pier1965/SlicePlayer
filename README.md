# SlicePlayer v1.0

Semplice app Android (scritta in **Java + layout XML**, senza librerie pesanti) pensata per lo studio delle lingue, la musica o il riascolto mirato: permette di selezionare un file audio, individuare automaticamente le pause di silenzio e riprodurre l'intero brano o un singolo spezzone per un numero configurabile di volte.

## Funzionalità principali
- **Selezione file audio** tramite il selettore di sistema (`ACTION_OPEN_DOCUMENT`), senza richiedere permessi invasivi sulla memoria.
- **Rilevamento automatico dei silenzi** (`MediaExtractor` + `MediaCodec`) con grafico del profilo audio e tacche visive sui punti di taglio.
- **Doppio slider (`RangeSlider`)** con aggancio (*snap*) automatico ai silenzi, **4 pulsanti** per spostarsi da un silenzio all'altro (`◀ Inizio`, `Inizio ▶`, `◀ Fine`, `Fine ▶`) e **caselle manuali** con controllo di coerenza (`Fine > Inizio`).
- **Riproduzione guidata**: pulsante unico **Play / Pausa** + **Stop**, contatore progressivo delle ripetizioni (`Ripetizione: X / N`), numero degli intervalli selezionati e posizione in tempo reale (assoluta e relativa).
- **Segnale di fine spezzone**: pausa di **1 secondo**, breve **beep** (`ToneGenerator`), pausa di **1 secondo** prima della ripetizione successiva.
- **Velocità regolabile**: `0.5x`, `0.75x`, `1.0x`, `1.25x` applicabile anche durante la riproduzione.
- **Cronologia persistente** fino a 200 file (riprende dall'ultimo file e conserva l'analisi dei silenzi per evitare ricalcoli) + esportazione automatica di un riepilogo leggibile in `Documenti/SlicePlayer/SlicePlayer_stato.txt`.
- **Look Dark** e icona adattiva vettoriale.

## Struttura del codice (per studiare il progetto)
Tutti i sorgenti in `app/src/main/java/com/pier/sliceplayer/` sono ampiamente commentati in italiano:
- `MainActivity.java`: schermata principale, gestione pulsanti, slider, timer di riproduzione e UI.
- `AudioAnalyzer.java`: decodifica audio in background per trovare i punti di silenzio.
- `WaveformView.java`: `View` personalizzata che disegna il profilo sonoro e le zone di silenzio.
- `HistoryManager.java`: salvataggio JSON della cronologia e creazione del file `.txt` in `Documenti/SlicePlayer/`.

## Compilazione da terminale
Richiede **JDK 17** e **Android SDK (API 36)** (`minSdk 26`, Android 8.0+):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew installDebug
```

## Repository e Licenza
- **GitHub**: https://github.com/Pier1965/SlicePlayer
- **Codeberg**: https://codeberg.org/<tuo-username>/SlicePlayer
- **Licenza**: GNU General Public License v3.0 ([LICENSE](LICENSE))

## Credits
- **Idea, progettazione e test**: Pier (`Pier1965`)
- **Sviluppo guidato e tutoraggio**: Antigravity (Gemini)
