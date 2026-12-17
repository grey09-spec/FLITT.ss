import javafx.scene.text.*;
import java.io.*;

public class Models {

    public static class Track {
        public String id, title, artist, genre, artA, artB, melody, bass, coverPath;
        public int durationSec, bpm, program;
        public File audioFile;
        public boolean isCustom;

        public Track(String id, String title, String artist, String genre, int durationSec,
                     String artA, String artB, int bpm, int program, String melody, String bass, String baseName) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            this.genre = genre;
            this.durationSec = durationSec;
            this.artA = artA;
            this.artB = artB;
            this.bpm = bpm;
            this.program = program;
            this.melody = melody;
            this.bass = bass;
            if (baseName != null) {
                for (String ext : new String[]{".wav", ".mid", ".midi"}) {
                    File f = new File("music", baseName + ext);
                    if (f.exists()) { this.audioFile = f; break; }
                }
            }
        }

        public String formattedDuration() {
            return String.format("%d:%02d", durationSec / 60, durationSec % 60);
        }
    }

    public static class Album {
        public String title, artist, genre, year, artA, artB, coverPath;
        public Track[] tracks;

        public Album(String title, String artist, String genre, String year, String artA, String artB, Track... tracks) {
            this.title = title;
            this.artist = artist;
            this.genre = genre;
            this.year = year;
            this.artA = artA;
            this.artB = artB;
            this.tracks = tracks;
        }

        public String totalDuration() {
            int sum = 0;
            for (Track t : tracks) sum += t.durationSec;
            return String.format("%d:%02d", sum / 60, sum % 60);
        }
    }

    public static class Playlist {
        public String name;
        public DS.DynamicTrackArray tracks = new DS.DynamicTrackArray(4);

        public Playlist(String name) {
            this.name = name;
        }

        public String countLabel() {
            int n = tracks.size();
            return n == 1 ? "1 track" : n + " tracks";
        }
    }

    public static class Theme {
        public String name, sub, deep, canvas, surface, elevated, accent, text, muted, btnText;
        public int cost;
        public boolean unlocked;

        public Theme(String name, String sub, String deep, String canvas, String surface, String elevated,
                     String accent, String text, String muted, String btnText, int cost, boolean unlocked) {
            this.name = name; this.sub = sub; this.deep = deep; this.canvas = canvas;
            this.surface = surface; this.elevated = elevated; this.accent = accent;
            this.text = text; this.muted = muted; this.btnText = btnText;
            this.cost = cost; this.unlocked = unlocked;
        }
    }

    public static class Fonts {
        public static String SANS = "Segoe UI", DISPLAY = "Bahnschrift", SERIF = "Georgia", MONO = "Consolas";

        public static void init() {
            File dir = new File("fonts");
            if (dir.isDirectory()) {
                File[] files = dir.listFiles((d, n) -> n.endsWith(".ttf") || n.endsWith(".otf"));
                if (files != null) for (File f : files) {
                    try (FileInputStream in = new FileInputStream(f)) {
                        Font ld = Font.loadFont(in, 16);
                        if (ld != null) {
                            String lo = f.getName().toLowerCase();
                            if (lo.contains("syne") || lo.contains("space") || lo.contains("outfit")) DISPLAY = ld.getFamily();
                            else if (lo.contains("serif") || lo.contains("playfair") || lo.contains("instrument")) SERIF = ld.getFamily();
                            else if (lo.contains("mono") || lo.contains("code")) MONO = ld.getFamily();
                            else SANS = ld.getFamily();
                        }
                    } catch (Exception ignored) { }
                }
            }
            String all = String.join(",", Font.getFamilies());
            if (SANS.equals("Segoe UI") && all.contains("Segoe UI Variable")) SANS = "Segoe UI Variable Text";
            if (DISPLAY.equals("Bahnschrift") && all.contains("Segoe UI Variable Display")) DISPLAY = "Segoe UI Variable Display";
            if (all.contains("Cascadia Mono")) MONO = "Cascadia Mono";
        }

        public static Font display(double s) { return Font.font(DISPLAY, FontWeight.BOLD, s); }
        public static Font serif(double s) { return Font.font(SERIF, FontPosture.ITALIC, s); }
        public static Font ui(double s, boolean b) { return Font.font(SANS, b ? FontWeight.SEMI_BOLD : FontWeight.NORMAL, s); }
        public static Font mono(double s) { return Font.font(MONO, s); }
    }
}