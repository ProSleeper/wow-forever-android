package com.winlator.alsaserver;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import timber.log.Timber;

/**
 * Hands the game's sound to MotionTap (a separate helper app on the same phone) before Android's
 * volume is applied, so it can listen for the fishing bobber's splash even with the phone muted.
 *
 * The game sound is copied in {@link ALSAClient#writeDataToTrack} - the PCM the game renders, before
 * {@code AudioTrack.setVolume} and before the media volume - mixed down to mono 16-bit and served on
 * {@code 127.0.0.1:}{@link #PORT}. Nothing is copied while no client is connected.
 *
 * Wire format, all big-endian: repeated packets of
 * {@code int MAGIC ('MTA1'), int sampleRate, int frames, short[frames] mono samples}.
 *
 * The same mono sound also goes to {@link BuffSignalDetector} while a {@link BuffListener} is set ("Buff
 * auto-quit"), whether or not MotionTap is connected. The detector runs on its own thread.
 */
public final class GameAudioTap {
    public static final int PORT = 47621;
    public static final int MAGIC = 0x4D544131; // "MTA1"
    private static final int QUEUE = 64;

    private static final CopyOnWriteArrayList<Socket> clients = new CopyOnWriteArrayList<>();
    private static final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(QUEUE);
    private static volatile boolean started = false;
    private static volatile ServerSocket server;

    /** Told once when the BuffQuit add-on's quit signal is heard. Called on the detector thread. */
    public interface BuffListener {
        void onBuffSignal();
    }

    private static final class Chunk {
        final int sampleRate;
        final float[] mono;
        final int generation;

        Chunk(int sampleRate, float[] mono, int generation) {
            this.sampleRate = sampleRate;
            this.mono = mono;
            this.generation = generation;
        }
    }

    private static final ArrayBlockingQueue<Chunk> detectQueue = new ArrayBlockingQueue<>(QUEUE);
    private static volatile BuffListener buffListener;
    private static volatile int buffGeneration = 0;
    private static boolean detectStarted = false;

    private GameAudioTap() {}

    /** Starts listening once per process; later calls do nothing. */
    public static synchronized void start() {
        if (started) return;
        started = true;
        Thread accept = new Thread(GameAudioTap::acceptLoop, "game-audio-tap-accept");
        accept.setDaemon(true);
        accept.start();
        Thread send = new Thread(GameAudioTap::sendLoop, "game-audio-tap-send");
        send.setDaemon(true);
        send.start();
    }

    /**
     * Starts (or with null, stops) listening for the BuffQuit signal. Each call starts from a fresh detector, and
     * the listener is told at most once.
     */
    public static synchronized void setBuffListener(BuffListener listener) {
        buffGeneration++;
        buffListener = listener;
        detectQueue.clear();
        if (listener != null && !detectStarted) {
            detectStarted = true;
            Thread detect = new Thread(GameAudioTap::detectLoop, "game-audio-buff-signal");
            detect.setDaemon(true);
            detect.start();
        }
    }

