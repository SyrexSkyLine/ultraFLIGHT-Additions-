package dev.uf.plus;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import javax.sound.sampled.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.PointerBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Music player engine. Tracks come from two places:
 *  1. the jar:   assets/ufplus/music/<id>.ogg   (the three built-in test tracks, see DEFAULTS; missing files are simply skipped)
 *  2. the folder .minecraft/config/ufplus/music/ (anything the player drops / adds there: .ogg or .wav)
 * Playback runs on its own daemon thread (Java Sound), so it never touches Minecraft's OpenAL context or the render thread.
 */
final class Music {
    record Track(String id, String name, Path path, ResourceLocation res) { }

    /** Known tracks (display names, same as the file names without .ogg). The id of a file is its name lower-cased with every run of
     *  characters other than a-z / 0-9 turned into "_" (e.g. "A.e.r.o. - Kepler-186F.ogg" -> "a_e_r_o_kepler_186f"). Resource paths in
     *  the jar must look like that; files in config/ufplus/music may keep their original names, they are matched through the same id. */
    static final String[] KNOWN = {
        "A.e.r.o. - Flying Through The Universe",
        "A.e.r.o. - Kepler-186F",
        "A.e.r.o. - Little Space Travel",
        "A.e.r.o. - Orion",
        "A.e.r.o. - Sirius",
        "A.e.r.o. - Solar Protuberance",
        "A.e.r.o. - The Sloan Great Wall",
        "Adrian Chifu - Eternal Traveler",
        "Akira - Placidspeak",
        "Akira - The Blithering Heights (fm mix)",
        "Alfred Potter - Spacey G Lydian",
        "Art Project & A.e.r.o. - A Walk In The Woods",
        "Ashterra - Asleep Civilization (SE Edition)",
        "Ashterra - The Moon",
        "Ashterra - Worlds Inside the Worlds (SE Edition)",
        "AstroPilot - A Drowning (SE Edit)",
        "AstroPilot - Betelgeuse",
        "AstroPilot - Earth's Moon (Extended Version)",
        "AstroPilot - Gravity Free",
        "AstroPilot - Hidden Planet",
        "AstroPilot - In The Middle (Album Edit)",
        "AstroPilot - Languor 2.0",
        "AstroPilot - Night Meeting (Verges Of Time)",
        "AstroPilot - Sanctum",
        "Banana Lover - Answer No 3",
        "enzo2090 - Frozen Worlds",
        "enzo2090 - Infinite Discoveries",
        "enzo2090 - Planet Walk",
        "Goodstreet - A peaceful Place",
        "Goodstreet - Eternal Moment",
        "Greg Zemskov - Saturn",
        "Inferno - Blips",
        "Lokijar - another phase of sleep",
        "Lokijar - Back to the Home Atmosphere",
        "Lokijar - Barlow 1",
        "Lokijar - Barlow 4",
        "Lokijar - Barlow 5",
        "Lokijar - Black Hole",
        "Lokijar - Drops on Europa",
        "Lokijar - Fase 1",
        "Lokijar - Fase 2",
        "Lokijar - Fase 3",
        "Lokijar - NGC 501",
        "Lokijar - Nks",
        "Lokijar - No Gravity",
        "Lokijar - Omega",
        "Lokijar - orange fly",
        "Lokijar - Orf 6",
        "Lokijar - Quasar Medusa",
        "Lokijar - reloadZ",
        "Lokijar - SE Subtitle",
        "Lokijar - Silence In The Solar System",
        "Lombus - Amino",
        "Lombus - Cosmic Soup",
        "Lombus - Doppler Shores",
        "Lombus - Hydrogen Sonata",
        "Max Gueli - Halley's Journey",
        "Pleiadian - Interstellar",
        "Rhythm of Mankind & Nature - Two Invisible Worlds",
        "Slambeatz - Waterplanet",
        "Triacid - Pale Blue Dot",
        "Ujo - Comet",
        "Vortex Mechanics - Plutonia (SE Edition)"};
    static final Map<String, String> NAMES = new HashMap<>();
    static { for (String n : KNOWN) NAMES.put(id(n), n); }

