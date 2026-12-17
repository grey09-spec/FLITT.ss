import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;
import javax.sound.midi.*;
import javax.sound.sampled.*;

public class AudioEngine {

    static class NoteEvent {
        int[] midis;
        double startSec, durSec;
        NoteEvent(int[] m, double s, double d) { midis = m; startSec = s; durSec = d; }
    }

    private final Object lock = new Object();
    private final AtomicLong playbackId = new AtomicLong(0);
    private Thread thread;
    private SourceDataLine activeLine;
    private Sequencer activeSequencer;
    private Synthesizer midiSynth;
    private volatile MediaPlayer activeMediaPlayer;

    public volatile Models.Track current;
    private volatile Runnable onEnded;
    private volatile boolean muted, seekPending, playing;
    private volatile double volume = 0.75;
    private volatile double fadeMultiplier = 1.0;
    private volatile int seekSec;
    private volatile double currentPosSec;

    public void setOnEnded(Runnable r) {
        this.onEnded = r;
    }

    public boolean isPlaying() {
        return playing;
    }

    public int getElapsedSec() {
        return Math.max(0, (int) Math.floor(currentPosSec));
    }

    public void setVolume(double vol, boolean isMuted) {
        this.volume = Math.max(0.0, Math.min(1.0, vol));
        this.muted = isMuted;
        applyMidiGain();
        applyMediaGain();
    }

    public void setFadeMultiplier(double mult) {
        this.fadeMultiplier = Math.max(0.0, Math.min(1.0, mult));
        applyMidiGain();
        applyMediaGain();
    }

    private double effectiveGain() {
        return muted ? 0.0 : volume * fadeMultiplier;
    }

    private void applyMediaGain() {
        MediaPlayer mp = activeMediaPlayer;
        if (mp != null) {
            double g = effectiveGain();
            Platform.runLater(() -> {
                try { mp.setVolume(g); } catch (Exception ignored) { }
            });
        }
    }

    private void applyMidiGain() {
        synchronized (lock) {
            if (midiSynth != null && midiSynth.isOpen()) {
                int v = (int) Math.round(effectiveGain() * 127.0);
                MidiChannel[] chs = midiSynth.getChannels();
                if (chs.length > 0 && chs[0] != null) chs[0].controlChange(7, v);
                if (chs.length > 1 && chs[1] != null) chs[1].controlChange(7, (int) Math.round(v * 0.78));
            }
        }
    }

    public void seek(int sec) {
        this.seekSec = Math.max(0, sec);
        this.currentPosSec = this.seekSec;
        MediaPlayer mp = activeMediaPlayer;
        if (mp != null) {
            int target = this.seekSec;
            Platform.runLater(() -> {
                try { mp.seek(Duration.seconds(target)); } catch (Exception ignored) { }
            });
        } else {
            this.seekPending = true;
        }
    }

    public void pause() {
        stopPlaybackInternal();
    }

    public void stop() {
        stopPlaybackInternal();
    }

    private void stopPlaybackInternal() {
        playbackId.incrementAndGet();
        playing = false;
        Thread prev;
        MediaPlayer oldMp;
        synchronized (lock) {
            prev = thread;
            thread = null;
            oldMp = activeMediaPlayer;
            activeMediaPlayer = null;
            if (activeLine != null) {
                try { activeLine.stop(); activeLine.flush(); activeLine.close(); } catch (Exception ignored) { }
                activeLine = null;
            }
            if (activeSequencer != null) {
                try { if (activeSequencer.isOpen()) { activeSequencer.stop(); activeSequencer.close(); } } catch (Exception ignored) { }
                activeSequencer = null;
            }
            silenceMidiLocked();
        }
        if (oldMp != null) {
            Platform.runLater(() -> {
                try { oldMp.stop(); oldMp.dispose(); } catch (Exception ignored) { }
            });
        }
        if (prev != null && prev.isAlive() && prev != Thread.currentThread()) {
            prev.interrupt();
            try { prev.join(180); } catch (InterruptedException ignored) { }
        }
    }

