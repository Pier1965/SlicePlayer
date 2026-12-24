# SlicePlayer v1.0

[Italiano](#italiano) | [English](#english) | [Русский](#русский)

---

## Italiano

Semplice app Android (scritta in **Java + layout XML**, senza librerie pesanti) pensata per lo studio delle lingue, la musica o il riascolto mirato: permette di selezionare un file audio, individuare automaticamente le pause di silenzio e riprodurre l'intero brano o un singolo spezzone per un numero configurabile di volte.

### Scarica l'APK (installazione diretta su Android 8.0+)
Puoi scaricare il file `SlicePlayer-v1.0.apk` già compilato dalla sezione **Releases**:
- **GitHub Releases**: https://github.com/Pier1965/SlicePlayer/releases
- **Codeberg Releases**: https://codeberg.org/pppc65/SlicePlayer/releases

Per installarla sul telefono: apri il file `.apk` scaricato, consenti *"Installa app sconosciute"* quando richiesto da Android e, se compare l'avviso di Play Protect su app da sviluppatore indipendente, tocca *"Altri dettagli → Installa comunque"*.

### Funzionalità principali
- **Selezione file audio** tramite il selettore di sistema (`ACTION_OPEN_DOCUMENT`), senza permessi invasivi sulla memoria.
- **Rilevamento automatico dei silenzi** (`MediaExtractor` + `MediaCodec`) con grafico del profilo audio e tacche visive sui punti di taglio.
- **Doppio slider (`RangeSlider`)** con aggancio (*snap*) automatico ai silenzi, **4 pulsanti** per spostarsi da un silenzio all'altro (`◀ Inizio`, `Inizio ▶`, `◀ Fine`, `Fine ▶`) e **caselle manuali** con controllo di coerenza (`Fine > Inizio`).
- **Riproduzione guidata**: pulsante unico **Play / Pausa** + **Stop**, contatore progressivo delle ripetizioni (`Ripetizione: X / N`), numero degli intervalli selezionati e posizione in tempo reale (assoluta e relativa).
- **Segnale di fine spezzone**: pausa di **1 secondo**, breve **beep** (`ToneGenerator`), pausa di **1 secondo** prima della ripetizione successiva.
- **Velocità regolabile**: `0.5x`, `0.75x`, `1.0x`, `1.25x` applicabile anche durante la riproduzione.
- **Cronologia persistente** fino a 200 file (riprende dall'ultimo file e conserva l'analisi dei silenzi per evitare ricalcoli) + esportazione automatica di un riepilogo leggibile in `Documenti/SlicePlayer/SlicePlayer_stato.txt`.
- **Look Dark** e icona adattiva vettoriale.

### Struttura del codice (per studiare il progetto)
Tutti i sorgenti in `app/src/main/java/com/pier/sliceplayer/` sono commentati in italiano:
- `MainActivity.java`: schermata principale, gestione pulsanti, slider, timer di riproduzione e UI.
- `AudioAnalyzer.java`: decodifica audio in background per trovare i punti di silenzio.
- `WaveformView.java`: `View` personalizzata che disegna il profilo sonoro e le zone di silenzio.
- `HistoryManager.java`: salvataggio JSON della cronologia e creazione del file `.txt` in `Documenti/SlicePlayer/`.

### Compilazione da terminale
Richiede **JDK 17** e **Android SDK (API 36)** (`minSdk 26`, Android 8.0+):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew installDebug
```

---

## English

A simple Android app (written in **Java + XML layouts**, with no heavy external libraries) designed for language learning, music practice, or focused listening: select an audio file, automatically detect silent pauses, and play either the whole track or a selected slice for a configurable number of repetitions.

### Download APK (direct install on Android 8.0+)
You can download the pre-built `SlicePlayer-v1.0.apk` from the **Releases** section:
- **GitHub Releases**: https://github.com/Pier1965/SlicePlayer/releases
- **Codeberg Releases**: https://codeberg.org/pppc65/SlicePlayer/releases

To install on your phone: open the downloaded `.apk` file, allow *"Install unknown apps"* when prompted by Android, and if Google Play Protect shows a warning about an unrecognized developer, tap *"More details → Install anyway"*.

### Key Features
- **Audio file picker** via Android's system picker (`ACTION_OPEN_DOCUMENT`), with no broad storage permissions required.
- **Automatic silence detection** (`MediaExtractor` + `MediaCodec`) with an audio waveform preview and visual snap markers.
- **Dual `RangeSlider`** with automatic snapping to silent pauses, **4 step buttons** (`◀ Inizio`, `Inizio ▶`, `◀ Fine`, `Fine ▶`) to jump between silences, and **manual time inputs** with validation (`End > Start`).
- **Guided playback**: unified **Play / Pause** toggle + **Stop**, loop counter (`Ripetizione: X / N`), selected interval range, and real-time position (absolute and relative).
- **End-of-slice cue**: **1 second** of silence, a short **beep** (`ToneGenerator`), and **1 second** of silence before the next repetition.
- **Playback speed**: `0.5x`, `0.75x`, `1.0x`, `1.25x` (changeable even during playback).
- **Persistent history** up to 200 files (restores the last played file and caches silence analysis) + automatic readable summary exported to `Documents/SlicePlayer/SlicePlayer_stato.txt`.
- **Dark theme** and adaptive vector icon.

### Build from Terminal
Requires **JDK 17** and **Android SDK (API 36)** (`minSdk 26`, Android 8.0+):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew installDebug
```

---

## Русский

Простое Android-приложение (написано на **Java + XML**, без тяжёлых сторонних библиотек) для изучения языков, занятий музыкой и повторного прослушивания: позволяет выбрать аудиофайл, автоматически найти паузы тишины и воспроизводить весь файл или выбранный фрагмент заданное число раз.

### Скачать APK (прямая установка на Android 8.0+)
Готовый файл `SlicePlayer-v1.0.apk` можно скачать в разделе **Releases**:
- **GitHub Releases**: https://github.com/Pier1965/SlicePlayer/releases
- **Codeberg Releases**: https://codeberg.org/pppc65/SlicePlayer/releases

Чтобы установить на телефон: откройте скачанный `.apk`, разрешите *«Установку из неизвестных источников»* по запросу Android, а если Play Protect покажет предупреждение о неизвестном разработчике, нажмите *«Подробнее → Всё равно установить»*.

### Основные возможности
- **Выбор аудиофайла** через системный проводник (`ACTION_OPEN_DOCUMENT`), без лишних разрешений на доступ к памяти.
- **Автоматический поиск тишины** (`MediaExtractor` + `MediaCodec`) с отображением профиля громкости и меток привязки.
- **Двойной ползунок (`RangeSlider`)** с автоматической привязкой к паузам тишины, **4 кнопки** перехода от паузы к паузе и **ручной ввод** секунд с проверкой (`конец > начала`).
- **Удобное управление**: единая кнопка **Play / Пауза** + **Stop**, счётчик повторов, номера выбранных интервалов и текущая позиция в реальном времени (абсолютная и относительная).
- **Сигнал окончания фрагмента**: **1 секунда** тишины, короткий **звуковой сигнал** (`ToneGenerator`) и **1 секунда** тишины перед следующим повтором.
- **Скорость воспроизведения**: `0.5x`, `0.75x`, `1.0x`, `1.25x` (можно менять прямо во время прослушивания).
- **История до 200 файлов** (восстанавливает последний файл и сохраняет результаты анализа тишины) + автоматический текстовый отчёт в `Documents/SlicePlayer/SlicePlayer_stato.txt`.
- **Тёмная тема** и адаптивная векторная иконка.

### Сборка из терминала
Требуются **JDK 17** и **Android SDK (API 36)** (`minSdk 26`, Android 8.0+):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew installDebug
```

---

## Repository / Licenza / Credits
- **GitHub**: https://github.com/Pier1965/SlicePlayer
- **Codeberg**: https://codeberg.org/pppc65/SlicePlayer
- **License**: GNU General Public License v3.0 ([LICENSE](LICENSE))
- **Idea, design & testing**: Pier (`Pier1965`)
- **Guided development & tutoring**: Antigravity (Gemini)
