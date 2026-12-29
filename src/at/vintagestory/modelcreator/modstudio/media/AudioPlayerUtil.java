package at.vintagestory.modelcreator.modstudio.media;

import org.newdawn.slick.openal.OggData;
import org.newdawn.slick.openal.OggDecoder;
import org.newdawn.slick.openal.OggInputStream;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Thread-safe, headless-safe audio player and metadata prober for Vintage Story {@code .ogg} and {@code .wav} assets.
 * <p>
 * Decodes OGG Vorbis using {@link OggInputStream} / {@link OggDecoder} from {@code libs/slick-util.jar}
 * (16-bit signed PCM in {@link ByteOrder#nativeOrder()}) and WAV via {@link AudioSystem}, streaming
 * frame-aligned PCM chunks to a {@link SourceDataLine} on a daemon background thread.
 */
public class AudioPlayerUtil {

    public enum PlaybackStatus {
        IDLE,
        PLAYING,
        STOPPED,
        FINISHED,
        ERROR
    }

    public record PlaybackState(PlaybackStatus status, Path file, String message) {
    }

    public record AudioInfo(
            String format,
            int sampleRate,
            int channels,
            double durationSeconds,
            long fileSizeBytes,
            boolean valid,
            String errorMessage
    ) {
        public String channelLabel() {
            if (channels == 1) return "Mono";
            if (channels == 2) return "Stereo";
            return channels > 0 ? channels + " ch" : "-";
        }
    }

    private static final int STREAM_CHUNK_BYTES = 8192;
    private static final long SMALL_OGG_PROBE_LIMIT_BYTES = 256 * 1024L;

    private final Object lock = new Object();
    private final AtomicLong generation = new AtomicLong(0);

    private volatile boolean playing = false;
    private volatile boolean stopRequested = false;
    private volatile float volume = 0.85f;
    private volatile Path currentFile = null;

    private Thread activeThread = null;
    private SourceDataLine activeLine = null;

    /**
     * Plays an {@code .ogg} or {@code .wav} file asynchronously on a daemon thread.
     * Any currently playing sound is stopped cleanly first.
     */
    public void playAsync(Path file) {
        playAsync(file, null);
    }

    /**
     * Plays an {@code .ogg} or {@code .wav} file asynchronously on a daemon thread,
     * reporting lifecycle transitions to {@code listener}.
     */
    public void playAsync(Path file, Consumer<PlaybackState> listener) {
        stop();

        if (file == null || !Files.isRegularFile(file)) {
            notifyListener(listener, new PlaybackState(PlaybackStatus.ERROR, file, "Audio file not found"));
            return;
        }

        final long myGen = generation.incrementAndGet();
        final Path target = file.toAbsolutePath().normalize();

        synchronized (lock) {
            stopRequested = false;
            playing = true;
            currentFile = target;

            Thread worker = new Thread(() -> runPlayback(target, myGen, listener), "VSModStudio-Audio-" + myGen);
            worker.setDaemon(true);
            activeThread = worker;
            worker.start();
        }
    }

    /**
     * Convenience overload accepting finish and error callbacks.
     */
    public void play(Path file, Runnable onFinished, Consumer<String> onError) {
        playAsync(file, state -> {
            if (state.status() == PlaybackStatus.FINISHED || state.status() == PlaybackStatus.STOPPED) {
                if (onFinished != null) {
                    onFinished.run();
                }
            } else if (state.status() == PlaybackStatus.ERROR) {
                if (onError != null) {
                    onError.accept(state.message() != null ? state.message() : "Playback error");
                }
            }
        });
    }

    /**
     * Immediately stops active playback, flushes and closes the audio line, and releases thread resources
     * without deadlocking if invoked from a playback callback thread.
     */
    public void stop() {
        Thread threadToJoin;
        SourceDataLine lineToClose;

        synchronized (lock) {
            generation.incrementAndGet();
            stopRequested = true;
            playing = false;
            currentFile = null;
            lineToClose = activeLine;
            activeLine = null;
            threadToJoin = activeThread;
            activeThread = null;
        }

        closeLineQuietly(lineToClose);

        if (threadToJoin != null) {
            threadToJoin.interrupt();
            if (threadToJoin != Thread.currentThread()) {
                try {
                    threadToJoin.join(350);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    public boolean isPlaying() {
        return playing;
    }

    public Path getCurrentFile() {
        return currentFile;
    }

    public float getVolume() {
        return volume;
    }

    /**
     * Sets playback volume in range {@code 0.0f .. 1.0f} and updates the active audio line if supported.
     */
    public void setVolume(float newVolume) {
        float clamped = Float.isFinite(newVolume) ? Math.max(0.0f, Math.min(1.0f, newVolume)) : 0.85f;
        this.volume = clamped;
        SourceDataLine line;
        synchronized (lock) {
            line = activeLine;
        }
        if (line != null && line.isOpen()) {
            applyVolume(line, clamped);
        }
    }

    /**
     * Safely checks whether the current host/JVM environment exposes a usable audio output line.
     */
    public static boolean isAudioOutputAvailable() {
        try {
            if (AudioSystem.getMixerInfo().length == 0) {
                return false;
            }
            AudioFormat probeFormat = new AudioFormat(44100f, 16, 2, true, false);
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, probeFormat);
            return AudioSystem.isLineSupported(info);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Decodes a small OGG file into an {@link OggData} buffer via {@link OggDecoder}.
     */
    public static OggData decodeOgg(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("OGG file does not exist: " + file);
        }
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            OggDecoder decoder = new OggDecoder();
            OggData data = decoder.getData(in);
            if (data == null || data.rate <= 0 || data.channels <= 0) {
                throw new IOException("Invalid OGG audio stream: " + file.getFileName());
            }
            return data;
        } catch (IOException ioe) {
            throw ioe;
        } catch (Throwable t) {
            throw new IOException("Failed to decode OGG: " + t.getMessage(), t);
        }
    }

    /**
     * Probes basic audio metadata (format, sample rate, channels, duration, file size, validity)
     * for {@code .ogg} or {@code .wav} without throwing unhandled exceptions on broken or missing files.
     */
    public static AudioInfo probeAudioInfo(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return new AudioInfo("UNKNOWN", 0, 0, 0.0, 0L, false, "File not found");
        }
        long size = 0L;
        try {
            size = Files.size(file);
        } catch (IOException ignored) {
        }
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".ogg")) {
            return probeOggInfo(file, size);
        } else if (name.endsWith(".wav")) {
            return probeWavInfo(file, size);
        }
        return new AudioInfo("UNSUPPORTED", 0, 0, 0.0, size, false, "Unsupported audio format: " + name);
    }

    private static AudioInfo probeOggInfo(Path file, long size) {
        if (size < 27) {
            return new AudioInfo("OGG", 0, 0, 0.0, size, false, "File too small to be a valid OGG stream");
        }
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file));
             OggInputStream ogg = new OggInputStream(raw)) {
            int rate = ogg.getRate();
            int channels = ogg.getChannels();
            if (rate <= 0 || channels <= 0 || channels > 8) {
                return new AudioInfo("OGG", rate, channels, 0.0, size, false, "Invalid OGG header parameters");
            }

            double duration = readOggDurationFromGranule(file, rate);
            if (duration <= 0.0 && size <= SMALL_OGG_PROBE_LIMIT_BYTES) {
                // Exact fallback for small files when granule position is unavailable
                byte[] buf = new byte[4096];
                long totalPcmBytes = 0;
                int n;
                while (!ogg.atEnd() && (n = ogg.read(buf, 0, buf.length)) > 0) {
                    totalPcmBytes += n;
                }
                if (totalPcmBytes > 0) {
                    duration = totalPcmBytes / (double) (rate * channels * 2L);
                }
            }
            return new AudioInfo("OGG", rate, channels, Math.max(0.0, duration), size, true, "");
        } catch (Throwable t) {
            String msg = t.getMessage();
            return new AudioInfo("OGG", 0, 0, 0.0, size, false,
                    msg != null && !msg.isBlank() ? msg : t.getClass().getSimpleName());
        }
    }

    private static AudioInfo probeWavInfo(Path file, long size) {
        try {
            AudioFileFormat aff = AudioSystem.getAudioFileFormat(file.toFile());
            AudioFormat fmt = aff.getFormat();
            int rate = Math.round(fmt.getSampleRate());
            int channels = fmt.getChannels();
            if (rate <= 0 || channels <= 0) {
                return new AudioInfo("WAV", rate, channels, 0.0, size, false, "Invalid WAV format header");
            }
            double duration = 0.0;
            int frameLen = aff.getFrameLength();
            float frameRate = fmt.getFrameRate();
            if (frameLen > 0 && frameRate > 0) {
                duration = frameLen / (double) frameRate;
            } else if (fmt.getFrameSize() > 0 && frameRate > 0 && size > 44) {
                duration = (size - 44) / (double) (fmt.getFrameSize() * frameRate);
            }
            return new AudioInfo("WAV", rate, channels, Math.max(0.0, duration), size, true, "");
        } catch (Throwable t) {
            String msg = t.getMessage();
            return new AudioInfo("WAV", 0, 0, 0.0, size, false,
                    msg != null && !msg.isBlank() ? msg : t.getClass().getSimpleName());
        }
    }

    /**
     * Reads the last valid OggS page granule position from the tail of an OGG file for O(1) duration calculation.
     */
    private static double readOggDurationFromGranule(Path file, int sampleRate) {
        if (sampleRate <= 0) {
            return 0.0;
        }
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long len = raf.length();
            if (len < 27) {
                return 0.0;
            }
            int window = (int) Math.min(len, 65536L);
            byte[] tail = new byte[window];
            raf.seek(len - window);
            raf.readFully(tail);

            for (int i = window - 14; i >= 0; i--) {
                if (tail[i] == 'O' && tail[i + 1] == 'g' && tail[i + 2] == 'g' && tail[i + 3] == 'S') {
                    long granule = 0L;
                    for (int b = 0; b < 8; b++) {
                        granule |= ((long) (tail[i + 6 + b] & 0xFF)) << (b * 8);
                    }
                    if (granule > 0L) {
                        return granule / (double) sampleRate;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0.0;
    }

    // ===== Internal Playback =====

    private void runPlayback(Path file, long myGen, Consumer<PlaybackState> listener) {
        String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean completedNormally = false;
        String errorMessage = null;

        try {
            if (lower.endsWith(".ogg")) {
                completedNormally = playOggStream(file, myGen, listener);
            } else if (lower.endsWith(".wav")) {
                completedNormally = playWavStream(file, myGen, listener);
            } else {
                errorMessage = "Unsupported audio extension: " + file.getFileName();
            }
        } catch (LineUnavailableException lue) {
            errorMessage = "Audio output device unavailable: " + lue.getMessage();
        } catch (Throwable t) {
            if (generation.get() == myGen && !stopRequested) {
                String msg = t.getMessage();
                errorMessage = (msg != null && !msg.isBlank()) ? msg : t.getClass().getSimpleName();
            }
        } finally {
            SourceDataLine lineToClose = null;
            boolean stillCurrent;
            synchronized (lock) {
                stillCurrent = (generation.get() == myGen);
                if (stillCurrent) {
                    lineToClose = activeLine;
                    activeLine = null;
                    activeThread = null;
                    playing = false;
                    currentFile = null;
                }
            }
            closeLineQuietly(lineToClose);

            if (stillCurrent) {
                if (errorMessage != null) {
                    notifyListener(listener, new PlaybackState(PlaybackStatus.ERROR, file, errorMessage));
                } else if (stopRequested || !completedNormally) {
                    notifyListener(listener, new PlaybackState(PlaybackStatus.STOPPED, file, ""));
                } else {
                    notifyListener(listener, new PlaybackState(PlaybackStatus.FINISHED, file, ""));
                }
            }
        }
    }

    private boolean playOggStream(Path file, long myGen, Consumer<PlaybackState> listener) throws Exception {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file));
             OggInputStream ogg = new OggInputStream(raw)) {

            int sampleRate = ogg.getRate();
            int channels = ogg.getChannels();
            if (sampleRate <= 0 || channels <= 0 || channels > 8) {
                throw new IOException("Invalid OGG audio stream (rate=" + sampleRate + ", channels=" + channels + ")");
            }

            boolean bigEndian = ByteOrder.nativeOrder().equals(ByteOrder.BIG_ENDIAN);
            int frameSize = channels * 2; // 16-bit signed PCM
            AudioFormat pcmFormat = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    (float) sampleRate,
                    16,
                    channels,
                    frameSize,
                    (float) sampleRate,
                    bigEndian
            );

            SourceDataLine line = openLineForGeneration(pcmFormat, myGen);
            if (line == null) {
                return false;
            }

            notifyListener(listener, new PlaybackState(PlaybackStatus.PLAYING, file, ""));
            line.start();

            byte[] readBuf = new byte[STREAM_CHUNK_BYTES];
            byte[] writeBuf = new byte[STREAM_CHUNK_BYTES + frameSize];
            int remLen = 0;
            int consecutiveZeroReads = 0;

            while (!shouldStop(myGen) && !ogg.atEnd()) {
                int read = ogg.read(readBuf, 0, readBuf.length);
                if (read < 0) {
                    break;
                }
                if (read == 0) {
                    if (ogg.atEnd() || ++consecutiveZeroReads >= 8) {
                        break;
                    }
                    Thread.yield();
                    continue;
                }
                consecutiveZeroReads = 0;
                System.arraycopy(readBuf, 0, writeBuf, remLen, read);
                int total = remLen + read;
                int aligned = total - (total % frameSize);
                if (aligned > 0) {
                    if (shouldStop(myGen)) {
                        return false;
                    }
                    line.write(writeBuf, 0, aligned);
                }
                remLen = total - aligned;
                if (remLen > 0) {
                    System.arraycopy(writeBuf, aligned, writeBuf, 0, remLen);
                }
            }

            if (!shouldStop(myGen)) {
                line.drain();
                return true;
            }
            return false;
        }
    }

    private boolean playWavStream(Path file, long myGen, Consumer<PlaybackState> listener) throws Exception {
        try (InputStream fileIn = new BufferedInputStream(Files.newInputStream(file));
             AudioInputStream rawAudio = AudioSystem.getAudioInputStream(fileIn)) {

            AudioFormat baseFormat = rawAudio.getFormat();
            AudioInputStream playStream = rawAudio;
            AudioFormat targetFormat = baseFormat;

            boolean needsConversion = baseFormat.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                    || baseFormat.getSampleSizeInBits() != 16;

            if (needsConversion && baseFormat.getSampleRate() > 0 && baseFormat.getChannels() > 0) {
                AudioFormat pcm16 = new AudioFormat(
                        AudioFormat.Encoding.PCM_SIGNED,
                        baseFormat.getSampleRate(),
                        16,
                        baseFormat.getChannels(),
                        baseFormat.getChannels() * 2,
                        baseFormat.getSampleRate(),
                        false
                );
                if (AudioSystem.isConversionSupported(pcm16, baseFormat)) {
                    playStream = AudioSystem.getAudioInputStream(pcm16, rawAudio);
                    targetFormat = pcm16;
                }
            }

            try (AudioInputStream streamToRead = playStream) {
                int frameSize = targetFormat.getFrameSize();
                if (frameSize <= 0) {
                    frameSize = Math.max(1, targetFormat.getChannels() * Math.max(1, targetFormat.getSampleSizeInBits() / 8));
                }

                SourceDataLine line = openLineForGeneration(targetFormat, myGen);
                if (line == null) {
                    return false;
                }

                notifyListener(listener, new PlaybackState(PlaybackStatus.PLAYING, file, ""));
                line.start();

                byte[] readBuf = new byte[STREAM_CHUNK_BYTES];
                byte[] writeBuf = new byte[STREAM_CHUNK_BYTES + frameSize];
                int remLen = 0;

                int read;
                while (!shouldStop(myGen) && (read = streamToRead.read(readBuf, 0, readBuf.length)) != -1) {
                    if (read == 0) {
                        continue;
                    }
                    System.arraycopy(readBuf, 0, writeBuf, remLen, read);
                    int total = remLen + read;
                    int aligned = total - (total % frameSize);
                    if (aligned > 0) {
                        if (shouldStop(myGen)) {
                            return false;
                        }
                        line.write(writeBuf, 0, aligned);
                    }
                    remLen = total - aligned;
                    if (remLen > 0) {
                        System.arraycopy(writeBuf, aligned, writeBuf, 0, remLen);
                    }
                }

                if (!shouldStop(myGen)) {
                    line.drain();
                    return true;
                }
                return false;
            }
        }
    }

    private SourceDataLine openLineForGeneration(AudioFormat format, long myGen) throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("Audio format not supported by system mixer: " + format);
        }
        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
        line.open(format);
        applyVolume(line, volume);

        synchronized (lock) {
            if (generation.get() != myGen || stopRequested) {
                closeLineQuietly(line);
                return null;
            }
            activeLine = line;
        }
        return line;
    }

    private boolean shouldStop(long myGen) {
        return stopRequested || generation.get() != myGen || Thread.currentThread().isInterrupted();
    }

    private static void applyVolume(SourceDataLine line, float vol) {
        if (line == null || !line.isOpen()) {
            return;
        }
        try {
            if (line.isControlSupported(BooleanControl.Type.MUTE)) {
                BooleanControl mute = (BooleanControl) line.getControl(BooleanControl.Type.MUTE);
                mute.setValue(vol <= 0.0001f);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
                float dB;
                if (vol <= 0.0001f) {
                    dB = gain.getMinimum();
                } else {
                    dB = (float) (20.0 * Math.log10(vol));
                    dB = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB));
                }
                gain.setValue(dB);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void closeLineQuietly(SourceDataLine line) {
        if (line == null) {
            return;
        }
        try {
            line.stop();
        } catch (Throwable ignored) {
        }
        try {
            line.flush();
        } catch (Throwable ignored) {
        }
        try {
            line.close();
        } catch (Throwable ignored) {
        }
    }

    private static void notifyListener(Consumer<PlaybackState> listener, PlaybackState state) {
        if (listener == null || state == null) {
            return;
        }
        try {
            listener.accept(state);
        } catch (Throwable ignored) {
        }
    }

    // ===== Formatting Helpers =====

    public static String formatDuration(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0.0) {
            return "0:00";
        }
        if (seconds < 10.0) {
            return String.format(Locale.ROOT, "0:0%.1f", seconds);
        }
        int totalSec = (int) Math.round(seconds);
        int mins = totalSec / 60;
        int secs = totalSec % 60;
        return String.format(Locale.ROOT, "%d:%02d", mins, secs);
    }

    public static String formatFileSize(long bytes) {
        if (bytes < 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.ROOT, "%.2f MB", mb);
    }
}