    public void shutdown() {
        stopPlaybackInternal();
        synchronized (lock) {
            if (midiSynth != null && midiSynth.isOpen()) {
                try { midiSynth.close(); } catch (Exception ignored) { }
            }
        }
    }

    public void play(Models.Track t, int startSec) {
        stopPlaybackInternal();
        if (t == null) return;
        this.current = t;
        this.currentPosSec = Math.max(0, startSec);
        this.seekPending = false;
        this.playing = true;

        final long myId = playbackId.incrementAndGet();
        final AtomicBoolean endedFired = new AtomicBoolean(false);

        if (t.audioFile != null && t.audioFile.exists()) {
            String lo = t.audioFile.getName().toLowerCase();
            if (lo.endsWith(".mp3") || lo.endsWith(".m4a") || lo.endsWith(".aac")) {
                playMediaFile(t, startSec, myId, endedFired);
                return;
            }
        }

        Thread next = new Thread(() -> {
            if (playbackId.get() != myId) return;
            boolean naturalEnd = false;
            if (t.audioFile != null && t.audioFile.exists()) {
                String lo = t.audioFile.getName().toLowerCase();
                if (lo.endsWith(".mid") || lo.endsWith(".midi")) naturalEnd = streamMidiFile(t, startSec, myId);
                else naturalEnd = streamWav(t, startSec, myId);
            } else {
                int status = playMidiPiano(t, startSec, myId);
                if (status == 1) naturalEnd = true;
                else if (status == -1 && playbackId.get() == myId) {
                    naturalEnd = playFallbackSynth(t, startSec, myId);
                }
            }
            if (naturalEnd && playbackId.get() == myId && endedFired.compareAndSet(false, true)) {
                playing = false;
                Runnable cb = onEnded;
                if (cb != null) cb.run();
            }
        }, "flitt-audio-" + myId);
        next.setDaemon(true);

        synchronized (lock) {
            if (playbackId.get() == myId) {
                thread = next;
                next.start();
            }
        }
    }

    private void playMediaFile(Models.Track t, int startSec, long myId, AtomicBoolean endedFired) {
        Platform.runLater(() -> {
            if (playbackId.get() != myId) return;
            try {
                Media media = new Media(t.audioFile.toURI().toString());
                MediaPlayer mp = new MediaPlayer(media);
                synchronized (lock) {
                    if (playbackId.get() != myId) {
                        mp.dispose();
                        return;
                    }
                    activeMediaPlayer = mp;
                }
                mp.setVolume(effectiveGain());

                mp.setOnReady(() -> {
                    if (playbackId.get() != myId) {
                        mp.dispose();
                        return;
                    }
                    Duration total = mp.getTotalDuration();
                    if (total != null && !total.isUnknown() && total.toSeconds() > 0) {
                        t.durationSec = Math.max(1, (int) Math.round(total.toSeconds()));
                    }
                    if (startSec > 0) {
                        mp.seek(Duration.seconds(startSec));
                    }
                    mp.play();
                });

                mp.currentTimeProperty().addListener((obs, oldT, newT) -> {
                    if (playbackId.get() == myId && newT != null) {
                        currentPosSec = newT.toSeconds();
                    }
                });

                mp.setOnEndOfMedia(() -> {
                    if (playbackId.get() == myId && endedFired.compareAndSet(false, true)) {
                        synchronized (lock) {
                            if (activeMediaPlayer == mp) activeMediaPlayer = null;
                        }
                        try { mp.dispose(); } catch (Exception ignored) { }
                        playing = false;
                        Runnable cb = onEnded;
                        if (cb != null) cb.run();
                    }
                });

                mp.setOnError(() -> {
                    System.err.println("MP3 playback error: " + mp.getError());
                    if (playbackId.get() == myId) {
                        playing = false;
                    }
                });
            } catch (Exception e) {
                System.err.println("Failed to load audio file: " + e.getMessage());
                if (playbackId.get() == myId) playing = false;
            }
        });
    }