    static String id(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", ""); }

    static final MusicWindow win = new MusicWindow();

    static volatile List<Track> tracks = List.of();
    static volatile int cur = -1, sel = -1;
    static volatile boolean playing, paused;
    static volatile long curPos, len;           // frames
    static volatile int rate = 44100;
    static volatile String msg = "";
    static volatile long msgT;

    private static volatile int gen;
    private static volatile long seekReq = -1;

    static void say(String m) { msg = m; msgT = System.currentTimeMillis(); }

    static Path dir() {
        Path d = FMLPaths.CONFIGDIR.get().resolve("ufplus").resolve("music");
        try { Files.createDirectories(d); } catch (IOException ignored) { }
        return d;
    }

    // ---------------------------------------------------------------- track list
    static synchronized void scan() {
        String keepCur = cur >= 0 && cur < tracks.size() ? tracks.get(cur).id() : null;
        String keepSel = sel >= 0 && sel < tracks.size() ? tracks.get(sel).id() : null;
        Map<String, Track> m = new HashMap<>();
        var rm = Minecraft.getInstance().getResourceManager();
        // 1) every assets/ufplus/music/*.ogg inside the jar
        for (var e : rm.listResources("music", rl -> rl.getNamespace().equals("ufplus") && rl.getPath().endsWith(".ogg")).keySet()) {
            String base = e.getPath().substring(e.getPath().lastIndexOf('/') + 1, e.getPath().length() - 4);
            String id = id(base);
            m.put(id, new Track(id, NAMES.getOrDefault(id, base), null, e));
        }
        // 2) every .ogg / .wav in config/ufplus/music (overrides the jar entry with the same id)
        try (var s = Files.list(dir())) {
            s.forEach(p -> {
                String fn = p.getFileName().toString(), low = fn.toLowerCase(Locale.ROOT);
                if (!low.endsWith(".ogg") && !low.endsWith(".wav")) return;
                String base = fn.substring(0, fn.lastIndexOf('.')), id = id(base);
                m.put(id, new Track(id, NAMES.getOrDefault(id, base), p, null));
            });
        } catch (IOException ignored) { }
        List<Track> l = new ArrayList<>(m.values());
        l.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        tracks = l;
        cur = idOf(keepCur); sel = idOf(keepSel);
        if (cur < 0 && playing) { stop(); }
    }

    private static int idOf(String id) {
        if (id == null) return -1;
        for (int i = 0; i < tracks.size(); i++) if (tracks.get(i).id().equals(id)) return i;
        return -1;
    }

    /** Copies .ogg / .wav files into the music folder and rescans. */
    static void addFiles(List<Path> files) {
        int ok = 0; boolean mp3 = false, bad = false;
        for (Path p : files) {
            String fn = p.getFileName().toString(), low = fn.toLowerCase(Locale.ROOT);
            if (low.endsWith(".ogg") || low.endsWith(".wav")) {
                try { Files.copy(p, dir().resolve(fn), StandardCopyOption.REPLACE_EXISTING); ok++; } catch (IOException e) { bad = true; }
            } else if (low.endsWith(".mp3")) mp3 = true;
        }
        scan();
        if (mp3 && ok == 0) say(SeGui.S("music.mp3", "MP3 is not supported: convert the file to .ogg").getString());
        else if (bad) say(SeGui.S("music.copyfail", "Could not copy the file").getString());
        else say(String.format(SeGui.S("music.added", "Added %s track(s)").getString(), ok));
    }

    /** Native file dialog on its own thread (it blocks until the dialog is closed). */
    static void browse() {
        Thread t = new Thread(() -> {
            try (MemoryStack st = MemoryStack.stackPush()) {
                PointerBuffer f = st.mallocPointer(3);
                f.put(st.UTF8("*.ogg")).put(st.UTF8("*.wav")).put(st.UTF8("*.mp3")).flip();
                String r = TinyFileDialogs.tinyfd_openFileDialog("Add track", "", f, "Audio (ogg, wav)", true);
                if (r == null) return;
                List<Path> l = new ArrayList<>();
                for (String s : r.split("\\|")) if (!s.isBlank()) l.add(Path.of(s));
                addFiles(l);
            } catch (Throwable e) { say("File dialog failed: " + e); }
        }, "ufplus-browse");
        t.setDaemon(true);
        t.start();
    }

    static void openFolder() { try { Util.getPlatform().openFile(dir().toFile()); } catch (Throwable e) { say(String.valueOf(e)); } }

    // ---------------------------------------------------------------- location events
    // New system / galaxy / another planet -> a random track. The "place" is the NEAREST sky body (planet, moon or star) as the sky
    // renderer reports it every frame; entering another system or galaxy changes the nearest body too.
    private static String locId, candId;
    private static long candSince, lastSwitch;
    private static final double SWITCH_RATIO = 0.7;                 // the new body must be clearly closer than the old one (no flicker between two equal planets)
    private static final long STABLE_MS = 2500, COOLDOWN_MS = 20_000;

    static void locationTick(Collection<ShadowData.Sky> bodies, long frame) {
        if (!UfPlus.musicEvents) { locId = candId = null; return; }
        ShadowData.Sky near = null, old = null;
        for (ShadowData.Sky s : bodies) {
            if (s.frame() != frame) continue;
            if (near == null || s.dist() < near.dist()) near = s;
            if (s.id().equals(locId)) old = s;
        }
        if (near == null) return;
        long now = System.currentTimeMillis();
        if (locId == null) { locId = near.id(); return; }           // first sight: remember it, no music jump on world join
        boolean clearlyCloser = old == null || near.dist() < old.dist() * SWITCH_RATIO;
        if (near.id().equals(locId) || !clearlyCloser) { candId = null; return; }
        if (!near.id().equals(candId)) { candId = near.id(); candSince = now; return; }
        if (now - candSince < STABLE_MS || now - lastSwitch < COOLDOWN_MS) return;
        locId = candId; candId = null; lastSwitch = now;
        Minecraft.getInstance().execute(Music::randomTrack);
    }

    /** A random track different from the current one; does nothing when there are no tracks. */
    static void randomTrack() {
        if (tracks.isEmpty()) scan();
        int n = tracks.size();
        if (n == 0) return;
        int i = ThreadLocalRandom.current().nextInt(n);
        if (n > 1 && i == cur) i = (i + 1) % n;
        play(i, true);                                    // crossfade
    }

    // ---------------------------------------------------------------- transport
    /** Fade time of a location-event transition: the old track fades out while the new one fades in. */
    static final double FADE_S = 3.0;
    /** Per-playback state: fade is 0..1 and is multiplied into the volume. */
    private static final class Run { volatile boolean fadeOut; volatile float fade = 1f; }
    private static Run curRun;

    static void play(int i) { play(i, false); }

    static synchronized void play(int i, boolean xfade) {
        if (i < 0 || i >= tracks.size()) return;
        Run old = curRun;
        boolean cross = xfade && playing && !paused && old != null;
        if (cross) old.fadeOut = true;                       // the old thread keeps running until it has faded out
        final Run r = new Run();
        r.fade = cross ? 0f : 1f;
        curRun = r;
        final int g = ++gen;
        cur = sel = i; paused = false; playing = true; curPos = 0; len = 0; seekReq = -1;
        final Track t = tracks.get(i);
        Thread th = new Thread(() -> run(t, g, r), "ufplus-music");
        th.setDaemon(true);
        th.start();
    }

    static synchronized void stop() { gen++; curRun = null; playing = false; paused = false; curPos = 0; }

    static void togglePause() {
        if (!playing) play(sel >= 0 ? sel : 0); else paused = !paused;
    }

    static void next() {
        int n = tracks.size();
        if (n == 0) return;
        int i = UfPlus.musicShuffle && n > 1 ? ThreadLocalRandom.current().nextInt(n - 1) : cur + 1;
        if (UfPlus.musicShuffle && n > 1 && cur >= 0 && i >= cur) i++;     // never the same track twice in a row
        play(((i % n) + n) % n);
    }

    static void prev() {
        int n = tracks.size();
        if (n == 0) return;
        if (playing && rate > 0 && curPos > 3L * rate) { seekFrac(0); return; }
        play(((cur - 1) % n + n) % n);
    }

    static void seekFrac(double f) { if (playing && len > 0) seekReq = (long) (Math.max(0, Math.min(0.999, f)) * len); }

    private static void ended(int g) {
        synchronized (Music.class) {
            if (g != gen) return;
            if (UfPlus.musicRepeat && cur >= 0) play(cur); else next();
        }
    }

    // ---------------------------------------------------------------- playback thread
    private static void run(Track t, int g, Run r) {
        Dec d = null;
        SourceDataLine line = null;
        try {
            byte[] data;
            if (t.path() != null) data = Files.readAllBytes(t.path());
            else try (InputStream in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(t.res()).open()) { data = in.readAllBytes(); }
            boolean wav = t.path() != null && t.path().getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav");
            d = wav ? new Wav(data) : new Ogg(data);
            int ch = d.channels();
            rate = d.rate(); len = d.length();
            AudioFormat f = new AudioFormat(rate, 16, ch, true, false);
            line = AudioSystem.getSourceDataLine(f);
            line.open(f, Math.max(8192, rate * ch * 2 / 4));      // ~0.25 s of latency (also the volume reaction time)
            line.start();
            short[] sb = new short[2048 * ch];
            byte[] bb = new byte[sb.length * 2];
            long base = 0, lineAtBase = line.getLongFramePosition();
            while (g == gen || (r.fadeOut && r.fade > 0f)) {
                boolean mine = g == gen;
                long sr = mine ? seekReq : -1;
                if (sr >= 0) {
                    seekReq = -1;
                    d.seek(sr);
                    line.flush();
                    base = sr; lineAtBase = line.getLongFramePosition();
                }
                if (paused) {
                    if (!mine) break;                                    // a fading-out track is simply cut when the player is paused
                    if (line.isRunning()) line.stop();
                    curPos = base + line.getLongFramePosition() - lineAtBase;
                    Thread.sleep(30);
                    continue;
                }
                if (!line.isRunning()) line.start();
                int n = d.read(sb);
                if (n <= 0) break;
                float step = (float) (n / (rate * FADE_S));
                if (r.fadeOut) r.fade = Math.max(0f, r.fade - step); else if (r.fade < 1f) r.fade = Math.min(1f, r.fade + step);
                float vol = Math.max(0, Math.min(100, UfPlus.musicVol)) / 100f, f2 = r.fade * r.fade * (3f - 2f * r.fade), gain = vol * vol * f2;   // smoothstep fade
                for (int i = 0, m = n * ch; i < m; i++) {
                    int v = Math.max(-32768, Math.min(32767, (int) (sb[i] * gain)));
                    bb[2 * i] = (byte) v; bb[2 * i + 1] = (byte) (v >> 8);
                }
                line.write(bb, 0, n * ch * 2);
                if (mine) curPos = base + line.getLongFramePosition() - lineAtBase;
            }
            if (g == gen) {
                Thread.sleep(300);              // let the buffered tail play out
                ended(g);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable e) {
            if (g == gen) { playing = false; say(String.format(SeGui.S("music.failed", "Cannot play: %s").getString(), e.getMessage() != null ? e.getMessage() : e.toString())); }
            System.err.println("[ufplus] music: " + e);
        } finally {
            if (line != null) { try { line.stop(); line.close(); } catch (Throwable ignored) { } }
            if (d != null) d.close();
        }
    }

    // ---------------------------------------------------------------- decoders
    interface Dec {
        int channels();
        int rate();
        long length();                 // frames, 0 = unknown
        int read(short[] out);         // fills up to out.length / channels frames, returns frames read, 0 = end
        void seek(long frame) throws IOException;
        void close();
    }

    /** OGG Vorbis through the stb_vorbis that ships with LWJGL (the whole file sits in native memory while it plays). */
    static final class Ogg implements Dec {
        private final ByteBuffer mem;
        private final long h;
        private final int ch, rate;
        private final long len;
        private final ShortBuffer sb;

        Ogg(byte[] data) throws IOException {
            mem = MemoryUtil.memAlloc(data.length);
            mem.put(data).flip();
            try (MemoryStack st = MemoryStack.stackPush()) {
                IntBuffer err = st.mallocInt(1);
                h = STBVorbis.stb_vorbis_open_memory(mem, err, null);
                if (h == 0L) { MemoryUtil.memFree(mem); throw new IOException("not a valid .ogg (stb error " + err.get(0) + ")"); }
                STBVorbisInfo info = STBVorbisInfo.malloc(st);
                STBVorbis.stb_vorbis_get_info(h, info);
                ch = Math.min(2, info.channels());
                rate = info.sample_rate();
            }
            len = STBVorbis.stb_vorbis_stream_length_in_samples(h);
            sb = MemoryUtil.memAllocShort(2048 * ch);
        }

        public int channels() { return ch; }
        public int rate() { return rate; }
        public long length() { return len; }
        public int read(short[] out) {
            sb.clear();
            int n = STBVorbis.stb_vorbis_get_samples_short_interleaved(h, ch, sb);
            for (int i = 0, m = n * ch; i < m; i++) out[i] = sb.get(i);
            return n;
        }
        public void seek(long frame) { STBVorbis.stb_vorbis_seek(h, (int) frame); }
        public void close() { STBVorbis.stb_vorbis_close(h); MemoryUtil.memFree(sb); MemoryUtil.memFree(mem); }
    }

    /** PCM .wav through javax.sound (converted to 16-bit little endian). */
    static final class Wav implements Dec {
        private final byte[] data;
        private final AudioFormat target;
        private final long len;
        private AudioInputStream ais;

        Wav(byte[] data) throws Exception {
            this.data = data;
            AudioInputStream src = AudioSystem.getAudioInputStream(new ByteArrayInputStream(data));
            AudioFormat f = src.getFormat();
            target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16, f.getChannels(), f.getChannels() * 2, f.getSampleRate(), false);
            len = Math.max(0, src.getFrameLength());
            ais = AudioSystem.getAudioInputStream(target, src);
        }

        public int channels() { return target.getChannels(); }
        public int rate() { return (int) target.getSampleRate(); }
        public long length() { return len; }
        public int read(short[] out) {
            int ch = target.getChannels();
            byte[] b = new byte[out.length * 2];
            try {
                int got = 0, n;
                while (got < b.length && (n = ais.read(b, got, b.length - got)) > 0) got += n;
                int frames = got / (2 * ch);
                for (int i = 0, m = frames * ch; i < m; i++) out[i] = (short) ((b[2 * i] & 255) | (b[2 * i + 1] << 8));
                return frames;
            } catch (IOException e) { return 0; }
        }
        public void seek(long frame) throws IOException {
            try {
                ais.close();
                ais = AudioSystem.getAudioInputStream(target, AudioSystem.getAudioInputStream(new ByteArrayInputStream(data)));
            } catch (UnsupportedAudioFileException e) { throw new IOException(e); }
            long skip = frame * target.getFrameSize();
            while (skip > 0) { long s = ais.skip(skip); if (s <= 0) break; skip -= s; }
        }
        public void close() { try { ais.close(); } catch (IOException ignored) { } }
    }
}