    private static void detectLoop() {
        BuffSignalDetector detector = null;
        int generation = -1;
        int heard = 0;
        while (true) {
            Chunk chunk;
            try {
                chunk = detectQueue.poll(1, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (chunk == null) continue;
            BuffListener listener = buffListener;
            if (listener == null || chunk.generation != buffGeneration) continue;
            if (detector == null || generation != chunk.generation || detector.rate != chunk.sampleRate) {
                detector = new BuffSignalDetector(chunk.sampleRate);
                generation = chunk.generation;
                heard = 0;
            }
            boolean fire = detector.feed(chunk.mono);
            if (detector.signals() != heard) {
                heard = detector.signals();
                Timber.tag("GameAudioTap").i("BuffQuit signal heard (%d) at %.2f s", heard, detector.seconds());
            }
            if (!fire) continue;
            synchronized (GameAudioTap.class) {
                // Only the listener that was armed for this sound, and only once.
                if (buffListener != listener || buffGeneration != generation) continue;
                buffListener = null;
                buffGeneration++;
            }
            detector = null;
            Timber.tag("GameAudioTap").i("BuffQuit signal confirmed, telling the listener");
            try {
                listener.onBuffSignal();
            } catch (RuntimeException e) {
                Timber.tag("GameAudioTap").e(e, "Buff signal listener failed");
            }
        }
    }

    public static boolean hasClients() {
        return !clients.isEmpty();
    }

    private static void acceptLoop() {
        while (true) {
            try (ServerSocket s = new ServerSocket(PORT, 2, InetAddress.getByName("127.0.0.1"))) {
                server = s;
                Timber.tag("GameAudioTap").i("Listening on 127.0.0.1:%d", PORT);
                while (true) {
                    Socket c = s.accept();
                    c.setTcpNoDelay(true);
                    clients.add(c);
                    Timber.tag("GameAudioTap").i("Client connected (%d)", clients.size());
                }
            } catch (IOException e) {
                Timber.tag("GameAudioTap").w(e, "Audio tap server stopped, retrying");
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private static void sendLoop() {
        while (true) {
            byte[] packet;
            try {
                packet = queue.poll(1, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (packet == null) continue;
            for (Socket c : clients) {
                try {
                    OutputStream out = c.getOutputStream();
                    out.write(packet);
                    out.flush();
                } catch (IOException e) {
                    clients.remove(c);
                    try {
                        c.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    /**
     * Copies one buffer of game PCM (bytes {@code 0..limit} of {@code data}, interleaved frames). Never blocks the
     * audio thread: when the sender falls behind, the packet is dropped.
     */
    public static void offer(ByteBuffer data, ALSAClient.DataType type, int channels, int sampleRate) {
        boolean tap = !clients.isEmpty();
        BuffListener listener = buffListener;
        if ((!tap && listener == null) || sampleRate <= 0 || channels <= 0) return;
        float[] mono = mixMono(data, type, channels);
        if (mono == null) return;
        if (tap) queue.offer(packet(mono, sampleRate));
        if (listener != null) detectQueue.offer(new Chunk(sampleRate, mono, buffGeneration));
    }

    /** Mixes {@code data} down to a mono 16-bit packet. Reads by absolute index, so the buffer's position is untouched. */
    static byte[] encode(ByteBuffer data, ALSAClient.DataType type, int channels, int sampleRate) {
        float[] mono = mixMono(data, type, channels);
        return mono == null ? null : packet(mono, sampleRate);
    }

    private static byte[] packet(float[] mono, int sampleRate) {
        ByteBuffer out = ByteBuffer.allocate(12 + mono.length * 2).order(ByteOrder.BIG_ENDIAN);
        out.putInt(MAGIC).putInt(sampleRate).putInt(mono.length);
        for (float v : mono) out.putShort((short) Math.round(v * 32767f));
        return out.array();
    }

    /** Mixes {@code data} down to mono samples clipped to -1..1, or null when it holds no whole frame. */
    static float[] mixMono(ByteBuffer data, ALSAClient.DataType type, int channels) {
        int frameBytes = type.byteCount * channels;
        int frames = data.limit() / frameBytes;
        if (frames <= 0) return null;
        ByteBuffer src = data.duplicate();
        src.order(type == ALSAClient.DataType.S16BE || type == ALSAClient.DataType.FLOATBE ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        float[] mono = new float[frames];
        for (int f = 0; f < frames; f++) {
            float sum = 0f;
            int base = f * frameBytes;
            for (int ch = 0; ch < channels; ch++) {
                int i = base + ch * type.byteCount;
                switch (type) {
                    case U8:
                        sum += ((src.get(i) & 0xFF) - 128) / 128f;
                        break;
                    case S16LE:
                    case S16BE:
                        sum += src.getShort(i) / 32768f;
                        break;
                    default:
                        sum += src.getFloat(i);
                        break;
                }
            }
            float v = sum / channels;
            if (v > 1f) v = 1f;
            else if (v < -1f) v = -1f;
            mono[f] = v;
        }
        return mono;
    }
}