    public void playChime() {
        Thread chimeThread = new Thread(() -> {
            try {
                synchronized (lock) {
                    if (midiSynth == null) midiSynth = MidiSystem.getSynthesizer();
                    if (!midiSynth.isOpen()) midiSynth.open();
                    if (midiSynth.getDefaultSoundbank() != null) {
                        MidiChannel ch = midiSynth.getChannels()[2];
                        ch.programChange(9); // Celesta bell tone
                        ch.controlChange(7, 110);
                        ch.controlChange(91, 70);
                        int[] notes = {72, 76, 79, 84};
                        for (int n : notes) {
                            ch.noteOn(n, 92);
                            try { lock.wait(210); } catch (InterruptedException ignored) { }
                        }
                        try { lock.wait(900); } catch (InterruptedException ignored) { }
                        for (int n : notes) ch.noteOff(n);
                        return;
                    }
                }
            } catch (Exception ignored) { }

            // Fallback soft bell PCM chime
            try {
                float sr = 22050f;
                AudioFormat af = new AudioFormat(sr, 16, 1, true, false);
                SourceDataLine line = AudioSystem.getSourceDataLine(af);
                line.open(af, 2048);
                line.start();
                double[] freqs = {523.25, 659.25, 783.99};
                int samples = (int) (sr * 1.1);
                byte[] buf = new byte[samples * 2];
                for (int i = 0; i < samples; i++) {
                    double sec = i / sr;
                    double s = 0;
                    for (int k = 0; k < freqs.length; k++) {
                        double dt = sec - k * 0.16;
                        if (dt > 0) s += Math.sin(2 * Math.PI * freqs[k] * dt) * Math.exp(-dt * 4.5) * 0.35;
                    }
                    short pcm = (short) (Math.max(-1, Math.min(1, s)) * 24000);
                    buf[2 * i] = (byte) (pcm & 0xFF);
                    buf[2 * i + 1] = (byte) ((pcm >> 8) & 0xFF);
                }
                line.write(buf, 0, buf.length);
                line.drain();
                line.stop();
                line.close();
            } catch (Exception ignored) { }
        }, "flitt-chime");
        chimeThread.setDaemon(true);
        chimeThread.start();
    }

    public static int probeDurationSec(File f, int fallbackSec) {
        if (f == null || !f.exists()) return fallbackSec;
        String lo = f.getName().toLowerCase();
        try {
            if (lo.endsWith(".wav")) {
                try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
                    AudioFormat fmt = in.getFormat();
                    long frames = in.getFrameLength();
                    if (frames > 0 && fmt.getFrameRate() > 0) {
                        return Math.max(1, (int) Math.round(frames / fmt.getFrameRate()));
                    }
                }
            } else if (lo.endsWith(".mid") || lo.endsWith(".midi")) {
                Sequence seq = MidiSystem.getSequence(f);
                long us = seq.getMicrosecondLength();
                if (us > 0) return Math.max(1, (int) Math.round(us / 1_000_000.0));
            }
        } catch (Exception ignored) { }
        return fallbackSec;
    }

    private void silenceMidiLocked() {
        if (midiSynth != null && midiSynth.isOpen()) {
            MidiChannel[] chs = midiSynth.getChannels();
            for (int i = 0; i < Math.min(2, chs.length); i++) {
                if (chs[i] != null) {
                    chs[i].controlChange(64, 0);
                    chs[i].allNotesOff();
                    chs[i].allSoundOff();
                }
            }
        }
    }

    private boolean streamMidiFile(Models.Track t, int startSec, long myId) {
        Sequencer seq = null;
        try {
            seq = MidiSystem.getSequencer(false);
            synchronized (lock) {
                if (playbackId.get() != myId) return false;
                if (midiSynth == null) midiSynth = MidiSystem.getSynthesizer();
                if (!midiSynth.isOpen()) midiSynth.open();
                seq.open();
                seq.getTransmitter().setReceiver(midiSynth.getReceiver());
                activeSequencer = seq;
            }
            Sequence sequence = MidiSystem.getSequence(t.audioFile);
            seq.setSequence(sequence);
            long lenUs = Math.max(1_000_000L, sequence.getMicrosecondLength());
            t.durationSec = Math.max(1, (int) Math.round(lenUs / 1_000_000.0));
            seq.setMicrosecondPosition(Math.min(lenUs - 10_000L, startSec * 1_000_000L));
            seq.start();
            while (playbackId.get() == myId && seq.isRunning()) {
                if (seekPending) {
                    seekPending = false;
                    seq.setMicrosecondPosition(Math.min(lenUs - 10_000L, seekSec * 1_000_000L));
                }
                currentPosSec = seq.getMicrosecondPosition() / 1_000_000.0;
                int v = (int) Math.round(effectiveGain() * 127.0);
                synchronized (lock) {
                    if (midiSynth != null && midiSynth.isOpen()) {
                        for (MidiChannel ch : midiSynth.getChannels()) if (ch != null) ch.controlChange(7, v);
                    }
                }
                try { Thread.sleep(30); } catch (InterruptedException ie) { return false; }
            }
            return playbackId.get() == myId && seq.getMicrosecondPosition() >= lenUs - 250_000L;
        } catch (Exception ignored) {
            return false;
        } finally {
            synchronized (lock) {
                if (seq != null && seq.isOpen()) {
                    try { seq.stop(); seq.close(); } catch (Exception ignored) { }
                }
                if (activeSequencer == seq) activeSequencer = null;
                if (playbackId.get() == myId) silenceMidiLocked();
            }
        }
    }

    private boolean streamWav(Models.Track t, int startSec, long myId) {
        int curStart = startSec;
        while (playbackId.get() == myId) {
            SourceDataLine line = null;
            try (AudioInputStream raw = AudioSystem.getAudioInputStream(t.audioFile)) {
                AudioFormat base = raw.getFormat();
                if (raw.getFrameLength() > 0 && base.getFrameRate() > 0) {
                    t.durationSec = Math.max(1, (int) Math.round(raw.getFrameLength() / base.getFrameRate()));
                }
                AudioFormat fmt = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, base.getSampleRate(),
                        16, base.getChannels(), base.getChannels() * 2, base.getSampleRate(), false);
                try (AudioInputStream in = AudioSystem.getAudioInputStream(fmt, raw)) {
                    line = AudioSystem.getSourceDataLine(fmt);
                    synchronized (lock) {
                        if (playbackId.get() != myId) return false;
                        line.open(fmt, 8192);
                        line.start();
                        activeLine = line;
                    }
                    long skipBytes = (long) (curStart * fmt.getFrameRate()) * fmt.getFrameSize();
                    while (skipBytes > 0 && playbackId.get() == myId) {
                        long skipped = in.skip(skipBytes);
                        if (skipped <= 0) break;
                        skipBytes -= skipped;
                    }
                    long playedBytes = (long) (curStart * fmt.getFrameRate()) * fmt.getFrameSize();
                    double bytesPerSec = fmt.getFrameRate() * fmt.getFrameSize();
                    byte[] buf = new byte[4096];
                    int read;
                    while (playbackId.get() == myId && (read = in.read(buf)) != -1) {
                        if (seekPending) {
                            curStart = seekSec;
                            seekPending = false;
                            line.flush();
                            break;
                        }
                        double gain = effectiveGain();
                        for (int i = 0; i < read - 1; i += 2) {
                            short s = (short) ((buf[i + 1] << 8) | (buf[i] & 0xFF));
                            s = (short) (s * gain);
                            buf[i] = (byte) (s & 0xFF);
                            buf[i + 1] = (byte) ((s >> 8) & 0xFF);
                        }
                        if (playbackId.get() != myId) return false;
                        line.write(buf, 0, read);
                        playedBytes += read;
                        if (bytesPerSec > 0) currentPosSec = playedBytes / bytesPerSec;
                    }
                    if (!seekPending) {
                        if (playbackId.get() == myId) {
                            line.drain();
                            return true;
                        }
                        return false;
                    }
                }
            } catch (Exception e) {
                return false;
            } finally {
                if (line != null) {
                    synchronized (lock) {
                        try { line.stop(); line.close(); } catch (Exception ignored) { }
                        if (activeLine == line) activeLine = null;
                    }
                }
            }
        }
        return false;
    }

    // Returns 1 on natural end, 0 on manual stop/interrupt, -1 if MIDI synth unavailable.
    private int playMidiPiano(Models.Track t, int startSec, long myId) {
        MidiChannel chMel, chBas;
        try {
            synchronized (lock) {
                if (playbackId.get() != myId) return 0;
                if (midiSynth == null) midiSynth = MidiSystem.getSynthesizer();
                if (!midiSynth.isOpen()) midiSynth.open();
                if (midiSynth.getDefaultSoundbank() == null) return -1;
                silenceMidiLocked();
                chMel = midiSynth.getChannels()[0];
                chBas = midiSynth.getChannels()[1];
                chMel.programChange(t.program);
                chBas.programChange(t.program);
                chMel.controlChange(91, 52);
                chBas.controlChange(91, 60);
                chBas.controlChange(64, 96);
            }
        } catch (Exception e) {
            return -1;
        }

        NoteEvent[] mel = parse(t.melody, t.bpm);
        NoteEvent[] bas = parse(t.bass, t.bpm);
        double melLen = scoreLen(mel), basLen = scoreLen(bas);

        int lastMel = -1, lastBas = -1, lastVol = -1;
        double playTime = startSec;
        long lastNano = System.nanoTime();
        boolean naturalEnd = false;

        while (playbackId.get() == myId) {
            if (playTime >= t.durationSec) {
                naturalEnd = true;
                break;
            }
            currentPosSec = playTime;

            int v = (int) Math.round(effectiveGain() * 127.0);
            if (v != lastVol) {
                synchronized (lock) {
                    if (playbackId.get() != myId) break;
                    chMel.controlChange(7, v);
                    chBas.controlChange(7, (int) Math.round(v * 0.78));
                }
                lastVol = v;
            }
            if (seekPending) {
                playTime = Math.min(t.durationSec, seekSec);
                currentPosSec = playTime;
                seekPending = false;
                synchronized (lock) {
                    if (playbackId.get() != myId) break;
                    silenceMidiLocked();
                }
                lastMel = -1;
                lastBas = -1;
                lastNano = System.nanoTime();
                continue;
            }

            int mIdx = findEvent(mel, playTime % melLen);
            if (mIdx != lastMel) {
                synchronized (lock) {
                    if (playbackId.get() != myId) break;
                    if (lastMel >= 0) for (int n : mel[lastMel].midis) chMel.noteOff(n);
                    if (mIdx >= 0) for (int n : mel[mIdx].midis) chMel.noteOn(n, 84);
                }
                lastMel = mIdx;
            }

            int bIdx = findEvent(bas, playTime % basLen);
            if (bIdx != lastBas) {
                synchronized (lock) {
                    if (playbackId.get() != myId) break;
                    chBas.controlChange(64, 0);
                    if (lastBas >= 0) for (int n : bas[lastBas].midis) chBas.noteOff(n);
                    chBas.controlChange(64, 96);
                    if (bIdx >= 0) for (int n : bas[bIdx].midis) chBas.noteOn(n, 62);
                }
                lastBas = bIdx;
            }

            try { Thread.sleep(15); } catch (InterruptedException ie) { break; }
            long now = System.nanoTime();
            playTime += (now - lastNano) / 1_000_000_000.0;
            lastNano = now;
        }

        synchronized (lock) {
            if (playbackId.get() == myId) silenceMidiLocked();
        }
        return naturalEnd && playbackId.get() == myId ? 1 : 0;
    }

    private boolean playFallbackSynth(Models.Track t, int startSec, long myId) {
        SourceDataLine line = null;
        try {
            NoteEvent[] mel = parse(t.melody, t.bpm);
            NoteEvent[] bas = parse(t.bass, t.bpm);
            double melLen = scoreLen(mel), basLen = scoreLen(bas);
            float sr = 22050f;
            AudioFormat af = new AudioFormat(sr, 16, 1, true, false);
            line = AudioSystem.getSourceDataLine(af);
            synchronized (lock) {
                if (playbackId.get() != myId) return false;
                line.open(af, 2048);
                line.start();
                activeLine = line;
            }
            byte[] buf = new byte[512];
            long pos = (long) (startSec * sr);
            long endPos = (long) (t.durationSec * sr);
            while (playbackId.get() == myId && pos < endPos) {
                if (seekPending) {
                    pos = (long) (Math.min(t.durationSec, seekSec) * sr);
                    seekPending = false;
                }
                double vol = effectiveGain();
                for (int i = 0; i < buf.length / 2; i++) {
                    double sec = pos++ / sr;
                    double s = renderPcm(mel, melLen, sec, true) + renderPcm(bas, basLen, sec, false);
                    short pcm = (short) (Math.tanh(s * 1.1) * 0.4 * vol * 32767);
                    buf[2 * i] = (byte) (pcm & 0xFF);
                    buf[2 * i + 1] = (byte) ((pcm >> 8) & 0xFF);
                }
                currentPosSec = pos / sr;
                if (playbackId.get() != myId) return false;
                line.write(buf, 0, buf.length);
            }
            if (playbackId.get() == myId && pos >= endPos) {
                line.drain();
                return true;
            }
            return false;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (line != null) {
                synchronized (lock) {
                    try { line.stop(); line.close(); } catch (Exception ignored) { }
                    if (activeLine == line) activeLine = null;
                }
            }
        }
    }

    private double renderPcm(NoteEvent[] ev, double len, double sec, boolean lead) {
        int idx = findEvent(ev, sec % len);
        if (idx < 0 || ev[idx].midis.length == 0) return 0;
        NoteEvent e = ev[idx];
        double dt = (sec % len) - e.startSec;
        double env = Math.min(1, dt / 0.015) * Math.min(1, (e.durSec - dt) / 0.04) * Math.exp(-dt * 2.0);
        double sum = 0;
        for (int m : e.midis) {
            double f = 440.0 * Math.pow(2.0, (m - 69) / 12.0);
            sum += Math.sin(2 * Math.PI * f * sec) + 0.2 * Math.sin(4 * Math.PI * f * sec);
        }
        return (sum / e.midis.length) * env * (lead ? 0.55 : 0.35);
    }

    private NoteEvent[] parse(String score, int bpm) {
        if (score == null || score.isBlank()) return new NoteEvent[0];
        String[] tok = score.trim().split("\\s+");
        NoteEvent[] out = new NoteEvent[tok.length];
        double step = 30.0 / bpm, cur = 0;
        for (int i = 0; i < tok.length; i++) {
            String[] p = tok[i].split(":");
            double dur = Double.parseDouble(p[1]) * step;
            int[] m;
            if (p[0].equals("R")) m = new int[0];
            else {
                String[] ns = p[0].split("\\+");
                m = new int[ns.length];
                for (int j = 0; j < ns.length; j++) m[j] = toMidi(ns[j]);
            }
            out[i] = new NoteEvent(m, cur, dur);
            cur += dur;
        }
        return out;
    }

    private double scoreLen(NoteEvent[] ev) {
        return ev.length == 0 ? 1 : ev[ev.length - 1].startSec + ev[ev.length - 1].durSec;
    }

    private int findEvent(NoteEvent[] ev, double t) {
        for (int i = 0; i < ev.length; i++)
            if (t >= ev[i].startSec && t < ev[i].startSec + ev[i].durSec) return i;
        return -1;
    }

    private int toMidi(String n) {
        int base = switch (n.charAt(0)) {
            case 'C' -> 0; case 'D' -> 2; case 'E' -> 4; case 'F' -> 5;
            case 'G' -> 7; case 'A' -> 9; default -> 11;
        };
        int idx = 1;
        if (n.length() > 2 && n.charAt(1) == '#') { base++; idx = 2; }
        else if (n.length() > 2 && n.charAt(1) == 'b') { base--; idx = 2; }
        return (Integer.parseInt(n.substring(idx)) + 1) * 12 + base;
    }
}