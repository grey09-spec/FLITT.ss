import javafx.animation.*;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.canvas.*;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.stage.*;
import javafx.util.Duration;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public class App extends Application {

    private static final File SAVE_FILE = new File("flitt_save.properties");
    private static final double CORNER_RADIUS = 20.0;

    private final Models.Theme[] themes = {
        new Models.Theme("Default Papaya", "Papaya Orange & Charcoal", "#0B0B0D", "#141418", "#1E1E24", "#2A2A32", "#FF8000", "#FF9A2E", "#9E9AA3", "#111114", 0, true),
        new Models.Theme("Ink & Teal", "Midnight Teal & Pale Oak", "#000000", "#021526", "#13293D", "#3A506B", "#5BC0BE", "#D2C1B6", "#8FA3B8", "#021526", 0, true),
        new Models.Theme("Cafe", "Dark Coffee & Oat Cream (Dual Mode)", "#221309", "#351F10", "#59260E", "#8A3108", "#B06500", "#FFFFFF", "#D8B8A8", "#FFFFFF", 2, false),
        new Models.Theme("Eco Canopy", "Botanical Sage & Moss", "#09120D", "#102118", "#1B3628", "#2B523D", "#74C69D", "#E6F4EA", "#8FB59E", "#09120D", 3, false),
        new Models.Theme("Fem Blossom", "Soft Rose Light", "#F7E1E8", "#FFF5F7", "#FCE8EE", "#F5D0DC", "#D94E78", "#3B1C27", "#7D5260", "#FFFFFF", 4, false),
        new Models.Theme("Blue & Sand", "Dusk Blue & Pale Oak Light", "#E6DACB", "#F5EFE6", "#EBE0D3", "#D2C1B6", "#3A506B", "#021526", "#58687A", "#FFFFFF", 5, false)
    };
    private final Models.Theme cafeLightVariant = new Models.Theme(
        "Cafe Light", "Cream, Caramel & Copperwood",
        "#DFBA8E", "#FAF3E8", "#F0D7B8", "#D9A874", "#B06500", "#351F10", "#8A3108", "#FFFFFF", 2, false
    );
    private boolean cafeLightMode = false;
    private Models.Theme theme = themes[0];

    private Models.Theme resolveCafeTheme() {
        cafeLightVariant.unlocked = getCafeThemeEntry().unlocked;
        return cafeLightMode ? cafeLightVariant : getCafeThemeEntry();
    }

    private Models.Theme getCafeThemeEntry() {
        for (Models.Theme t : themes) {
            if ("Cafe".equals(t.name)) return t;
        }
        return themes[0];
    }

    private boolean isCafeActive() {
        return theme != null && ("Cafe".equals(theme.name) || "Cafe Light".equals(theme.name));
    }
    
    private final DS.DoublyLinkedList mainPlaylist = new DS.DoublyLinkedList();
    private final DS.TrackQueue playNextQueue = new DS.TrackQueue(24);
    private final DS.HistoryStack historyStack = new DS.HistoryStack(32);
    private final DS.DynamicTrackArray catalog = new DS.DynamicTrackArray(32);
    private final DS.TrackTrie searchTrie = new DS.TrackTrie();
    private final AudioEngine audio = new AudioEngine();

    private Models.Album[] albums;
    private Models.Album openedAlbum;
    private final List<Models.Playlist> userPlaylists = new ArrayList<>();
    private Models.Playlist selectedPlaylist;

    // Seeds & Playback Session State
    private int seedTokens = 3;
    private int elapsedSec;
    private long playSessionCounter;
    private long activePlaySessionId;
    private boolean sessionCompleted;
    private boolean sessionSeedEligible;

    // Audio & UI State
    private double volume = 0.75, dragX, dragY;
    private boolean isPlaying, muted, sidebarFolded, titleBarOpen, isDraggingWindow, rightDrawerOpen;
    private String rightDrawerMode = "Queue", activeTab = "Home", activeGenre = "All", homeQuery = "";
    private final double[] spectrumBars = new double[34];

    // Study Mode State (system clock accurate, independent of Sleep Timer)
    private boolean studyActive, studyPaused, studyInBreak;
    private int studyPlannedMinutes = 25, studyBreakMinutes = 5;
    private long studyEndEpochMs, studyPausedRemainingMs;

    // Sleep Timer State (system clock accurate, independent of Study Mode)
    private boolean sleepActive, sleepFinishCurrentSong, sleepWaitingForSongEnd;
    private long sleepEndEpochMs;
    private String sleepInputH = "0", sleepInputM = "30", sleepInputS = "0";
    private Timeline activeFadeTimeline;

    // Dev mode
    private boolean devModeUnlocked = false;

    // UI References
    private Stage stage;
    private Scene scene;
    private StackPane rootOverlay, shadowShell, clippedFrame, centerLayer, dockArt, floatingSearchOverlay, modalOverlay, topHoverStrip;
    private Rectangle windowClip, topHandlePill, navIndicator;
    private BorderPane shell;
    private HBox titleBar, transportDock, dockLeftBox, studyDockBox;
    private VBox sidebar, rightDrawer, centerHost, drawerContent, toastLayer, homeContentBox, dockCenterBox;
    private ScrollPane centerScroll;
    private PauseTransition titleBarAutoFoldDelay;
    private Button[] navButtons;
    private Label lblBrandTitle, lblDrawerTitle, lblSeedDock, lblSleepDock, lblStudyDock, lblDockTitle, lblDockArtist, lblTimeNow, lblTimeTotal;
    private Label lblSleepSettingsCountdown, lblSleepSettingsStatus;
    private Slider scrubSlider, volumeSlider;
    private Button btnPlayPause, btnPrev, btnNext, btnShuffle, btnAddQDock, btnFloatingSearch, btnVolume, btnQueueToggle, btnHistoryToggle, btnStudyPauseDock;
    private SVGPath playGlyph, volumeGlyph, studyPauseGlyph;
    private Canvas visualizerCanvas;
    private TextField homeSearchField, modalSearchField;
    private VBox modalResultsBox;

    private static final String I_LOGO = "M21 3c-3.8 1.2-6.6 3.5-8.2 6.8L8 7 5 9l4.3 3.6C6.4 14.3 4.2 17 3 21c4.2-1 7.6-3.1 10-6.2l3.8 2.2 1.2-2.2-3.4-2C16.5 9.6 18.4 6.5 21 3z";
    private static final String I_HOME = "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z";
    private static final String I_SEARCH = "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z";
    private static final String I_LIBRARY = "M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-2 10h-4v4h-2v-4H8v-2h4V6h2v4h4v2z";
    private static final String I_SETTINGS = "M19.14 12.94c.04-.31.06-.63.06-.94s-.02-.63-.06-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7.03 7.03 0 0 0-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.48.48 0 0 0-.48.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.49.49 0 0 0-.59.22L2.74 8.87a.48.48 0 0 0 .12.61l2.03 1.58c-.04.31-.06.63-.06.94s.02.63.06.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.48-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.47.47 0 0 0-.12-.61l-2.01-1.58zM12 15.6A3.6 3.6 0 1 1 12 8.4a3.6 3.6 0 0 1 0 7.2z";
    private static final String I_PLAY = "M8 5v14l11-7z";
    private static final String I_PAUSE = "M6 5h4v14H6zm8 0h4v14h-4z";
    private static final String I_NEXT = "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z";
    private static final String I_PREV = "M6 6h2v12H6zm3.5 6l8.5 6V6z";
    private static final String I_SHUFFLE = "M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z";
    private static final String I_QUEUE = "M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18c-.31-.11-.65-.18-1-.18-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3V8h3V6h-5z";
    private static final String I_HISTORY = "M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.95 8.95 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z";
    private static final String I_VOL_ON = "M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z";
    private static final String I_VOL_MUTE = "M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51A8.8 8.8 0 0 0 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06a9 9 0 0 0 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z";
    private static final String I_MENU = "M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z";
    private static final String I_CHEV_RIGHT = "M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z";
    private static final String I_BACK = "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z";
    private static final String I_TIMER = "M15 1H9v2h6V1zm-4 13h2V8h-2v6zm8.03-6.61l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42A8.96 8.96 0 0 0 12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9a9 9 0 0 0 7.03-14.61zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z";
    private static final String I_IMPORT = "M9 16h6v-6h4l-7-7-7 7h4v6zm-4 2h14v2H5v-2z";
    private static final String I_PLUS = "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z";
    private static final String I_SEED = "M17 8C8 10 5.9 16.17 3.82 21.34l1.89.66.95-2.3c.48.17.98.3 1.34.3C19 20 22 3 22 3c-1 2-8 2.25-13 3.25S2 11.5 2 13.5s1.75 3.75 1.75 3.75C7 8 17 8 17 8z";
    private static final String I_CLOSE = "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z";
    private static final String I_MIN = "M6 19h12v2H6z";
    private static final String I_MAX = "M4 4h16v16H4V4zm2 2v12h12V6H6z";
    private static final String I_MORE = "M6 10c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm12 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm-6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z";
    private static final String I_DRAG = "M11 18c0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2 2 .9 2 2zm-2-8c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 4c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z";

    @Override
    public void start(Stage s) {
        stage = s;
        stage.initStyle(StageStyle.TRANSPARENT);
        Models.Fonts.init();
        seedData();
        loadState();

        audio.setOnEnded(() -> Platform.runLater(this::handleNaturalTrackEnd));

        shell = new BorderPane();

        sidebar = buildSidebar();
        rightDrawer = buildRightDrawer();
        rightDrawer.setPrefWidth(0);
        rightDrawer.setMaxWidth(0);
        rightDrawer.setOpacity(0);
        transportDock = buildTransportDock();

        centerHost = new VBox();
        centerHost.setPadding(new Insets(22, 26, 26, 26));
        centerScroll = new ScrollPane(centerHost);
        centerScroll.setFitToWidth(true);
        centerScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        centerScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        centerScroll.vvalueProperty().addListener((o, ov, nv) -> updateFloatingSearchVisibility());

        btnFloatingSearch = createIconBtn(I_SEARCH, 18, "Search");
        btnFloatingSearch.getStyleClass().remove("icon-btn"); // <-- add this line
        btnFloatingSearch.getStyleClass().add("float-search-btn");
        btnFloatingSearch.getStyleClass().add("float-search-btn");
        btnFloatingSearch.setMinSize(44, 44);
        btnFloatingSearch.setPrefSize(44, 44);
        btnFloatingSearch.setMaxSize(44, 44);
        btnFloatingSearch.setOnAction(e -> openFloatingSearch());
        btnFloatingSearch.setOpacity(0);
        btnFloatingSearch.setVisible(false);
        StackPane.setAlignment(btnFloatingSearch, Pos.TOP_RIGHT);
        StackPane.setMargin(btnFloatingSearch, new Insets(18, 24, 0, 0));

        centerLayer = new StackPane(centerScroll, btnFloatingSearch);

        shell.setLeft(sidebar);
        shell.setCenter(centerLayer);
        shell.setRight(rightDrawer);
        shell.setBottom(transportDock);

        titleBar = buildAutoFoldTitleBar();
        topHandlePill = new Rectangle(46, 4);
        topHandlePill.setArcWidth(4); topHandlePill.setArcHeight(4);
        topHandlePill.setOpacity(0.5);
        topHoverStrip = new StackPane(topHandlePill);
        topHoverStrip.setMaxHeight(14); topHoverStrip.setPrefHeight(14);
        topHoverStrip.setAlignment(Pos.TOP_CENTER);
        topHoverStrip.setPadding(new Insets(4, 0, 0, 0));
        topHoverStrip.setStyle("-fx-background-color: transparent;");
        topHoverStrip.setOnMouseEntered(e -> expandTitleBar());
        StackPane.setAlignment(topHoverStrip, Pos.TOP_CENTER);
        StackPane.setAlignment(titleBar, Pos.TOP_CENTER);

        toastLayer = new VBox(8);
        toastLayer.setAlignment(Pos.BOTTOM_CENTER);
        toastLayer.setPadding(new Insets(0, 0, 102, 0));
        toastLayer.setMouseTransparent(true);

        floatingSearchOverlay = buildFloatingSearchOverlay();
        modalOverlay = new StackPane();
        modalOverlay.setStyle("-fx-background-color: rgba(0, 0, 0, 0.65);");
        modalOverlay.setVisible(false);
        modalOverlay.setOpacity(0);
        modalOverlay.setOnMouseClicked(e -> { if (e.getTarget() == modalOverlay) closeModal(); });

        StackPane splash = buildSplash();

        clippedFrame = new StackPane(shell, topHoverStrip, titleBar, toastLayer, floatingSearchOverlay, modalOverlay, splash);
        windowClip = new Rectangle();
        windowClip.widthProperty().bind(clippedFrame.widthProperty());
        windowClip.heightProperty().bind(clippedFrame.heightProperty());
        windowClip.setArcWidth(CORNER_RADIUS * 2);
        windowClip.setArcHeight(CORNER_RADIUS * 2);
        clippedFrame.setClip(windowClip);

        shadowShell = new StackPane(clippedFrame);
        rootOverlay = new StackPane(shadowShell);
        rootOverlay.setPadding(new Insets(10));
        rootOverlay.setStyle("-fx-background-color: transparent;");

        stage.maximizedProperty().addListener((o, ov, isMax) -> updateWindowCorners(isMax));

        scene = new Scene(rootOverlay, 1260, 810);
        scene.setFill(Color.TRANSPARENT);
        setupKeys(scene);
        applyTheme();
        switchTab("Home");

        stage.setTitle("FLITT.SS");
        stage.setMinWidth(980);
        stage.setMinHeight(660);
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> { saveState(); audio.shutdown(); });
        applyWindowIcon(stage, theme.accent);
        stage.show();

        startClock();
        startVisualizer();
        dismissSplash(splash);
    }

    // ==================== PERSISTENCE (flitt_save.properties) ====================

    private void saveState() {
        Properties props = new Properties();
        props.setProperty("seeds", String.valueOf(seedTokens));
        props.setProperty("activeTheme", theme.name);

        StringBuilder unlocked = new StringBuilder();
        for (Models.Theme t : themes) {
            if (t.unlocked) {
                if (!unlocked.isEmpty()) unlocked.append(",");
                unlocked.append(t.name);
            }
        }
        props.setProperty("unlockedThemes", unlocked.toString());
        props.setProperty("cafeLightMode", String.valueOf(cafeLightMode));

        int customIdx = 0;
        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            if (t.isCustom) {
                String p = "custom." + customIdx + ".";
                props.setProperty(p + "id", t.id);
                props.setProperty(p + "title", t.title);
                props.setProperty(p + "artist", t.artist);
                props.setProperty(p + "genre", t.genre);
                props.setProperty(p + "duration", String.valueOf(t.durationSec));
                if (t.audioFile != null) props.setProperty(p + "file", t.audioFile.getAbsolutePath());
                customIdx++;
            }
        }
        props.setProperty("custom.count", String.valueOf(customIdx));

        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            if (t.id != null && t.genre != null && !t.genre.isBlank()) {
                props.setProperty("genre." + t.id, t.genre);
            }
        }

        props.setProperty("playlist.count", String.valueOf(userPlaylists.size()));
        for (int i = 0; i < userPlaylists.size(); i++) {
            Models.Playlist pl = userPlaylists.get(i);
            props.setProperty("playlist." + i + ".name", pl.name);
            StringBuilder ids = new StringBuilder();
            for (int j = 0; j < pl.tracks.size(); j++) {
                if (j > 0) ids.append(",");
                ids.append(pl.tracks.get(j).id);
            }
            props.setProperty("playlist." + i + ".tracks", ids.toString());
        }
        for (int i = 0; i < albums.length; i++) {
            if (albums[i].coverPath != null && !albums[i].coverPath.isBlank()) {
                props.setProperty("album." + i + ".cover", albums[i].coverPath);
            }
        }
        try (FileOutputStream out = new FileOutputStream(SAVE_FILE)) {
            props.store(out, "FLITT.SS Save Data");
        } catch (IOException ignored) { }
    }

    private void loadState() {
        if (!SAVE_FILE.exists()) {
            selectedPlaylist = userPlaylists.isEmpty() ? null : userPlaylists.get(0);
            return;
        }
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(SAVE_FILE)) {
            props.load(in);
        } catch (IOException e) {
            selectedPlaylist = userPlaylists.isEmpty() ? null : userPlaylists.get(0);
            return;
        }

        try {
            seedTokens = Math.max(0, Integer.parseInt(props.getProperty("seeds", String.valueOf(seedTokens))));
        } catch (NumberFormatException ignored) { }

        String unlockedStr = props.getProperty("unlockedThemes", "");
        if (!unlockedStr.isBlank()) {
            Set<String> unlocked = new HashSet<>(Arrays.asList(unlockedStr.split(",")));
            for (Models.Theme t : themes) {
                if (unlocked.contains(t.name)) t.unlocked = true;
            }
        }
            for (Models.Theme t : themes) {
            if (t.cost <= 0) t.unlocked = true;
        }
        cafeLightMode = Boolean.parseBoolean(props.getProperty("cafeLightMode", "false"));
        String activeThemeName = props.getProperty("activeTheme", theme.name);
        if ("Cafe".equals(activeThemeName) || "Cafe Light".equals(activeThemeName)) {
            if (getCafeThemeEntry().unlocked) {
                if ("Cafe Light".equals(activeThemeName)) cafeLightMode = true;
                theme = resolveCafeTheme();
            }
        } else {
            for (Models.Theme t : themes) {
                if (t.name.equals(activeThemeName) && t.unlocked) {
                    theme = t;
                    break;
                }
            }
        }

        for (int i = 0; i < albums.length; i++) {
            String cp = props.getProperty("album." + i + ".cover");
            if (cp != null && !cp.isBlank() && new File(cp).exists()) {
                albums[i].coverPath = cp;
                for (Models.Track t : albums[i].tracks) t.coverPath = cp;
            }
        }

        int customCount = parseIntSafe(props.getProperty("custom.count", "0"), 0);
        for (int i = 0; i < customCount; i++) {
            String p = "custom." + i + ".";
            String id = props.getProperty(p + "id");
            String title = props.getProperty(p + "title");
            if (id == null || title == null || findTrackById(id) != null) continue;
            String artist = props.getProperty(p + "artist", "Custom");
            String genre = props.getProperty(p + "genre", "Lo-Fi");
            int dur = parseIntSafe(props.getProperty(p + "duration", "30"), 30);
            String filePath = props.getProperty(p + "file");
            Models.Track t = new Models.Track(id, title, artist, genre, dur, "#5BC0BE", "#3A506B", 76, 0,
                "C5:4 E5:4 D5:4 B4:4 A4:8", "F2+A3+C4:8 G2+B3+D4:8", null);
            t.isCustom = true;
            if (filePath != null && !filePath.isBlank()) {
                File f = new File(filePath);
                if (f.exists()) t.audioFile = f;
            }
            catalog.add(t);
            searchTrie.insert(t);
        }

        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            String savedGenre = props.getProperty("genre." + t.id);
            if (savedGenre != null && !savedGenre.isBlank()) {
                searchTrie.delete(t);
                t.genre = savedGenre.trim();
                searchTrie.insert(t);
            }
        }

        if (props.containsKey("playlist.count")) {
            int plCount = parseIntSafe(props.getProperty("playlist.count", "0"), 0);
            userPlaylists.clear();
            for (int i = 0; i < plCount; i++) {
                String name = props.getProperty("playlist." + i + ".name");
                if (name == null || name.isBlank()) continue;
                Models.Playlist pl = new Models.Playlist(name);
                String idsStr = props.getProperty("playlist." + i + ".tracks", "");
                if (!idsStr.isBlank()) {
                    for (String id : idsStr.split(",")) {
                        Models.Track tr = findTrackById(id.trim());
                        if (tr != null) pl.tracks.add(tr);
                    }
                }
                userPlaylists.add(pl);
            }
        }
        selectedPlaylist = userPlaylists.isEmpty() ? null : userPlaylists.get(0);
    }

    private Models.Track findTrackById(String id) {
        if (id == null) return null;
        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            if (id.equals(t.id)) return t;
        }
        return null;
    }

    // ==================== WINDOW & TITLE BAR ====================

    private void updateWindowCorners(boolean maximized) {
        double r = maximized ? 0 : CORNER_RADIUS;
        windowClip.setArcWidth(r * 2);
        windowClip.setArcHeight(r * 2);
        rootOverlay.setPadding(maximized ? Insets.EMPTY : new Insets(10));
        applyShadowShellStyle(maximized);
    }

    private void applyShadowShellStyle(boolean maximized) {
        if (maximized) {
            shadowShell.setStyle("-fx-background-color:" + theme.canvas + "; -fx-background-radius: 0; -fx-border-width: 0;");
        } else {
            shadowShell.setStyle("-fx-background-color:" + theme.canvas + "; -fx-background-radius:" + (int) CORNER_RADIUS
                + "; -fx-border-color:" + theme.elevated + "; -fx-border-radius:" + (int) CORNER_RADIUS
                + "; -fx-border-width: 1; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.55), 18, 0, 0, 5);");
        }
    }

    private HBox buildAutoFoldTitleBar() {
        HBox bar = new HBox(10);
        bar.setPrefHeight(38); bar.setMinHeight(38); bar.setMaxHeight(38);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 14, 0, 16));

        Node logo = buildAppLogo(16, null);
        Label title = new Label("FLITT.SS");
        title.setFont(Models.Fonts.display(13.5));
        title.getStyleClass().add("text-primary");

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button bMin = createIconBtn(I_MIN, 13, "Minimize");
        bMin.setOnAction(e -> stage.setIconified(true));
        Button bMax = createIconBtn(I_MAX, 12, "Maximize");
        bMax.setOnAction(e -> stage.setMaximized(!stage.isMaximized()));
        Button bClose = createIconBtn(I_CLOSE, 13, "Close");
        bClose.setOnAction(e -> { saveState(); audio.shutdown(); stage.close(); });

        titleBarAutoFoldDelay = new PauseTransition(Duration.millis(600));
        titleBarAutoFoldDelay.setOnFinished(e -> {
            if (!isDraggingWindow && !bar.isHover() && !topHoverStrip.isHover()) foldTitleBar();
        });

        bar.setOnMouseEntered(e -> { titleBarAutoFoldDelay.stop(); expandTitleBar(); });
        bar.setOnMouseExited(e -> { if (!isDraggingWindow) titleBarAutoFoldDelay.playFromStart(); });
        bar.setOnMousePressed(e -> {
            isDraggingWindow = true;
            titleBarAutoFoldDelay.stop();
            dragX = e.getSceneX(); dragY = e.getSceneY();
        });
        bar.setOnMouseDragged(e -> {
            if (!stage.isMaximized()) { stage.setX(e.getScreenX() - dragX); stage.setY(e.getScreenY() - dragY); }
        });
        bar.setOnMouseReleased(e -> {
            isDraggingWindow = false;
            if (!bar.isHover()) titleBarAutoFoldDelay.playFromStart();
        });
        bar.setOnMouseClicked(e -> { if (e.getClickCount() == 2) stage.setMaximized(!stage.isMaximized()); });

        bar.getChildren().addAll(logo, title, sp, bMin, bMax, bClose);
        bar.setTranslateY(-40);
        bar.setOpacity(0);
        bar.setMouseTransparent(true);
        return bar;
    }

    private void expandTitleBar() {
        titleBarAutoFoldDelay.stop();
        if (titleBarOpen) return;
        titleBarOpen = true;
        titleBar.setMouseTransparent(false);
        new Timeline(new KeyFrame(Duration.millis(300),
            new KeyValue(titleBar.translateYProperty(), 0, Interpolator.EASE_BOTH),
            new KeyValue(titleBar.opacityProperty(), 1, Interpolator.EASE_BOTH),
            new KeyValue(topHandlePill.opacityProperty(), 0, Interpolator.EASE_BOTH)
        )).play();
    }

    private void foldTitleBar() {
        if (!titleBarOpen) return;
        titleBarOpen = false;
        titleBar.setMouseTransparent(true);
        new Timeline(new KeyFrame(Duration.millis(320),
            new KeyValue(titleBar.translateYProperty(), -40, Interpolator.EASE_BOTH),
            new KeyValue(titleBar.opacityProperty(), 0, Interpolator.EASE_BOTH),
            new KeyValue(topHandlePill.opacityProperty(), 0.45, Interpolator.EASE_BOTH)
        )).play();
    }

    // ==================== LIBRARY SEED DATA ====================

    private void seedData() {
        Models.Album moonlight = new Models.Album(
            "Moonlight Sonata (Complete)", "L. van Beethoven", "Classical", "1801 • 14:40", "#021526", "#3A506B",
            new Models.Track("M01", "Moonlight Sonata — I. Adagio sostenuto", "L. van Beethoven", "Classical", 340, "#021526", "#3A506B", 60, 0,
                "R:12 R:12 R:9 G#4:2 G#4:1 G#4:9 G#4:2 G#4:1 G#4:6 A4:6 G#4:6 F#4:3 B4:3 E4:12 R:9 G#4:2 G#4:1 G#4:9 G#4:2 G#4:1 A4:6 C#5:6 B4:6 A4:6 G#4:12",
                "C#2+G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 B1+G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 A1+A3:1 C#4:1 E4:1 A3:1 C#4:1 E4:1 F#1+A3:1 D4:1 F#4:1 A3:1 D4:1 F#4:1 G#1+G#3:1 C4:1 F#4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 D#4:1 F#3:1 C4:1 D#4:1 C#2+E3:1 G#3:1 C#4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1 G#3:1 C#4:1 E4:1",
                "moonlight_1_adagio"),
            new Models.Track("M02", "Moonlight Sonata — II. Allegretto", "L. van Beethoven", "Classical", 135, "#1B3A57", "#5BC0BE", 104, 0,
                "Db5:2 F5:2 Ab5:2 Gb5:4 F5:2 Eb5:2 F5:2 Gb5:2 F5:4 Eb5:2 Db5:2 C5:2 Bb4:2 C5:4 Ab4:2 Bb4:2 C5:2 Db5:2 C5:6",
                "Db3+Ab3:4 Db3+F3:2 Gb2+Db3:4 Gb2+Bb2:2 Ab2+Eb3:4 Ab2+C3:2 Db3+Ab3:6 Bb2+F3:4 Eb3+Bb3:2 Ab2+Eb3:6",
                "moonlight_2_allegretto"),
            new Models.Track("M03", "Moonlight Sonata — III. Presto agitato", "L. van Beethoven", "Classical", 405, "#3A506B", "#D2C1B6", 154, 0,
                "G#4:1 C#5:1 E5:1 G#5:1 C#5:1 E5:1 G#5:1 C#6:1 G#5:1 E5:1 C#5:1 G#4:1 A4:1 C#5:1 F#5:1 A5:1 G#5:2 E5:2 D#5:2 C#5:2 B4:2 A4:2 G#4:4 C#5+E5+G#5:2 C#5+E5+G#5:2",
                "C#2+C#3:4 C#2+C#3:4 B1+B2:4 A1+A2:4 F#2+F#3:4 G#2+G#3:4 C#2+G#2+C#3:4 G#2+D#3+G#3:4",
                "moonlight_3_presto")
        );

        Models.Album satie = new Models.Album(
            "Gymnopedies & Gnossiennes", "Erik Satie", "Classical", "1888 • Piano", "#3A506B", "#5BC0BE",
            new Models.Track("S01", "Gymnopedie No. 1", "Erik Satie", "Classical", 192, "#3A506B", "#5BC0BE", 76, 0,
                "R:6 R:6 R:2 F#5:2 A5:2 G5:2 F#5:2 C#5:2 B4:2 C#5:2 D5:2 A4:6 F#4:6 F#4:6 R:2 F#5:2 A5:2 G5:2 F#5:2 C#5:2 B4:2 C#5:2 D5:2 A4:6 C#5:6 F#5:6 E4:6",
                "G2:2 B3+D4+F#4:4 D2:2 A3+C#4+F#4:4 G2:2 B3+D4+F#4:4 D2:2 A3+C#4+F#4:4 G2:2 B3+D4+F#4:4 D2:2 A3+C#4+F#4:4 G2:2 B3+D4+F#4:4 D2:2 A3+C#4+F#4:4 F#2:2 A3+C#4+F#4:4 B2:2 B3+D4+F#4:4",
                "gymnopedie_1"),
            new Models.Track("S02", "Gymnopedie No. 2", "Erik Satie", "Classical", 175, "#2C4866", "#5BC0BE", 74, 0,
                "R:6 R:2 C5:2 D5:2 E5:2 D5:2 C5:2 B4:2 A4:6 G4:6 C5:2 B4:2 A4:2 G4:6 F4:6",
                "C3:2 E3+G3+B3:4 G2:2 D3+F3+A3:4 C3:2 E3+G3+B3:4 F2:2 C3+E3+A3:4 G2:2 D3+G3+B3:4",
                "gymnopedie_2"),
            new Models.Track("S03", "Gymnopedie No. 3", "Erik Satie", "Classical", 164, "#243B55", "#5BC0BE", 72, 0,
                "R:6 R:2 A4:2 C5:2 B4:2 A4:2 E4:2 D4:2 E4:2 F4:2 C4:6 A4:2 G4:2 F4:2 E4:6 D4:6",
                "A2:2 C4+E4+G4:4 E2:2 B3+D4+G4:4 A2:2 C4+E4+G4:4 D2:2 A3+C4+F4:4 E2:2 B3+E4+G4:4",
                "gymnopedie_3"),
            new Models.Track("S04", "Gnossienne No. 1", "Erik Satie", "Classical", 210, "#13293D", "#D2C1B6", 68, 0,
                "F4:2 Ab4:2 G4:4 F4:2 E4:2 F4:4 Ab4:2 C5:2 B4:2 Ab4:2 G4:4 F4:4 Db5:2 C5:2 B4:2 Ab4:2 G4:6",
                "F2:2 C3+F3+Ab3:2 C3+F3+Ab3:2 F2:2 C3+F3+Ab3:2 C3+F3+Ab3:2 C2:2 G2+C3+E3:2 G2+C3+E3:2 F2:2 C3+F3+Ab3:4",
                "gnossienne_1")
        );

        Models.Album debussy = new Models.Album(
            "Clair de Lune & Reveries", "Claude Debussy", "Classical", "1905 • Piano", "#4A6FA5", "#D2C1B6",
            new Models.Track("D01", "Clair de Lune", "Claude Debussy", "Classical", 295, "#4A6FA5", "#D2C1B6", 66, 0,
                "R:3 F5+Db5:6 Db5+Bb4:3 Eb5+C5:2 F5+Db5:1 Eb5+C5:6 Db5+Bb4:3 C5+Ab4:2 Db5+Bb4:1 C5+Ab4:6 Bb4+Gb4:3 Ab4+F4:2 Bb4+Gb4:1 Ab4+F4:6 Gb4+Eb4:3 F4+Db4:6 Eb4+C4:3 F4+Db4:6",
                "Db3+Ab3:9 Db3+Gb3:9 C3+Ab3:9 Bb2+F3:9 Ab2+Eb3:9 Gb2+Db3:9 F2+C3:9 Gb2+Db3:9 Ab2+Eb3:9",
                "clair_de_lune"),
            new Models.Track("D02", "Arabesque No. 1", "Claude Debussy", "Classical", 248, "#5BC0BE", "#4A6FA5", 92, 0,
                "E4:1 G#4:1 B4:1 C#5:1 E5:1 G#5:1 F#5:2 E5:2 D#5:2 C#5:2 B4:2 G#4:2 A4:2 C#5:2 B4:2 G#4:2 F#4:4 E4:4",
                "E2+B2+E3:6 A2+E3+A3:6 F#2+C#3+F#3:6 B2+F#3+B3:6 E2+B2+E3:6",
                "arabesque_1"),
            new Models.Track("D03", "Reverie", "Claude Debussy", "Classical", 252, "#3A506B", "#D2C1B6", 68, 0,
                "C5:4 D5:2 C5:2 A4:4 G4:4 F4:4 G4:2 A4:2 C5:6 Bb4:2 A4:2 G4:2 F4:6",
                "F2+C3+A3:8 C2+G2+E3:8 D2+A2+F3:8 Bb1+F2+D3:8 C2+G2+E3:8",
                "reverie"),
            new Models.Track("D04", "The Girl with the Flaxen Hair", "Claude Debussy", "Classical", 162, "#5BC0BE", "#D2C1B6", 64, 0,
                "Db5:4 Bb4:2 Gb4:2 Eb4:4 Gb4:2 Bb4:2 Db5:6 Eb5:2 Db5:4 Bb4:4 Gb4:6",
                "Gb2+Db3+Bb3:8 Eb2+Bb2+Gb3:8 Cb2+Gb2+Eb3:8 Db2+Ab2+F3:8",
                "flaxen_hair")
        );

        Models.Album chopin = new Models.Album(
            "Nocturnes & Preludes", "Frederic Chopin", "Classical", "1832 • Piano", "#1B4965", "#5BC0BE",
            new Models.Track("P01", "Nocturne Op. 9 No. 2", "Frederic Chopin", "Classical", 270, "#1B4965", "#5BC0BE", 68, 0,
                "Bb4:2 G5:6 F5:1 G5:1 F5:1 Eb5:2 Bb4:2 G5:4 C5:2 C6:6 G5:1 Bb5:2 Ab5:2 G5:2 F5:2 G5:2 D5:2 Eb5:4",
                "Eb2:2 G3+Bb3+Eb4:4 Bb2:2 Ab3+D4+F4:4 Eb2:2 G3+Bb3+Eb4:4 C3:2 G3+C4+Eb4:4 F2:2 Ab3+C4+F4:4 Bb2:2 Ab3+D4+F4:4",
                "nocturne_op9_2"),
            new Models.Track("P02", "Nocturne in C# Minor (Op. posth.)", "Frederic Chopin", "Classical", 245, "#0B2545", "#5BC0BE", 66, 0,
                "G#4:4 C#5:2 E5:2 D#5:4 C#5:2 B4:2 A4:4 G#4:4 F#4:4 G#4:2 A4:2 G#4:6",
                "C#2+G#2+C#3:8 A1+E2+A2:8 F#2+C#3+F#3:8 G#1+D#2+G#2:8",
                "nocturne_c_sharp_minor"),
            new Models.Track("P03", "Prelude in E Minor (Op. 28 No. 4)", "Frederic Chopin", "Classical", 142, "#021526", "#4A6FA5", 62, 0,
                "B4:2 B5:6 C6:2 B5:6 A5:6 B5:2 A5:4 G5:4 F#5:6 G5:2 F#5:4 E5:6",
                "G3+B3+E4:2 G3+B3+E4:2 G3+B3+E4:2 G3+B3+E4:2 F#3+A3+E4:2 F#3+A3+E4:2 F#3+A3+D#4:2 F#3+A3+D#4:2 E3+G3+B3:4",
                "prelude_e_minor"),
            new Models.Track("P04", "Raindrop Prelude (Op. 28 No. 15)", "Frederic Chopin", "Classical", 315, "#3A506B", "#5BC0BE", 66, 0,
                "F4:4 Db4:2 Ab4:4 Gb4:2 F4:2 Eb4:2 Db4:4 Bb4:4 Ab4:2 Gb4:2 F4:4 Eb4:6",
                "Ab3:2 Ab3:2 Ab3:2 Ab3:2 Ab3:2 Ab3:2 Ab3:2 Ab3:2 Db3+Ab3:4 Gb2+Ab3:4 Ab2+Ab3:4 Db3+Ab3:4",
                "raindrop_prelude")
        );

        Models.Album baroque = new Models.Album(
            "Classical & Baroque Masterworks", "Bach, Mozart & Beethoven", "Classical", "Collection", "#5BC0BE", "#D2C1B6",
            new Models.Track("E01", "Prelude in C Major (BWV 846)", "J. S. Bach", "Classical", 148, "#5BC0BE", "#3A506B", 84, 0,
                "G4:1 C5:1 E5:1 G4:1 C5:1 E5:1 A4:1 D5:1 F5:1 A4:1 D5:1 F5:1 G4:1 D5:1 F5:1 G4:1 D5:1 F5:1 G4:1 C5:1 E5:1 G4:1 C5:1 E5:1",
                "C3+E3:6 C3+D3:6 B2+D3:6 C3+E3:6",
                "bach_prelude_c"),
            new Models.Track("E02", "Goldberg Variations — Aria", "J. S. Bach", "Classical", 255, "#4A6FA5", "#D2C1B6", 62, 0,
                "G5:4 G5:2 A5:2 B5:4 A5:2 G5:2 F#5:4 E5:2 D5:2 E5:4 D5:4",
                "G2+D3+B3:8 F#2+D3+A3:8 E2+B2+G3:8 D2+A2+F#3:8",
                "goldberg_aria"),
            new Models.Track("E03", "Piano Sonata No. 16 (K. 545)", "W. A. Mozart", "Classical", 215, "#3A506B", "#5BC0BE", 118, 0,
                "C5:4 E5:2 G5:2 B4:3 C5:1 D5:2 C5:2 R:2 A5:4 G5:2 C6:2 G5:2 F5:1 G5:1 E5:4",
                "C4:1 G4:1 E4:1 G4:1 C4:1 G4:1 E4:1 G4:1 D4:1 G4:1 F4:1 G4:1 C4:1 G4:1 E4:1 G4:1",
                "mozart_k545"),
            new Models.Track("E04", "Fur Elise", "L. van Beethoven", "Classical", 178, "#3A506B", "#D2C1B6", 112, 0,
                "E5:1 D#5:1 E5:1 D#5:1 E5:1 B4:1 D5:1 C5:1 A4:3 R:1 C4:1 E4:1 A4:1 B4:3 R:1 E4:1 G#4:1 B4:1 C5:3 R:1 E4:1 E5:1 D#5:1 E5:1 D#5:1 E5:1 B4:1 D5:1 C5:1 A4:4",
                "R:2 A2+E3+A3:6 E2+E3+G#3:6 A2+E3+A3:6 R:2 A2+E3+A3:6 E2+E3+G#3:6 A2+E3+A3:6",
                "fur_elise"),
            new Models.Track("E05", "Sonata Pathetique — II. Adagio cantabile", "L. van Beethoven", "Classical", 310, "#1B4965", "#D2C1B6", 62, 0,
                "C4:4 Bb3:4 Eb4:4 D4:2 F4:2 Eb4:4 G4:2 F4:2 Eb4:4 D4:4 C4:6",
                "Ab2+Eb3:4 G2+Eb3:4 Ab2+Eb3:4 Bb2+F3:4 Eb2+Bb2:4 Ab2+Eb3:4 Bb2+D3:4 Eb2+Eb3:6",
                "pathetique_adagio"),
            new Models.Track("E06", "Canon in D", "Johann Pachelbel", "Classical", 240, "#5BC0BE", "#D2C1B6", 74, 0,
                "F#5:4 E5:4 D5:4 C#5:4 B4:4 A4:4 B4:4 C#5:4 D5:2 F#5:2 A5:2 G5:2 F#5:2 D5:2 F#5:2 E5:2 D5:4 C#5:4",
                "D3+F#3+A3:4 A2+E3+A3:4 B2+D3+F#3:4 F#2+C#3+F#3:4 G2+B2+D3:4 D2+A2+D3:4 G2+B2+D3:4 A2+E3+A3:4",
                "canon_in_d")
        );

        Models.Album romantic = new Models.Album(
            "Romantic Piano Encores", "Liszt, Schubert & Schumann", "Classical", "19th Century", "#2C3E50", "#D2C1B6",
            new Models.Track("R01", "Liebestraum No. 3", "Franz Liszt", "Classical", 282, "#4A6FA5", "#3A506B", 68, 0,
                "C5:4 Ab5:4 G5:2 F5:2 Eb5:4 C5:4 Db5:4 F5:2 Eb5:2 Db5:4 C5:6",
                "Ab2+Eb3+Ab3:8 C3+G3+C4:8 F2+C3+F3:8 Db3+Ab3+Db4:8 Eb2+Bb2+Eb3:8",
                "liebestraum_3"),
            new Models.Track("R02", "Traumerei (Kinderszenen Op. 15)", "Robert Schumann", "Classical", 174, "#3A506B", "#5BC0BE", 64, 0,
                "C4:2 F4:6 E4:1 F4:1 A4:2 C5:2 F5:6 E5:2 D5:2 C5:2 A4:2 C5:4 Bb4:4 A4:6",
                "F2+C3+A3:8 C2+G2+E3:8 D2+A2+F3:8 Bb1+F2+D3:8 C2+G2+E3:8",
                "traumerei"),
            new Models.Track("R03", "Ave Maria (Piano Transcription)", "Franz Schubert", "Classical", 290, "#1B3A57", "#D2C1B6", 60, 0,
                "Bb4:6 A4:1 Bb4:1 D5:4 C5:4 Bb4:4 G4:2 A4:2 Bb4:6 A4:2 G4:4 F4:6",
                "Bb2+F3+D4:8 Eb2+Bb2+G3:8 F2+C3+A3:8 Bb2+F3+D4:8",
                "ave_maria"),
            new Models.Track("R04", "Prelude in C# Minor (Op. 3 No. 2)", "Sergei Rachmaninoff", "Classical", 244, "#021526", "#5BC0BE", 62, 0,
                "A3+C#4+E4:4 G#3+B3+D#4:4 C#4+E4+G#4:8 A3+C#4+F#4:4 G#3+C#4+E4:4 G#3+B3+D#4:8",
                "A1+A2:4 G#1+G#2:4 C#1+C#2:8 F#1+F#2:4 G#1+G#2:4 C#1+C#2:8",
                "rachmaninoff_c_sharp_minor")
        );

        Models.Album focus = new Models.Album(
            "Hummingbird Focus Sessions", "FLITT Studio", "Lo-Fi", "Focus", "#5BC0BE", "#021526",
            new Models.Track("L01", "Hummingbird Wingbeat", "FLITT Studio", "Lo-Fi", 26, "#5BC0BE", "#3A506B", 78, 4,
                "E5:3 D5:1 C5:4 G4:4 A4:4 C5:3 B4:1 G4:4 E4:4 G4:4 A4:2 C5:2 D5:4 E5:4 D5:4 C5:8",
                "F2+A3+C4+E4:8 G2+B3+D4+F#4:8 A2+C4+E4+G4:8 E2+G3+B3+D4:8", null),
            new Models.Track("L02", "Midnight Ink Study", "Kuro Tape", "Lo-Fi", 30, "#021526", "#5BC0BE", 74, 4,
                "A4:4 C5:2 E5:2 D5:4 B4:4 G4:4 B4:2 D5:2 C5:8 F4:4 A4:2 C5:2 B4:4 G4:4 E4:8",
                "D2+F3+A3+C4:8 G2+B3+D4+F4:8 C2+E3+G3+B3:8 A2+C4+E4+G4:8", null),
            new Models.Track("J01", "Pale Oak Espresso", "Velvet Trio", "Jazz", 42, "#D2C1B6", "#3A506B", 88, 4,
                "E5:2 G5:2 F5:2 D5:2 C5:3 A4:1 B4:4 D5:2 F5:2 E5:2 C5:2 B4:3 G4:1 A4:4",
                "D3+F3+A3+C4:8 G2+B3+D4+F4:8 C3+E3+G3+B3:8 A2+C#4+E4+G4:8", null),
            new Models.Track("A01", "Teal Raindrops", "Aether Field", "Ambiance", 48, "#5BC0BE", "#13293D", 54, 89,
                "A4:6 E5:6 D5:6 B4:6 C5:6 G4:6 A4:12",
                "A2+E3+A3:12 F2+C3+F3:12 G2+D3+G3:12 E2+B2+E3:12", null)
        );

        albums = new Models.Album[]{ moonlight, satie, debussy, chopin, baroque, romantic, focus };
        for (Models.Album a : albums) {
            for (Models.Track t : a.tracks) {
                catalog.add(t);
                searchTrie.insert(t);
            }
        }

        Models.Playlist starter = new Models.Playlist("Late Night Piano");
        starter.tracks.add(moonlight.tracks[0]);
        starter.tracks.add(debussy.tracks[0]);
        starter.tracks.add(chopin.tracks[0]);
        starter.tracks.add(focus.tracks[0]);
        userPlaylists.add(starter);
    }

    // ==================== NAVIGATION SIDEBAR & RIGHT DRAWER ====================

    private VBox buildSidebar() {
        VBox box = new VBox(12);
        box.setPrefWidth(216); box.setMinWidth(68); box.setMaxWidth(216);
        box.setPadding(new Insets(18, 12, 16, 12));

        HBox top = new HBox(10);
        top.setAlignment(Pos.CENTER_LEFT);
        Button btnFold = createIconBtn(I_MENU, 16, "Fold Sidebar");
        btnFold.setOnAction(e -> toggleSidebar());
        lblBrandTitle = new Label("FLITT.SS");
        lblBrandTitle.setFont(Models.Fonts.display(18));
        lblBrandTitle.getStyleClass().add("accent-text");
        top.getChildren().addAll(btnFold, lblBrandTitle);

        String[][] items = {
            {"Home", "Home", I_HOME},
            {"Search", "Search", I_SEARCH},
            {"Library", "Playlist", I_LIBRARY}
        };
        VBox navList = new VBox(6);
        navButtons = new Button[items.length + 1];
        for (int i = 0; i < items.length; i++) {
            navButtons[i] = createNavBtn(items[i][0], items[i][1], items[i][2]);
            navList.getChildren().add(navButtons[i]);
        }

        navIndicator = new Rectangle(4, 26);
        navIndicator.setArcWidth(4); navIndicator.setArcHeight(4);
        StackPane.setAlignment(navIndicator, Pos.TOP_LEFT);
        navIndicator.setTranslateY(9);

        StackPane navStack = new StackPane(navList, navIndicator);
        navStack.setAlignment(Pos.TOP_LEFT);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        navButtons[items.length] = createNavBtn("Settings", "Settings", I_SETTINGS);
        box.getChildren().addAll(top, navStack, spacer, navButtons[items.length]);
        return box;
    }

    private Button createNavBtn(String key, String label, String icon) {
        Button b = new Button(label, svg(icon, 17));
        b.setGraphicTextGap(13);
        b.setPrefHeight(44); b.setMinHeight(44); b.setMaxWidth(Double.MAX_VALUE);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setPadding(new Insets(0, 12, 0, 14));
        b.setFont(Models.Fonts.ui(13.5, true));
        b.setCursor(Cursor.HAND);
        b.setTooltip(new Tooltip(label));
        b.setUserData(key);
        b.getStyleClass().add("nav-btn");
        b.setOnAction(e -> {
            if (key.equals("Search")) scrollToHomeSearch();
            else { openedAlbum = null; switchTab(key); }
        });
        hoverAnim(b, 1.03);
        return b;
    }

    private void toggleSidebar() {
        sidebarFolded = !sidebarFolded;
        double w = sidebarFolded ? 68 : 216;
        lblBrandTitle.setVisible(!sidebarFolded);
        lblBrandTitle.setManaged(!sidebarFolded);
        for (Button b : navButtons) {
            b.setContentDisplay(sidebarFolded ? ContentDisplay.GRAPHIC_ONLY : ContentDisplay.LEFT);
            b.setAlignment(sidebarFolded ? Pos.CENTER : Pos.CENTER_LEFT);
        }
        new Timeline(new KeyFrame(Duration.millis(380),
            new KeyValue(sidebar.prefWidthProperty(), w, Interpolator.EASE_BOTH),
            new KeyValue(sidebar.maxWidthProperty(), w, Interpolator.EASE_BOTH)
        )).play();
    }

    private VBox buildRightDrawer() {
        VBox drawer = new VBox(12);
        drawer.setPrefWidth(286); drawer.setMinWidth(0); drawer.setMaxWidth(286);
        drawer.setPadding(new Insets(18, 14, 14, 14));

        HBox hdr = new HBox(8);
        hdr.setAlignment(Pos.CENTER_LEFT);
        lblDrawerTitle = new Label("Queue");
        lblDrawerTitle.setFont(Models.Fonts.display(16));
        lblDrawerTitle.getStyleClass().add("text-primary");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Button bFold = createIconBtn(I_CHEV_RIGHT, 16, "Fold Sidebar");
        bFold.setOnAction(e -> setRightDrawer(false, rightDrawerMode));
        hdr.getChildren().addAll(lblDrawerTitle, sp, bFold);

        drawerContent = new VBox(10);
        ScrollPane sc = new ScrollPane(drawerContent);
        sc.setFitToWidth(true);
        sc.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(sc, Priority.ALWAYS);

        drawer.getChildren().addAll(hdr, sc);
        return drawer;
    }

    private void setRightDrawer(boolean open, String mode) {
        if (open && rightDrawerOpen && rightDrawerMode.equals(mode)) open = false;
        rightDrawerOpen = open;
        rightDrawerMode = mode;
        double w = open ? 286 : 0;
        new Timeline(new KeyFrame(Duration.millis(380),
            new KeyValue(rightDrawer.prefWidthProperty(), w, Interpolator.EASE_BOTH),
            new KeyValue(rightDrawer.maxWidthProperty(), w, Interpolator.EASE_BOTH),
            new KeyValue(rightDrawer.opacityProperty(), open ? 1 : 0, Interpolator.EASE_BOTH)
        )).play();
        if (open) refreshDrawer();
        updateDockToggleStyles();
    }

    // ==================== BOTTOM TRANSPORT DOCK ====================

    private HBox buildTransportDock() {
        HBox dock = new HBox(14);
        dock.setPrefHeight(84);
        dock.setAlignment(Pos.CENTER);
        dock.setPadding(new Insets(8, 20, 8, 20));

        dockLeftBox = new HBox(12);
        dockLeftBox.setPrefWidth(260);
        dockLeftBox.setAlignment(Pos.CENTER_LEFT);

        dockArt = artTile(48, "#13293D", "#3A506B");
        VBox meta = new VBox(2);
        lblDockTitle = new Label("Nothing playing");
        lblDockTitle.setFont(Models.Fonts.ui(13.5, true));
        lblDockTitle.getStyleClass().add("text-muted");
        lblDockTitle.setMaxWidth(155);
        lblDockArtist = new Label("Select a track to play");
        lblDockArtist.setFont(Models.Fonts.ui(11.5, false));
        lblDockArtist.getStyleClass().add("text-muted");
        meta.getChildren().addAll(lblDockTitle, lblDockArtist);

        btnAddQDock = createIconBtn(I_PLUS, 14, "Add to Queue");
        btnAddQDock.setVisible(false);
        btnAddQDock.setManaged(false);
        btnAddQDock.setOnAction(e -> {
            if (audio.current != null && playNextQueue.enqueue(audio.current)) {
                toast("Added to Queue");
                refreshDrawer();
            }
        });
        dockLeftBox.getChildren().addAll(dockArt, meta, btnAddQDock);

        dockCenterBox = new VBox(6);
        dockCenterBox.setAlignment(Pos.CENTER);
        HBox.setHgrow(dockCenterBox, Priority.ALWAYS);

        HBox ctrls = new HBox(12);
        ctrls.setAlignment(Pos.CENTER);

        btnShuffle = createIconBtn(I_SHUFFLE, 15, "Shuffle");
        btnShuffle.setOnAction(e -> {
            if (audio.current == null) return;
            mainPlaylist.shuffle();
            toast("Queue shuffled");
            refreshDrawer();
        });
        btnPrev = createIconBtn(I_PREV, 16, "Previous");
        btnPrev.setOnAction(e -> playPrev());

        playGlyph = svg(I_PLAY, 18);
        btnPlayPause = new Button("", playGlyph);
        btnPlayPause.setPrefSize(44, 44); btnPlayPause.setMinSize(44, 44); btnPlayPause.setMaxSize(44, 44);
        btnPlayPause.setCursor(Cursor.HAND);
        btnPlayPause.getStyleClass().add("play-fab");
        btnPlayPause.setOnAction(e -> togglePlay());
        hoverAnim(btnPlayPause, 1.1);

        btnNext = createIconBtn(I_NEXT, 16, "Next");
        btnNext.setOnAction(e -> playNext());

        Button bStudy = createIconBtn(I_TIMER, 15, "Study Mode");
        bStudy.setOnAction(e -> openStudyModeDialog());

        Button bImp = createIconBtn(I_IMPORT, 15, "Import MP3 / WAV / MIDI");
        bImp.setOnAction(e -> importAudioFile());

        ctrls.getChildren().addAll(btnShuffle, btnPrev, btnPlayPause, btnNext, bStudy, bImp);

        HBox scrub = new HBox(10);
        scrub.setAlignment(Pos.CENTER);
        scrub.setMaxWidth(470);
        lblTimeNow = new Label("0:00");
        lblTimeNow.setFont(Models.Fonts.mono(11));
        lblTimeNow.getStyleClass().add("text-muted");

        scrubSlider = new Slider(0, 100, 0);
        HBox.setHgrow(scrubSlider, Priority.ALWAYS);
        scrubSlider.setCursor(Cursor.HAND);
        wireFilledSlider(scrubSlider);
        scrubSlider.setOnMouseDragged(e -> {
            if (audio.current != null) {
                int preview = (int) Math.round((scrubSlider.getValue() / 100.0) * audio.current.durationSec);
                lblTimeNow.setText(fmt(preview));
            }
        });
        scrubSlider.setOnMouseReleased(e -> {
            if (audio.current != null) {
                int target = (int) Math.round((scrubSlider.getValue() / 100.0) * audio.current.durationSec);
                seekCurrentTrack(target);
            }
        });

        lblTimeTotal = new Label("0:00");
        lblTimeTotal.setFont(Models.Fonts.mono(11));
        lblTimeTotal.getStyleClass().add("text-muted");
        scrub.getChildren().addAll(lblTimeNow, scrubSlider, lblTimeTotal);
        dockCenterBox.getChildren().addAll(ctrls, scrub);

        HBox right = new HBox(8);
        right.setMinWidth(320);
        right.setAlignment(Pos.CENTER_RIGHT);

        lblStudyDock = new Label("25:00");
        lblStudyDock.setFont(Models.Fonts.mono(11));
        lblStudyDock.getStyleClass().add("accent-text");
        studyPauseGlyph = svg(I_PAUSE, 11);
        btnStudyPauseDock = new Button("", studyPauseGlyph);
        btnStudyPauseDock.setCursor(Cursor.HAND);
        btnStudyPauseDock.getStyleClass().add("mini-icon-btn");
        btnStudyPauseDock.setTooltip(new Tooltip("Pause / Resume Study Timer"));
        btnStudyPauseDock.setOnAction(e -> toggleStudyPause());
        Button btnStudyCancelDock = createMiniIconBtn(I_CLOSE, 10, "Cancel Study Mode", this::cancelStudyMode);

        studyDockBox = new HBox(4, lblStudyDock, btnStudyPauseDock, btnStudyCancelDock);
        studyDockBox.setAlignment(Pos.CENTER);
        studyDockBox.getStyleClass().add("timer-pill");
        studyDockBox.setVisible(false);
        studyDockBox.setManaged(false);

        lblSleepDock = new Label();
        lblSleepDock.setFont(Models.Fonts.mono(10.5));
        lblSleepDock.getStyleClass().add("pill-badge");
        lblSleepDock.setCursor(Cursor.HAND);
        lblSleepDock.setTooltip(new Tooltip("Sleep Timer active — click to open Settings"));
        lblSleepDock.setOnMouseClicked(e -> switchTab("Settings"));
        lblSleepDock.setVisible(false);
        lblSleepDock.setManaged(false);

        HBox seedPill = new HBox(5, svg(I_SEED, 13), lblSeedDock = new Label(String.valueOf(seedTokens)));
        seedPill.setAlignment(Pos.CENTER);
        seedPill.setCursor(Cursor.HAND);
        seedPill.getStyleClass().add("seed-pill");
        lblSeedDock.setFont(Models.Fonts.display(12.5));
        lblSeedDock.getStyleClass().add("accent-text");
        ((SVGPath) seedPill.getChildren().get(0)).getStyleClass().add("accent-svg");
        Tooltip.install(seedPill, new Tooltip("Seeds — Finish songs or Study Mode to earn Seeds"));
        seedPill.setOnMouseClicked(e -> switchTab("Settings"));
        hoverAnim(seedPill, 1.06);

        volumeGlyph = svg(I_VOL_ON, 15);
        btnVolume = new Button("", volumeGlyph);
        btnVolume.setCursor(Cursor.HAND);
        btnVolume.getStyleClass().add("icon-btn");
        btnVolume.setTooltip(new Tooltip("Mute / Unmute"));
        btnVolume.setOnAction(e -> {
            muted = !muted;
            audio.setVolume(volume, muted);
            volumeGlyph.setContent(muted || volume == 0 ? I_VOL_MUTE : I_VOL_ON);
        });
        hoverAnim(btnVolume, 1.12);

        volumeSlider = new Slider(0, 1, volume);
        volumeSlider.setPrefWidth(74);
        volumeSlider.setCursor(Cursor.HAND);
        wireFilledSlider(volumeSlider);
        volumeSlider.valueProperty().addListener((o, ov, nv) -> {
            volume = nv.doubleValue();
            if (muted && volume > 0) muted = false;
            audio.setVolume(volume, muted);
            volumeGlyph.setContent(muted || volume == 0 ? I_VOL_MUTE : I_VOL_ON);
        });

        btnQueueToggle = createIconBtn(I_QUEUE, 16, "Queue");
        btnQueueToggle.setOnAction(e -> setRightDrawer(true, "Queue"));

        btnHistoryToggle = createIconBtn(I_HISTORY, 16, "History");
        btnHistoryToggle.setOnAction(e -> setRightDrawer(true, "History"));

        right.getChildren().addAll(studyDockBox, lblSleepDock, seedPill, btnVolume, volumeSlider, btnQueueToggle, btnHistoryToggle);
        dock.getChildren().addAll(dockLeftBox, dockCenterBox, right);
        return dock;
    }

    private void wireFilledSlider(Slider sl) {
        sl.valueProperty().addListener((o, ov, nv) -> updateSliderFill(sl));
        sl.skinProperty().addListener((o, ov, nv) -> Platform.runLater(() -> updateSliderFill(sl)));
    }

    private void updateSliderFill(Slider sl) {
        if (sl == null) return;
        Node track = sl.lookup(".track");
        if (track == null) return;
        double min = sl.getMin(), max = sl.getMax();
        double pct = max > min ? ((sl.getValue() - min) / (max - min)) * 100.0 : 0.0;
        pct = Math.max(0.0, Math.min(100.0, pct));
        String p = String.format(Locale.US, "%.2f%%", pct);
        track.setStyle("-fx-background-color: linear-gradient(to right, " + theme.accent + " 0%, "
            + theme.accent + " " + p + ", " + theme.elevated + " " + p + ", " + theme.elevated
            + " 100%); -fx-pref-height: 4px; -fx-background-radius: 4;");
    }

    // ==================== VIEWS & ROUTING ====================

    private void switchTab(String tab) {
        activeTab = tab;
        int idx = switch (tab) {
            case "Search" -> 1;
            case "Library" -> 2;
            case "Settings" -> 3;
            default -> 0;
        };

        for (Button b : navButtons) {
            b.getStyleClass().remove("nav-btn-active");
            if (tab.equals(b.getUserData())) {
                b.getStyleClass().add("nav-btn-active");
                ScaleTransition pop = new ScaleTransition(Duration.millis(340), b);
                pop.setFromX(0.96); pop.setFromY(0.96); pop.setToX(1); pop.setToY(1);
                pop.setInterpolator(Interpolator.EASE_BOTH);
                pop.play();
            }
        }

        if (idx < 3) {
            navIndicator.setVisible(true);
            TranslateTransition slide = new TranslateTransition(Duration.millis(380), navIndicator);
            slide.setToY(idx * 50 + 9);
            slide.setInterpolator(Interpolator.EASE_BOTH);
            slide.play();
        } else navIndicator.setVisible(false);

        lblSleepSettingsCountdown = null;
        lblSleepSettingsStatus = null;

        Node view = switch (tab) {
            case "Library" -> buildLibraryView();
            case "Settings" -> buildSettingsView();
            default -> openedAlbum != null ? buildAlbumDetailView(openedAlbum) : buildHomeView();
        };

        centerHost.getChildren().setAll(view);
        centerScroll.setVvalue(0);
        updateFloatingSearchVisibility();

        view.setOpacity(0);
        view.setTranslateY(14);
        FadeTransition ft = new FadeTransition(Duration.millis(350), view);
        ft.setToValue(1); ft.setInterpolator(Interpolator.EASE_BOTH);
        TranslateTransition tt = new TranslateTransition(Duration.millis(350), view);
        tt.setToY(0); tt.setInterpolator(Interpolator.EASE_BOTH);
        new ParallelTransition(ft, tt).play();

        refreshDock();
        refreshDrawer();
    }

    private void scrollToHomeSearch() {
        openedAlbum = null;
        if (!activeTab.equals("Home")) switchTab("Home");
        new Timeline(new KeyFrame(Duration.millis(400),
            new KeyValue(centerScroll.vvalueProperty(), 0, Interpolator.EASE_BOTH)
        )).play();
        if (homeSearchField != null) homeSearchField.requestFocus();
    }

    private void updateFloatingSearchVisibility() {
        boolean show = !activeTab.equals("Home") || openedAlbum != null || centerScroll.getVvalue() > 0.08;
        if (show && !btnFloatingSearch.isVisible()) {
            btnFloatingSearch.setVisible(true);
            fadeNode(btnFloatingSearch, 1, 350, null);
        } else if (!show && btnFloatingSearch.isVisible() && btnFloatingSearch.getOpacity() > 0.5) {
            fadeNode(btnFloatingSearch, 0, 320, () -> btnFloatingSearch.setVisible(false));
        }
    }

    // ==================== HOME & ALBUM VIEWS ====================

    private VBox buildHomeView() {
        VBox page = new VBox(20);

        HBox searchBar = new HBox(10, svg(I_SEARCH, 16), homeSearchField = new TextField(homeQuery));
        searchBar.setAlignment(Pos.CENTER_LEFT);
        searchBar.setPadding(new Insets(4, 16, 4, 16));
        searchBar.getStyleClass().add("search-bar-box");
        homeSearchField.setPromptText("Search tracks, artists, genres, or type 'uploaded'...");
        homeSearchField.setFont(Models.Fonts.ui(14, false));
        homeSearchField.getStyleClass().add("search-input-clean");
        HBox.setHgrow(homeSearchField, Priority.ALWAYS);
        homeSearchField.textProperty().addListener((o, ov, nv) -> {
            homeQuery = nv.trim();
            populateHomeContent();
        });

        homeContentBox = new VBox(26);
        populateHomeContent();
        page.getChildren().addAll(searchBar, homeContentBox);
        return page;
    }

    private void populateHomeContent() {
        if (homeContentBox == null) return;
        homeContentBox.getChildren().clear();

        if (audio.current != null && homeQuery.isEmpty()) {
            homeContentBox.getChildren().add(buildNowPlayingBanner(audio.current));
        } else {
            visualizerCanvas = null;
        }

        if (!homeQuery.isEmpty()) {
            Label resHdr = new Label("Search Results");
            resHdr.setFont(Models.Fonts.display(22));
            resHdr.getStyleClass().add("text-primary");

            DS.DynamicTrackArray matches = searchTrie.autocomplete(homeQuery);
            VBox list = new VBox(6);
            for (int i = 0; i < matches.size(); i++) {
                list.getChildren().add(trackRow(i + 1, matches.get(i), false, null));
            }
            if (matches.size() == 0) list.getChildren().add(mutedLbl("No matching tracks."));
            homeContentBox.getChildren().addAll(resHdr, list);
            return;
        }

        // ==================== SECTION 1: ALBUMS ====================
        VBox albumsSection = new VBox(14);
        HBox albumHeader = new HBox(10);
        albumHeader.setAlignment(Pos.CENTER_LEFT);

        Label secAlbums = new Label("Albums");
        secAlbums.setFont(Models.Fonts.display(24));
        secAlbums.getStyleClass().add("text-primary");

        Region spAlbums = new Region();
        HBox.setHgrow(spAlbums, Priority.ALWAYS);

        FlowPane genrePills = new FlowPane(8, 8);
        genrePills.setAlignment(Pos.CENTER_RIGHT);
        List<String> availableGenres = getAvailableGenres();
        if (!availableGenres.contains(activeGenre)) activeGenre = "All";
        for (String g : availableGenres) {
            Button p = pillBtn(g, () -> { activeGenre = g; switchTab("Home"); });
            if (g.equals(activeGenre)) p.getStyleClass().add("pill-active");
            genrePills.getChildren().add(p);
        }
        albumHeader.getChildren().addAll(secAlbums, spAlbums, genrePills);

        FlowPane albumGrid = new FlowPane(18, 18);
        int visibleAlbums = 0;
        for (Models.Album a : albums) {
            if (!activeGenre.equals("All") && !albumMatchesGenre(a, activeGenre)) continue;
            albumGrid.getChildren().add(albumCard(a));
            visibleAlbums++;
        }
        if (visibleAlbums == 0) {
            albumGrid.getChildren().add(mutedLbl("No albums in this genre."));
        }
        albumsSection.getChildren().addAll(albumHeader, albumGrid);

        // ==================== SECTION 2: INDIVIDUAL SONGS (MIXED WITH UPLOADED) ====================
        VBox songsSection = new VBox(14);
        List<Models.Track> individualSongs = buildMixedIndividualSongs(activeGenre);
        long uploadedCount = individualSongs.stream().filter(t -> t.isCustom).count();

        HBox songsHeader = new HBox(12);
        songsHeader.setAlignment(Pos.CENTER_LEFT);

        Label secSongs = new Label("Individual Songs");
        secSongs.setFont(Models.Fonts.display(22));
        secSongs.getStyleClass().add("text-primary");

        String countText = uploadedCount > 0
            ? individualSongs.size() + " tracks  •  " + uploadedCount + " uploaded"
            : individualSongs.size() + " tracks";
        Label lblSongCount = new Label(countText);
        lblSongCount.setFont(Models.Fonts.mono(11.5));
        lblSongCount.getStyleClass().add("accent-text");

        Region spSongs = new Region();
        HBox.setHgrow(spSongs, Priority.ALWAYS);

        Button btnUploadSong = ghostBtn("Upload Song", this::importAudioFile);
        songsHeader.getChildren().addAll(secSongs, lblSongCount, spSongs, btnUploadSong);

        VBox songsCard = new VBox(6);
        songsCard.setPadding(new Insets(12));
        songsCard.getStyleClass().add("surface-card");

        if (individualSongs.isEmpty()) {
            songsCard.getChildren().add(mutedLbl("No individual or uploaded songs in this genre."));
        } else {
            for (int i = 0; i < individualSongs.size(); i++) {
                final int idx = i;
                Models.Track t = individualSongs.get(i);
                songsCard.getChildren().add(trackRow(i + 1, t, false, () -> loadAndPlayIndividualSongs(individualSongs, idx)));
            }
        }

        songsSection.getChildren().addAll(songsHeader, songsCard);
        homeContentBox.getChildren().addAll(albumsSection, songsSection);
    }

    private List<Models.Track> buildMixedIndividualSongs(String genreFilter) {
        List<Models.Track> builtIn = new ArrayList<>();
        List<Models.Track> uploaded = new ArrayList<>();

        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            if (!genreFilter.equals("All") && (t.genre == null || !t.genre.equalsIgnoreCase(genreFilter))) continue;
            if (t.isCustom) uploaded.add(t);
            else builtIn.add(t);
        }

        List<Models.Track> mixed = new ArrayList<>(builtIn);
        for (int i = 0; i < uploaded.size(); i++) {
            int insertPos = Math.min(2 + i * 3, mixed.size());
            mixed.add(insertPos, uploaded.get(i));
        }
        return mixed;
    }

    private void loadAndPlayIndividualSongs(List<Models.Track> tracks, int startIdx) {
        if (tracks == null || tracks.isEmpty()) return;
        Models.Track chosen = tracks.get(Math.max(0, Math.min(startIdx, tracks.size() - 1)));
        boolean isReplaySame = audio.current == chosen;
        mainPlaylist.clear();
        for (Models.Track t : tracks) mainPlaylist.insertAtTail(t);
        startTrack(chosen, isReplaySame);
        refreshCurrentView();
    }

    private boolean albumMatchesGenre(Models.Album a, String g) {
        if (a.genre != null && a.genre.equalsIgnoreCase(g)) return true;
        for (Models.Track t : a.tracks) {
            if (t.genre != null && t.genre.equalsIgnoreCase(g)) return true;
        }
        return false;
    }

    private VBox albumCard(Models.Album a) {
        VBox card = new VBox(10);
        card.setPrefWidth(212);
        card.setPadding(new Insets(14));
        card.getStyleClass().add("album-card");
        card.setCursor(Cursor.HAND);

        StackPane cover = artTile(184, a.artA, a.artB, a.coverPath);
        Label title = new Label(a.title);
        title.setFont(Models.Fonts.display(14.5));
        title.getStyleClass().add("text-primary");
        title.setWrapText(true);

        Label artist = new Label(a.artist);
        artist.setFont(Models.Fonts.ui(12, false));
        artist.getStyleClass().add("text-muted");

        Label meta = new Label(a.tracks.length + " tracks  •  " + a.totalDuration());
        meta.setFont(Models.Fonts.mono(10.5));
        meta.getStyleClass().add("accent-text");

        card.getChildren().addAll(cover, title, artist, meta);
        hoverAnim(card, 1.03);
        card.setOnMouseClicked(e -> {
            openedAlbum = a;
            switchTab("Home");
        });
        return card;
    }

    private VBox buildAlbumDetailView(Models.Album a) {
        VBox page = new VBox(20);

        Button back = new Button("Albums", svg(I_BACK, 15));
        back.setGraphicTextGap(8);
        back.setFont(Models.Fonts.ui(13, true));
        back.setCursor(Cursor.HAND);
        back.getStyleClass().add("ghost-btn");
        back.setOnAction(e -> { openedAlbum = null; switchTab("Home"); });
        hoverAnim(back, 1.04);

        HBox hero = new HBox(22);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.setPadding(new Insets(22));
        hero.getStyleClass().add("hero-card");

        StackPane art = artTile(132, a.artA, a.artB, a.coverPath);
        Label badge = new Label(a.genre.toUpperCase() + "  •  " + a.year);
        badge.setFont(Models.Fonts.mono(11));
        badge.getStyleClass().add("accent-text");
        Label title = new Label(a.title);
        title.setFont(Models.Fonts.display(28));
        title.getStyleClass().add("text-primary");
        Label sub = new Label(a.artist + "  —  " + a.tracks.length + " tracks, " + a.totalDuration());
        sub.setFont(Models.Fonts.serif(15));
        sub.getStyleClass().add("text-muted");

        HBox btns = new HBox(10,
            accentBtn("Play Album", () -> loadAndPlayAlbum(a, 0)),
            ghostBtn("Queue Album", () -> {
                for (Models.Track t : a.tracks) playNextQueue.enqueue(t);
                toast("Queued " + a.title);
                refreshDrawer();
            }),
            ghostBtn("Upload Cover", () -> {
                String path = chooseAndSaveAlbumCover(stage, a.title);
                if (path != null) {
                    a.coverPath = path;
                    for (Models.Track t : a.tracks) t.coverPath = path;
                    saveState();
                    toast("Updated cover for " + a.title);
                    switchTab("Home");
                }
            })
        );
        btns.setPadding(new Insets(8, 0, 0, 0));

        VBox info = new VBox(6, badge, title, sub, btns);
        hero.getChildren().addAll(art, info);

        VBox tracks = new VBox(6);
        for (int i = 0; i < a.tracks.length; i++) {
            final int idx = i;
            tracks.getChildren().add(trackRow(i + 1, a.tracks[i], false, () -> loadAndPlayAlbum(a, idx)));
        }

        page.getChildren().addAll(back, hero, tracks);
        return page;
    }

    private VBox buildNowPlayingBanner(Models.Track c) {
        VBox hero = new VBox(12);
        hero.getStyleClass().add("hero-card");
        hero.setPadding(new Insets(18, 22, 16, 22));

        HBox top = new HBox(16);
        top.setAlignment(Pos.CENTER_LEFT);
        StackPane art = artTile(70, c.artA, c.artB, c.coverPath);
        VBox tx = new VBox(3);
        Label tag = new Label("NOW PLAYING  •  " + c.genre.toUpperCase());
        tag.setFont(Models.Fonts.mono(10.5));
        tag.getStyleClass().add("accent-text");
        Label ti = new Label(c.title);
        ti.setFont(Models.Fonts.display(20));
        ti.getStyleClass().add("text-primary");
        Label ar = new Label(c.artist + "  —  +1 Seed when finished uninterrupted");
        ar.setFont(Models.Fonts.serif(13.5));
        ar.getStyleClass().add("text-muted");
        tx.getChildren().addAll(tag, ti, ar);
        HBox.setHgrow(tx, Priority.ALWAYS);

        HBox acts = new HBox(8,
            accentBtn(isPlaying ? "Pause" : "Resume", this::togglePlay),
            ghostBtn("Save to Playlist", () -> promptSaveTrackToPlaylist(c))
        );
        top.getChildren().addAll(art, tx, acts);

        visualizerCanvas = new Canvas(640, 40);
        hero.getChildren().addAll(top, visualizerCanvas);
        return hero;
    }

    // ==================== PLAYLIST PAGE ====================

    private VBox buildLibraryView() {
        VBox page = new VBox(20);

        if (selectedPlaylist != null && !userPlaylists.contains(selectedPlaylist)) {
            selectedPlaylist = userPlaylists.isEmpty() ? null : userPlaylists.get(0);
        } else if (selectedPlaylist == null && !userPlaylists.isEmpty()) {
            selectedPlaylist = userPlaylists.get(0);
        }

        HBox hdr = new HBox(10);
        hdr.setAlignment(Pos.CENTER_LEFT);
        Label h = new Label("Playlist");
        h.setFont(Models.Fonts.display(26));
        h.getStyleClass().add("text-primary");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button btnAddTrack = ghostBtn("Add Track", () -> {
            if (selectedPlaylist == null) { toast("Create or select a playlist first"); return; }
            openAddTrackToPlaylistDialog(selectedPlaylist);
        });
        Button btnNewPl = accentBtn("New Playlist", this::promptNewPlaylist);
        hdr.getChildren().addAll(h, sp, btnAddTrack, btnNewPl);

        FlowPane cards = new FlowPane(12, 12);
        if (userPlaylists.isEmpty()) {
            cards.getChildren().add(mutedLbl("No playlists yet. Click 'New Playlist' to create one."));
        } else {
            for (Models.Playlist pl : userPlaylists) {
                boolean isSel = pl == selectedPlaylist;
                VBox card = new VBox(5);
                card.getStyleClass().add(isSel ? "playlist-card-selected" : "surface-card");
                card.setPadding(new Insets(14, 18, 14, 18));
                card.setPrefWidth(220);
                card.setCursor(Cursor.HAND);

                HBox cardTop = new HBox(6);
                cardTop.setAlignment(Pos.CENTER_LEFT);
                Label n = new Label(pl.name);
                n.setFont(Models.Fonts.display(14.5));
                n.getStyleClass().add(isSel ? "accent-text" : "text-primary");
                Region csp = new Region(); HBox.setHgrow(csp, Priority.ALWAYS);
                Button delPl = createMiniIconBtn(I_CLOSE, 10, "Delete Playlist", () -> {
                    userPlaylists.remove(pl);
                    if (selectedPlaylist == pl) selectedPlaylist = userPlaylists.isEmpty() ? null : userPlaylists.get(0);
                    saveState();
                    toast("Deleted playlist '" + pl.name + "'");
                    switchTab("Library");
                });
                cardTop.getChildren().addAll(n, csp, delPl);

                Label m = new Label(pl.countLabel());
                m.setFont(Models.Fonts.ui(12, false));
                m.getStyleClass().add("text-muted");

                card.getChildren().addAll(cardTop, m);
                card.setOnMouseClicked(e -> {
                    if (isClickInsideButton(e.getTarget())) return;
                    selectedPlaylist = pl;
                    switchTab("Library");
                });
                hoverAnim(card, 1.03);
                cards.getChildren().add(card);
            }
        }

        VBox playlistSection = new VBox(12);
        if (selectedPlaylist != null) {
            Models.Playlist pl = selectedPlaylist;
            HBox subHdr = new HBox(10);
            subHdr.setAlignment(Pos.CENTER_LEFT);
            subHdr.setPadding(new Insets(4, 0, 2, 0));

            VBox titleBox = new VBox(2);
            Label plTitle = new Label(pl.name);
            plTitle.setFont(Models.Fonts.display(20));
            plTitle.getStyleClass().add("text-primary");
            Label plCount = new Label(pl.countLabel());
            plCount.setFont(Models.Fonts.mono(11.5));
            plCount.getStyleClass().add("accent-text");
            titleBox.getChildren().addAll(plTitle, plCount);

            Region sp2 = new Region(); HBox.setHgrow(sp2, Priority.ALWAYS);
            Button btnPlayPl = accentBtn("Play", () -> {
                if (pl.tracks.size() == 0) { toast("Playlist is empty"); return; }
                loadAndPlayPlaylist(pl, 0);
            });
            Button btnAddInline = createIconBtn(I_PLUS, 15, "Add Track to " + pl.name);
            btnAddInline.setOnAction(e -> openAddTrackToPlaylistDialog(pl));

            subHdr.getChildren().addAll(titleBox, sp2, btnAddInline, btnPlayPl);
            playlistSection.getChildren().add(subHdr);

            if (pl.tracks.size() == 0) {
                VBox emptyBox = new VBox(10);
                emptyBox.setAlignment(Pos.CENTER);
                emptyBox.setPadding(new Insets(38, 20, 38, 20));
                emptyBox.getStyleClass().add("surface-card");
                Label eTitle = new Label("No tracks yet");
                eTitle.setFont(Models.Fonts.display(16));
                eTitle.getStyleClass().add("text-primary");
                Label eSub = new Label("Add songs to '" + pl.name + "' without affecting your other playlists.");
                eSub.setFont(Models.Fonts.ui(12.5, false));
                eSub.getStyleClass().add("text-muted");
                emptyBox.getChildren().addAll(eTitle, eSub, accentBtn("Add Track", () -> openAddTrackToPlaylistDialog(pl)));
                playlistSection.getChildren().add(emptyBox);
            } else {
                VBox rows = new VBox(6);
                for (int i = 0; i < pl.tracks.size(); i++) {
                    final int trackIdx = i;
                    Models.Track t = pl.tracks.get(i);
                    rows.getChildren().add(playlistTrackRow(i + 1, t, pl, trackIdx));
                }
                playlistSection.getChildren().add(rows);
            }
        }

        page.getChildren().addAll(hdr, cards, playlistSection);
        return page;
    }

    private HBox playlistTrackRow(int displayIdx, Models.Track t, Models.Playlist pl, int trackIdx) {
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(9, 12, 9, 12));
        row.setCursor(Cursor.HAND);
        boolean active = audio.current != null && audio.current == t;
        row.getStyleClass().add(active ? "track-row-active" : "track-row");

        Label num = new Label(active && isPlaying ? "▶" : String.format("%02d", displayIdx));
        num.setPrefWidth(24);
        num.setFont(Models.Fonts.mono(11.5));
        num.getStyleClass().add(active ? "accent-text" : "text-muted");

        VBox info = new VBox(1);
        Label ti = new Label(t.title);
        ti.setFont(Models.Fonts.ui(13.5, true));
        ti.getStyleClass().add(active ? "accent-text" : "text-primary");
        Label ar = new Label(t.artist);
        ar.setFont(Models.Fonts.ui(11.5, false));
        ar.getStyleClass().add("text-muted");
        info.getChildren().addAll(ti, ar);
        HBox.setHgrow(info, Priority.ALWAYS);

        Label gen = new Label(t.isCustom ? "Uploaded • " + t.genre : t.genre);
        gen.setFont(Models.Fonts.mono(10));
        gen.getStyleClass().add("pill-badge");

        Label dur = new Label(t.formattedDuration());
        dur.setFont(Models.Fonts.mono(11.5));
        dur.getStyleClass().add("text-muted");

        Button moreBtn = buildTrackMenuButton(t, pl, trackIdx);

        row.setOnMouseClicked(e -> {
            if (isClickInsideButton(e.getTarget())) return;
            loadAndPlayPlaylist(pl, trackIdx);
        });
        hoverAnim(row, 1.01);
        row.getChildren().addAll(num, artTile(36, t.artA, t.artB, t.coverPath), info, gen, dur, moreBtn);
        return row;
    }

    // ==================== SETTINGS VIEW ====================

    private VBox buildSettingsView() {
        VBox page = new VBox(22);
        Label h = new Label("Settings");
        h.setFont(Models.Fonts.display(26));
        h.getStyleClass().add("text-primary");

        VBox sleepCard = buildSleepTimerCard();

        HBox quick = new HBox(10,
            accentBtn(studyActive ? "Study Mode Active" : "Open Study Mode", this::openStudyModeDialog),
            ghostBtn("Hummingbird Mode (Import MP3 / WAV / MIDI)", this::importAudioFile)
        );

        VBox skinsBox = new VBox(10);
        Label sk = new Label("Skins & Seeds");
        sk.setFont(Models.Fonts.display(18));
        sk.getStyleClass().add("text-primary");
        Label sub = new Label("Finish any song uninterrupted (+1 Seed) or complete Study Mode sessions to unlock custom skins.");
        sub.setFont(Models.Fonts.serif(14));
        sub.getStyleClass().add("text-muted");

        VBox cards = new VBox(10);
        for (Models.Theme th : themes) {
            boolean isCafe = "Cafe".equals(th.name);
            Models.Theme displayTheme = isCafe ? resolveCafeTheme() : th;
            boolean active = isCafe ? isCafeActive() : (th == theme);

            HBox card = new HBox(16);
            card.setAlignment(Pos.CENTER_LEFT);
            card.setPadding(new Insets(14, 18, 14, 18));
            card.getStyleClass().add("surface-card");

            HBox sw = new HBox(-5);
            for (String hex : new String[]{displayTheme.deep, displayTheme.canvas, displayTheme.surface, displayTheme.accent, displayTheme.text}) {
                Circle c = new Circle(10, Color.web(hex));
                c.setStroke(Color.web("#FFFFFF", 0.25));
                sw.getChildren().add(c);
            }

            VBox info = new VBox(2);
            String titleText = isCafe
                ? (cafeLightMode ? "Cafe • Oat Cream (Light)" : "Cafe • Dark Roast (Dark)")
                : th.name;
            Label nm = new Label(titleText + (active ? "  •  Active" : ""));
            nm.setFont(Models.Fonts.display(14.5));
            nm.getStyleClass().add(active ? "accent-text" : "text-primary");
            Label ds = new Label(th.sub);
            ds.setFont(Models.Fonts.ui(12, false));
            ds.getStyleClass().add("text-muted");
            info.getChildren().addAll(nm, ds);
            HBox.setHgrow(info, Priority.ALWAYS);

            HBox rightBtns = new HBox(8);
            rightBtns.setAlignment(Pos.CENTER_RIGHT);

            if (isCafe && th.unlocked) {
                Button modeToggle = pillBtn(cafeLightMode ? "Switch to Dark" : "Switch to Light", () -> {
                    cafeLightMode = !cafeLightMode;
                    theme = resolveCafeTheme();
                    saveState();
                    applyTheme();
                    toast(cafeLightMode ? "Cafe switched to Oat Cream (Light)" : "Cafe switched to Dark Roast");
                    switchTab("Settings");
                });
                rightBtns.getChildren().add(modeToggle);
            }

            Button act;
            if (active) {
            act = ghostBtn("Active", () -> {});
            act.setDisable(true);
            act.setStyle("-fx-border-color:" + theme.accent + ";-fx-text-fill:" + theme.accent + ";-fx-opacity:0.85;");
            } else if (th.unlocked || th.cost <= 0) {
            act = accentBtn("Apply", () -> {
            th.unlocked = true;
            theme = isCafe ? resolveCafeTheme() : th;
            saveState();
            applyTheme();
            toast("Applied " + theme.name);
            switchTab("Settings");
        });
            } else {
             act = ghostBtn("Unlock • " + th.cost + " Seeds", () -> {
              if (seedTokens >= th.cost) {
              seedTokens -= th.cost;
              th.unlocked = true;
                theme = isCafe ? resolveCafeTheme() : th;
             saveState();
                applyTheme();
             toast("Unlocked " + th.name);
              switchTab("Settings");
            } else toast("Need " + th.cost + " Seeds");
        });
    }

            rightBtns.getChildren().add(act);
            card.getChildren().addAll(sw, info, rightBtns);
            hoverAnim(card, 1.015);
            cards.getChildren().add(card);
        }
        skinsBox.getChildren().addAll(sk, sub, cards);

        VBox devBox = buildDeveloperModeSection(() -> switchTab("Settings"));
        page.getChildren().addAll(h, sleepCard, quick, skinsBox, devBox);
        return page;
    }

    private VBox buildDeveloperModeSection(Runnable onStateChanged) {
        VBox section = new VBox(12);
        section.setPadding(new Insets(18, 22, 18, 22));
        section.getStyleClass().add("surface-card");

        Label title = new Label("Developer Mode");
        title.setFont(Models.Fonts.display(17));
        title.getStyleClass().add("accent-text");

        if (!devModeUnlocked) {
            Label hint = new Label("Enter the developer passkey to unlock testing tools.");
            hint.setFont(Models.Fonts.ui(12.5, false));
            hint.getStyleClass().add("text-muted");

            PasswordField passField = new PasswordField();
            passField.setPromptText("Enter passkey...");
            passField.setFont(Models.Fonts.ui(13.5, false));
            passField.getStyleClass().add("modal-input");
            HBox.setHgrow(passField, Priority.ALWAYS);

            Label errLbl = new Label();
            errLbl.setFont(Models.Fonts.ui(12, true));
            errLbl.getStyleClass().add("error-text");
            errLbl.setVisible(false);
            errLbl.setManaged(false);

            Runnable tryUnlock = () -> {
                if ("cissteam".equals(passField.getText().trim())) {
                    devModeUnlocked = true;
                    toast("Developer Mode unlocked");
                    onStateChanged.run();
                } else {
                    errLbl.setText("Invalid passkey.");
                    errLbl.setVisible(true);
                    errLbl.setManaged(true);
                    passField.clear();
                }
            };

            Button unlockBtn = accentBtn("Unlock", tryUnlock);
            passField.setOnAction(e -> tryUnlock.run());

            HBox row = new HBox(10, passField, unlockBtn);
            row.setAlignment(Pos.CENTER_LEFT);
            section.getChildren().addAll(title, hint, row, errLbl);
            return section;
        }

        TextField customSeedsField = new TextField();
        customSeedsField.setPromptText("Amount");
        customSeedsField.setPrefWidth(96);
        customSeedsField.setFont(Models.Fonts.mono(13));
        customSeedsField.getStyleClass().add("modal-input");

        FlowPane seedRow = new FlowPane(8, 8,
            devBtn("+10 Seeds", () -> { seedTokens += 10; saveState(); refreshDock(); toast("+10 Seeds (" + seedTokens + ")"); }),
            devBtn("+100 Seeds", () -> { seedTokens += 100; saveState(); refreshDock(); toast("+100 Seeds (" + seedTokens + ")"); }),
            devBtn("+1,000 Seeds", () -> { seedTokens += 1000; saveState(); refreshDock(); toast("+1,000 Seeds (" + seedTokens + ")"); }),
            customSeedsField,
            devBtn("Add Custom", () -> {
                int amt = parseStrictInt(customSeedsField.getText(), -1);
                if (amt > 0) {
                    seedTokens += amt;
                    customSeedsField.clear();
                    saveState(); refreshDock();
                    toast("+" + amt + " Seeds (" + seedTokens + ")");
                } else toast("Enter a positive whole number");
            }),
            devBtn("Reset Seeds (0)", () -> { seedTokens = 0; saveState(); refreshDock(); toast("Seeds reset to 0"); })
        );
        seedRow.setAlignment(Pos.CENTER_LEFT);

        FlowPane utilRow = new FlowPane(8, 8,
            devBtn("Unlock All Themes", () -> {
                for (Models.Theme th : themes) th.unlocked = true;
                saveState(); toast("All themes unlocked"); onStateChanged.run();
            }),
            devBtn("Reset Free Themes", () -> {
                for (Models.Theme th : themes) th.unlocked = (th.cost == 0);
                if (!theme.unlocked) { theme = themes[0]; applyTheme(); }
                saveState(); toast("Reset to free themes"); onStateChanged.run();
            }),
            devBtn("Seek Song to -5s", () -> {
                if (audio.current == null) { toast("No track loaded"); return; }
                int target = Math.max(0, audio.current.durationSec - 5);
                elapsedSec = target;
                audio.seek(target);
                refreshDock();
                toast("Jumped to 5s before end");
            }),
            devBtn("Study Timer -> 3s", () -> {
                if (!studyActive) { toast("Start Study Mode first"); return; }
                studyPaused = false;
                studyEndEpochMs = System.currentTimeMillis() + 3000L;
                refreshDock();
                toast("Study timer set to 3s");
            }),
            devBtn("Sleep Timer -> 3s", () -> {
                if (!sleepActive) { toast("Start Sleep Timer first"); return; }
                sleepEndEpochMs = System.currentTimeMillis() + 3000L;
                refreshDock();
                toast("Sleep timer set to 3s");
            }),
            
            devBtn("DSA Inspector", this::openDsaInspectorDialog),
        
            devBtn("Dump State to Console", () -> {
                System.out.println("[DEV] Seeds=" + seedTokens
                    + " | Theme=" + theme.name
                    + " | Current=" + (audio.current != null ? audio.current.title : "null")
                    + " | SeedEligible=" + sessionSeedEligible
                    + " | Playlists=" + userPlaylists.size());
                toast("State logged to console");
            }),
            devBtn("Lock Dev Mode", () -> {
                devModeUnlocked = false;
                toast("Developer Mode locked");
                onStateChanged.run();
            })
        );

        section.getChildren().addAll(
            title,
            sectionLbl("Seeds"), seedRow,
            sectionLbl("Testing Utilities"), utilRow
        );
        return section;
    }

    private Button devBtn(String label, Runnable action) {
        Button b = new Button(label);
        b.setFont(Models.Fonts.ui(12, true));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("ghost-btn");
        b.setOnAction(e -> action.run());
        hoverAnim(b, 1.03);
        return b;
    }
    private void openDsaInspectorDialog() {
        ThemedDialog dlg = new ThemedDialog(
            "DSA Inspector",
            "Live view of underlying data structures (Developer Mode only).",
            760
        );

        String[] modes = { "DLL", "Queue", "Stack", "Array", "Trie" };
        String[] activeMode = { "DLL" };
        Map<String, Button> tabButtons = new LinkedHashMap<>();

        HBox tabBar = new HBox(8);
        tabBar.setAlignment(Pos.CENTER_LEFT);

        TextField trieInput = new TextField();
        trieInput.setPromptText("Type a prefix to query TrackTrie (title, artist, genre, or 'uploaded')...");
        trieInput.setFont(Models.Fonts.ui(13, false));
        trieInput.getStyleClass().add("modal-input");
        VBox trieWrap = new VBox(trieInput);
        trieWrap.setVisible(false);
        trieWrap.setManaged(false);

        VBox content = new VBox(10);
        ScrollPane sc = new ScrollPane(content);
        sc.setFitToWidth(true);
        sc.setPrefHeight(390);
        sc.setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        Runnable[] rerenderRef = new Runnable[1];
        rerenderRef[0] = () -> {
            String m = activeMode[0];
            for (Map.Entry<String, Button> entry : tabButtons.entrySet()) {
                entry.getValue().getStyleClass().remove("pill-active");
                if (entry.getKey().equals(m)) entry.getValue().getStyleClass().add("pill-active");
            }
            boolean isTrie = "Trie".equals(m);
            trieWrap.setVisible(isTrie);
            trieWrap.setManaged(isTrie);
            renderDsaContent(m, content, trieInput.getText().trim(), rerenderRef[0]);
            if (isTrie) Platform.runLater(trieInput::requestFocus);
        };

        for (String m : modes) {
            Button b = pillBtn(m, () -> {
                activeMode[0] = m;
                rerenderRef[0].run();
            });
            tabButtons.put(m, b);
            tabBar.getChildren().add(b);
        }

        trieInput.textProperty().addListener((o, ov, nv) -> {
            if ("Trie".equals(activeMode[0])) {
                renderDsaContent("Trie", content, nv.trim(), rerenderRef[0]);
            }
        });

        HBox footer = new HBox(10,
            ghostBtn("Refresh", () -> rerenderRef[0].run()),
            accentBtn("Close", this::closeModal)
        );
        footer.setAlignment(Pos.CENTER_RIGHT);

        dlg.body.getChildren().addAll(tabBar, trieWrap, sc, footer);
        rerenderRef[0].run();
        dlg.show(null);
    }

    private void renderDsaContent(String mode, VBox content, String triePrefix, Runnable rerender) {
        content.getChildren().clear();

        switch (mode) {
            case "DLL" -> {
                String headTxt = mainPlaylist.head != null ? mainPlaylist.head.data.title : "null";
                String currTxt = mainPlaylist.current != null ? mainPlaylist.current.data.title : "null";
                String tailTxt = mainPlaylist.tail != null ? mainPlaylist.tail.data.title : "null";

                FlowPane stats = new FlowPane(8, 8,
                    dsaStatChip("Size", String.valueOf(mainPlaylist.size)),
                    dsaStatChip("Head", headTxt),
                    dsaStatChip("Current", currTxt),
                    dsaStatChip("Tail", tailTxt)
                );

                HBox actions = new HBox(8,
                    ghostBtn("Ptr Prev", () -> { mainPlaylist.movePrev(); refreshDrawer(); rerender.run(); }),
                    ghostBtn("Ptr Next", () -> { mainPlaylist.moveNext(); refreshDrawer(); rerender.run(); }),
                    ghostBtn("Shuffle", () -> { mainPlaylist.shuffle(); refreshDrawer(); rerender.run(); }),
                    ghostBtn("Clear", () -> { mainPlaylist.clear(); refreshDrawer(); rerender.run(); })
                );

                content.getChildren().addAll(stats, actions, sectionLbl("Nodes (Head -> Tail)"));
                if (mainPlaylist.head == null) {
                    content.getChildren().add(mutedLbl("DoublyLinkedList is empty."));
                } else {
                    int idx = 0;
                    for (DS.DoublyLinkedList.Node c = mainPlaylist.head; c != null; c = c.next) {
                        HBox row = new HBox(10);
                        row.setAlignment(Pos.CENTER_LEFT);
                        row.setPadding(new Insets(8, 12, 8, 12));
                        row.getStyleClass().add(c == mainPlaylist.current ? "track-row-active" : "surface-card");

                        Label ix = new Label(String.format("[%02d]", idx++));
                        ix.setFont(Models.Fonts.mono(11));
                        ix.getStyleClass().add("text-muted");

                        VBox tx = new VBox(2);
                        HBox.setHgrow(tx, Priority.ALWAYS);
                        Label ti = new Label(c.data.title + "  —  " + c.data.artist);
                        ti.setFont(Models.Fonts.ui(12.5, true));
                        ti.getStyleClass().add(c == mainPlaylist.current ? "accent-text" : "text-primary");
                        String prevId = c.prev != null ? (c.prev.data.id != null ? c.prev.data.id : c.prev.data.title) : "null";
                        String nextId = c.next != null ? (c.next.data.id != null ? c.next.data.id : c.next.data.title) : "null";
                        Label links = new Label("id=" + c.data.id + "  |  prev -> " + prevId + "  |  next -> " + nextId);
                        links.setFont(Models.Fonts.mono(10.5));
                        links.getStyleClass().add("text-muted");
                        tx.getChildren().addAll(ti, links);

                        HBox tags = new HBox(4);
                        tags.setAlignment(Pos.CENTER_RIGHT);
                        if (c == mainPlaylist.head) tags.getChildren().add(dsaBadge("HEAD"));
                        if (c == mainPlaylist.current) tags.getChildren().add(dsaBadge("CURR"));
                        if (c == mainPlaylist.tail) tags.getChildren().add(dsaBadge("TAIL"));

                        row.getChildren().addAll(ix, tx, tags);
                        content.getChildren().add(row);
                    }
                }
            }
            case "Queue" -> {
                Models.Track top = playNextQueue.peek();
                FlowPane stats = new FlowPane(8, 8,
                    dsaStatChip("Size / Cap", playNextQueue.size() + " / 24"),
                    dsaStatChip("Empty / Full", playNextQueue.isEmpty() + " / " + playNextQueue.isFull()),
                    dsaStatChip("Front (Peek)", top != null ? top.title : "null")
                );

                HBox actions = new HBox(8,
                    ghostBtn("Enqueue Current", () -> {
                        if (audio.current == null) toast("No track playing");
                        else if (playNextQueue.enqueue(audio.current)) toast("Enqueued " + audio.current.title);
                        else toast("Queue is full");
                        refreshDrawer();
                        rerender.run();
                    }),
                    ghostBtn("Dequeue Front", () -> {
                        Models.Track rem = playNextQueue.dequeue();
                        toast(rem != null ? "Dequeued '" + rem.title + "'" : "Queue is empty");
                        refreshDrawer();
                        rerender.run();
                    }),
                    ghostBtn("Clear", () -> {
                        playNextQueue.clear();
                        refreshDrawer();
                        rerender.run();
                    })
                );

                content.getChildren().addAll(stats, actions, sectionLbl("FIFO Buffer (Front -> Rear)"));
                Models.Track[] q = playNextQueue.toArray();
                if (q.length == 0) {
                    content.getChildren().add(mutedLbl("TrackQueue is empty."));
                } else {
                    for (int i = 0; i < q.length; i++) {
                        content.getChildren().add(dsaTrackLine(i, q[i], i == 0 ? "FRONT" : (i == q.length - 1 ? "REAR" : null)));
                    }
                }
            }
            case "Stack" -> {
                Models.Track top = historyStack.peek();
                FlowPane stats = new FlowPane(8, 8,
                    dsaStatChip("Size / Cap", historyStack.size() + " / 32"),
                    dsaStatChip("Empty / Full", historyStack.isEmpty() + " / " + historyStack.isFull()),
                    dsaStatChip("Top (Peek)", top != null ? top.title : "null")
                );

                HBox actions = new HBox(8,
                    ghostBtn("Push Current", () -> {
                        if (audio.current == null) { toast("No track playing"); return; }
                        historyStack.push(audio.current);
                        toast("Pushed '" + audio.current.title + "'");
                        refreshDrawer();
                        rerender.run();
                    }),
                    ghostBtn("Pop Top", () -> {
                        Models.Track rem = historyStack.pop();
                        toast(rem != null ? "Popped '" + rem.title + "'" : "Stack is empty");
                        refreshDrawer();
                        rerender.run();
                    })
                );

                content.getChildren().addAll(stats, actions, sectionLbl("LIFO Entries (Top -> Bottom)"));
                Models.Track[] h = historyStack.toArrayTopFirst();
                if (h.length == 0) {
                    content.getChildren().add(mutedLbl("HistoryStack is empty."));
                } else {
                    for (int i = 0; i < h.length; i++) {
                        content.getChildren().add(dsaTrackLine(i, h[i], i == 0 ? "TOP" : null));
                    }
                }
            }
            case "Array" -> {
                int customCount = 0;
                for (int i = 0; i < catalog.size(); i++) {
                    if (catalog.get(i).isCustom) customCount++;
                }
                FlowPane stats = new FlowPane(8, 8,
                    dsaStatChip("Catalog Size", String.valueOf(catalog.size())),
                    dsaStatChip("Built-in", String.valueOf(catalog.size() - customCount)),
                    dsaStatChip("Uploaded", String.valueOf(customCount)),
                    dsaStatChip("Playlists", String.valueOf(userPlaylists.size()))
                );

                content.getChildren().addAll(stats, sectionLbl("Catalog (DynamicTrackArray)"));
                for (int i = 0; i < catalog.size(); i++) {
                    Models.Track t = catalog.get(i);
                    content.getChildren().add(dsaTrackLine(i, t, t.isCustom ? "UPLOADED" : t.genre));
                }

                if (!userPlaylists.isEmpty()) {
                    content.getChildren().add(sectionLbl("User Playlists (DynamicTrackArray each)"));
                    for (Models.Playlist pl : userPlaylists) {
                        HBox r = new HBox(10);
                        r.setAlignment(Pos.CENTER_LEFT);
                        r.setPadding(new Insets(8, 12, 8, 12));
                        r.getStyleClass().add("surface-card");
                        Label n = new Label(pl.name);
                        n.setFont(Models.Fonts.ui(12.5, true));
                        n.getStyleClass().add("text-primary");
                        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
                        r.getChildren().addAll(n, sp, dsaBadge(pl.tracks.size() + " tracks"));
                        content.getChildren().add(r);
                    }
                }
            }
            case "Trie" -> {
                DS.DynamicTrackArray matches = searchTrie.autocomplete(triePrefix);
                FlowPane stats = new FlowPane(8, 8,
                    dsaStatChip("Query Prefix", triePrefix.isEmpty() ? "(all)" : "\"" + triePrefix + "\""),
                    dsaStatChip("Matches", String.valueOf(matches.size())),
                    dsaStatChip("Indexed Keys", "title, artist, genre, uploaded")
                );

                content.getChildren().addAll(stats, sectionLbl("Autocomplete Results (TrackTrie)"));
                if (matches.size() == 0) {
                    content.getChildren().add(mutedLbl("No matches in Trie for \"" + triePrefix + "\"."));
                } else {
                    for (int i = 0; i < matches.size(); i++) {
                        Models.Track t = matches.get(i);
                        content.getChildren().add(dsaTrackLine(i, t, t.isCustom ? "UPLOADED" : t.genre));
                    }
                }
            }
        }
    }

    private Label dsaBadge(String text) {
        Label l = new Label(text);
        l.setFont(Models.Fonts.mono(9.5));
        l.getStyleClass().add("pill-badge");
        return l;
    }

    private VBox dsaStatChip(String label, String value) {
        VBox box = new VBox(2);
        box.setPadding(new Insets(8, 12, 8, 12));
        box.getStyleClass().add("surface-card");
        Label k = new Label(label.toUpperCase());
        k.setFont(Models.Fonts.mono(9.5));
        k.getStyleClass().add("text-muted");
        Label v = new Label(value);
        v.setFont(Models.Fonts.mono(12));
        v.getStyleClass().add("accent-text");
        v.setMaxWidth(210);
        box.getChildren().addAll(k, v);
        return box;
    }

    private HBox dsaTrackLine(int idx, Models.Track t, String tag) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(7, 12, 7, 12));
        row.getStyleClass().add("surface-card");

        Label ix = new Label(String.format("[%02d]", idx));
        ix.setFont(Models.Fonts.mono(11));
        ix.getStyleClass().add("text-muted");

        VBox tx = new VBox(1);
        HBox.setHgrow(tx, Priority.ALWAYS);
        Label ti = new Label(t.title);
        ti.setFont(Models.Fonts.ui(12.5, true));
        ti.getStyleClass().add("text-primary");
        Label sub = new Label((t.id != null ? t.id : "?") + "  •  " + t.artist + "  •  " + t.formattedDuration());
        sub.setFont(Models.Fonts.mono(10.5));
        sub.getStyleClass().add("text-muted");
        tx.getChildren().addAll(ti, sub);

        row.getChildren().addAll(ix, tx);
        if (tag != null && !tag.isEmpty()) row.getChildren().add(dsaBadge(tag));
        return row;
    }

    private VBox buildSleepTimerCard() {
        VBox card = new VBox(14);
        card.setPadding(new Insets(20, 22, 20, 22));
        card.getStyleClass().add("surface-card");

        HBox top = new HBox(10);
        top.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Sleep Timer");
        title.setFont(Models.Fonts.display(18));
        title.getStyleClass().add("text-primary");
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);

        lblSleepSettingsCountdown = new Label(sleepActive ? formatHMS(getSleepRemainingSec()) : "00:00:00");
        lblSleepSettingsCountdown.setFont(Models.Fonts.mono(18));
        lblSleepSettingsCountdown.getStyleClass().add(sleepActive ? "accent-text" : "text-muted");
        top.getChildren().addAll(title, sp, lblSleepSettingsCountdown);

        lblSleepSettingsStatus = new Label(sleepWaitingForSongEnd
            ? "Finishing current song before pausing..."
            : (sleepActive ? "Timer running — fades out over 5s at 00:00:00" : "Fades volume out smoothly and pauses playback when time is up."));
        lblSleepSettingsStatus.setFont(Models.Fonts.ui(12.5, false));
        lblSleepSettingsStatus.getStyleClass().add("text-muted");

        TextField tfH = numericField(sleepInputH, 68);
        TextField tfM = numericField(sleepInputM, 68);
        TextField tfS = numericField(sleepInputS, 68);
        tfH.textProperty().addListener((o, ov, nv) -> sleepInputH = nv);
        tfM.textProperty().addListener((o, ov, nv) -> sleepInputM = nv);
        tfS.textProperty().addListener((o, ov, nv) -> sleepInputS = nv);

        HBox fieldsRow = new HBox(12,
            labeledField("Hours (0-23)", tfH),
            labeledField("Minutes (0-59)", tfM),
            labeledField("Seconds (0-59)", tfS)
        );
        fieldsRow.setAlignment(Pos.CENTER_LEFT);

        HBox presetsRow = new HBox(8);
        presetsRow.setAlignment(Pos.CENTER_LEFT);
        Label pLbl = new Label("Presets:");
        pLbl.setFont(Models.Fonts.ui(12, true));
        pLbl.getStyleClass().add("text-muted");
        presetsRow.getChildren().add(pLbl);
        int[][] presets = {{0, 15, 0}, {0, 30, 0}, {0, 45, 0}, {1, 0, 0}, {2, 0, 0}};
        String[] pNames = {"15m", "30m", "45m", "1h", "2h"};
        for (int i = 0; i < presets.length; i++) {
            final int[] p = presets[i];
            presetsRow.getChildren().add(pillBtn(pNames[i], () -> {
                tfH.setText(String.valueOf(p[0]));
                tfM.setText(String.valueOf(p[1]));
                tfS.setText(String.valueOf(p[2]));
            }));
        }

        CheckBox cbFinishSong = new CheckBox("Finish current song before pausing");
        cbFinishSong.setSelected(sleepFinishCurrentSong);
        cbFinishSong.setFont(Models.Fonts.ui(13, false));
        cbFinishSong.getStyleClass().add("themed-checkbox");
        cbFinishSong.setCursor(Cursor.HAND);
        cbFinishSong.selectedProperty().addListener((o, ov, nv) -> sleepFinishCurrentSong = nv);

        Label errLbl = new Label();
        errLbl.setFont(Models.Fonts.ui(12, true));
        errLbl.getStyleClass().add("error-text");
        errLbl.setVisible(false); errLbl.setManaged(false);

        HBox btnRow = new HBox(10);
        btnRow.setAlignment(Pos.CENTER_LEFT);
        Button btnStart = accentBtn(sleepActive ? "Replace Sleep Timer" : "Start Sleep Timer", () -> {
            int hrs = parseStrictInt(tfH.getText(), -1);
            int mins = parseStrictInt(tfM.getText(), -1);
            int secs = parseStrictInt(tfS.getText(), -1);
            if (hrs < 0 || hrs > 23 || mins < 0 || mins > 59 || secs < 0 || secs > 59) {
                errLbl.setText("Enter valid ranges: Hours 0–23, Minutes 0–59, Seconds 0–59.");
                errLbl.setVisible(true); errLbl.setManaged(true);
                return;
            }
            long totalSec = hrs * 3600L + mins * 60L + secs;
            if (totalSec <= 0) {
                errLbl.setText("Total sleep timer duration must be greater than 0 seconds.");
                errLbl.setVisible(true); errLbl.setManaged(true);
                return;
            }
            errLbl.setVisible(false); errLbl.setManaged(false);
            startSleepTimer(totalSec);
            switchTab("Settings");
        });
        btnRow.getChildren().add(btnStart);

        if (sleepActive || sleepWaitingForSongEnd) {
            btnRow.getChildren().add(ghostBtn("Cancel Timer", () -> {
                cancelSleepTimer(true);
                switchTab("Settings");
            }));
        }

        card.getChildren().addAll(top, lblSleepSettingsStatus, fieldsRow, presetsRow, cbFinishSong, errLbl, btnRow);
        return card;
    }

    private VBox labeledField(String caption, TextField tf) {
        Label l = new Label(caption);
        l.setFont(Models.Fonts.ui(11, true));
        l.getStyleClass().add("text-muted");
        return new VBox(4, l, tf);
    }

    private TextField numericField(String init, double width) {
        TextField tf = new TextField(init);
        tf.setPrefWidth(width);
        tf.setFont(Models.Fonts.mono(14));
        tf.getStyleClass().add("modal-input");
        return tf;
    }

    // ==================== THEMED DIALOGS ====================

    private void openStudyModeDialog() {
        ThemedDialog dlg = new ThemedDialog("Study Mode", "Focus uninterrupted and earn 1 bonus Seed per 5 minutes studied.", 440);

        Label mLbl = new Label("Study Duration (1 – 240 minutes)");
        mLbl.setFont(Models.Fonts.ui(12, true));
        mLbl.getStyleClass().add("text-muted");

        TextField tfMin = new TextField(String.valueOf(studyPlannedMinutes));
        tfMin.setFont(Models.Fonts.mono(15));
        tfMin.getStyleClass().add("modal-input");

        Label errLbl = new Label();
        errLbl.setFont(Models.Fonts.ui(12, true));
        errLbl.getStyleClass().add("error-text");
        errLbl.setVisible(false); errLbl.setManaged(false);

        HBox pills = new HBox(8);
        pills.setAlignment(Pos.CENTER_LEFT);
        for (int p : new int[]{15, 25, 45, 60}) {
            pills.getChildren().add(pillBtn(p + "m", () -> {
                tfMin.setText(String.valueOf(p));
                errLbl.setVisible(false); errLbl.setManaged(false);
            }));
        }

        Label bLbl = new Label("Optional Break Length (0 – 60 minutes, default 5)");
        bLbl.setFont(Models.Fonts.ui(12, true));
        bLbl.getStyleClass().add("text-muted");

        TextField tfBreak = new TextField(String.valueOf(studyBreakMinutes));
        tfBreak.setFont(Models.Fonts.mono(14));
        tfBreak.getStyleClass().add("modal-input");

        Runnable submit = () -> {
            int mins = parseStrictInt(tfMin.getText(), -1);
            if (mins < 1 || mins > 240) {
                errLbl.setText("Enter a whole number of minutes between 1 and 240.");
                errLbl.setVisible(true); errLbl.setManaged(true);
                return;
            }
            int brk = tfBreak.getText().trim().isEmpty() ? 0 : parseStrictInt(tfBreak.getText(), -1);
            if (brk < 0 || brk > 60) {
                errLbl.setText("Break length must be a whole number from 0 to 60.");
                errLbl.setVisible(true); errLbl.setManaged(true);
                return;
            }
            closeModal();
            startStudySession(mins, brk);
        };
        tfMin.setOnAction(e -> submit.run());
        tfBreak.setOnAction(e -> submit.run());

        HBox actions = new HBox(10);
        actions.setAlignment(Pos.CENTER_RIGHT);
        if (studyActive) {
            actions.getChildren().add(ghostBtn("Cancel Current", () -> { closeModal(); cancelStudyMode(); }));
        }
        actions.getChildren().addAll(ghostBtn("Close", this::closeModal), accentBtn("Start Study", submit));

        dlg.body.getChildren().addAll(mLbl, tfMin, pills, bLbl, tfBreak, errLbl, actions);
        dlg.show(() -> { tfMin.requestFocus(); tfMin.selectAll(); });
    }

    private void showStudyCompleteDialog(int minutesStudied, int bonusSeeds, int breakMins) {
        ThemedDialog dlg = new ThemedDialog("Session complete", "Great focus session!", 420);

        VBox summary = new VBox(6);
        summary.setPadding(new Insets(14, 16, 14, 16));
        summary.getStyleClass().add("surface-card");
        Label s1 = new Label("Studied: " + minutesStudied + (minutesStudied == 1 ? " minute" : " minutes"));
        s1.setFont(Models.Fonts.display(15));
        s1.getStyleClass().add("text-primary");
        Label s2 = new Label("Bonus earned: +" + bonusSeeds + (bonusSeeds == 1 ? " Seed" : " Seeds") + "  (Total: " + seedTokens + ")");
        s2.setFont(Models.Fonts.ui(13.5, true));
        s2.getStyleClass().add("accent-text");
        summary.getChildren().addAll(s1, s2);

        HBox actions = new HBox(10);
        actions.setAlignment(Pos.CENTER_RIGHT);
        if (breakMins > 0) {
            actions.getChildren().add(ghostBtn("Start " + breakMins + "m Break", () -> {
                closeModal();
                startStudyBreak(breakMins);
            }));
        }
        actions.getChildren().add(accentBtn("Done", this::closeModal));

        dlg.body.getChildren().addAll(summary, actions);
        dlg.show(null);
    }

    private void openAddTrackToPlaylistDialog(Models.Playlist targetPlaylist) {
        ThemedDialog dlg = new ThemedDialog("Add Track to '" + targetPlaylist.name + "'",
            "Click + to add tracks to this playlist only, or create a custom piano track.", 520);

        TextField filterField = new TextField();
        filterField.setPromptText("Filter catalog tracks...");
        filterField.setFont(Models.Fonts.ui(13.5, false));
        filterField.getStyleClass().add("modal-input");

        VBox listBox = new VBox(6);
        ScrollPane sc = new ScrollPane(listBox);
        sc.setFitToWidth(true);
        sc.setPrefHeight(240);
        sc.setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        Runnable populate = () -> {
            listBox.getChildren().clear();
            String q = filterField.getText().trim().toLowerCase();
            for (int i = 0; i < catalog.size(); i++) {
                Models.Track t = catalog.get(i);
                if (!q.isEmpty() && !t.title.toLowerCase().contains(q) && !t.artist.toLowerCase().contains(q)) continue;
                HBox r = new HBox(10);
                r.setAlignment(Pos.CENTER_LEFT);
                r.setPadding(new Insets(7, 10, 7, 10));
                r.getStyleClass().add("track-row");

                VBox tx = new VBox(1);
                Label ti = new Label(t.title);
                ti.setFont(Models.Fonts.ui(13, true));
                ti.getStyleClass().add("text-primary");
                Label ar = new Label(t.artist + " • " + t.formattedDuration());
                ar.setFont(Models.Fonts.ui(11, false));
                ar.getStyleClass().add("text-muted");
                tx.getChildren().addAll(ti, ar);
                HBox.setHgrow(tx, Priority.ALWAYS);

                Button plus = createIconBtn(I_PLUS, 14, "Add to " + targetPlaylist.name);
                plus.setOnAction(e -> {
                    targetPlaylist.tracks.add(t);
                    saveState();
                    toast("Added '" + t.title + "' to " + targetPlaylist.name);
                    if (activeTab.equals("Library")) switchTab("Library");
                });
                r.getChildren().addAll(artTile(30, t.artA, t.artB), tx, plus);
                listBox.getChildren().add(r);
            }
        };
        filterField.textProperty().addListener((o, ov, nv) -> populate.run());
        populate.run();

        HBox customRow = new HBox(8);
        customRow.setAlignment(Pos.CENTER_LEFT);
        TextField customTitle = new TextField();
        customTitle.setPromptText("Or enter custom track title...");
        customTitle.setFont(Models.Fonts.ui(13, false));
        customTitle.getStyleClass().add("modal-input");
        HBox.setHgrow(customTitle, Priority.ALWAYS);

        Button btnCreateCustom = ghostBtn("Create & Add", () -> {
            String name = customTitle.getText().trim();
            if (name.isEmpty()) return;
            Models.Track t = new Models.Track("U" + System.currentTimeMillis(), name, "Custom", "Lo-Fi", 30,
                "#5BC0BE", "#3A506B", 76, 0, "C5:4 E5:4 D5:4 B4:4 A4:8", "F2+A3+C4:8 G2+B3+D4:8", null);
            t.isCustom = true;
            catalog.add(t);
            searchTrie.insert(t);
            targetPlaylist.tracks.add(t);
            saveState();
            customTitle.clear();
            populate.run();
            toast("Added '" + t.title + "' to " + targetPlaylist.name);
            if (activeTab.equals("Library")) switchTab("Library");
        });
        customRow.getChildren().addAll(customTitle, btnCreateCustom);

        HBox footer = new HBox(accentBtn("Done", this::closeModal));
        footer.setAlignment(Pos.CENTER_RIGHT);

        dlg.body.getChildren().addAll(filterField, sc, new Separator(), customRow, footer);
        dlg.show(filterField::requestFocus);
    }

    private void promptNewPlaylist() {
        ThemedDialog dlg = new ThemedDialog("New Playlist", "Give your new playlist a name:", 420);
        TextField input = new TextField();
        input.setPromptText("e.g., Moonlight Study");
        input.setFont(Models.Fonts.ui(14, false));
        input.getStyleClass().add("modal-input");

        Label err = new Label();
        err.setFont(Models.Fonts.ui(12, true));
        err.getStyleClass().add("error-text");
        err.setVisible(false); err.setManaged(false);

        Runnable submit = () -> {
            String n = input.getText().trim();
            if (n.isEmpty()) {
                err.setText("Please enter a playlist name.");
                err.setVisible(true); err.setManaged(true);
                return;
            }
            closeModal();
            Models.Playlist pl = new Models.Playlist(n);
            userPlaylists.add(pl);
            selectedPlaylist = pl;
            saveState();
            toast("Created '" + n + "'");
            switchTab("Library");
        };
        input.setOnAction(e -> submit.run());

        HBox btns = new HBox(10, ghostBtn("Cancel", this::closeModal), accentBtn("Create", submit));
        btns.setAlignment(Pos.CENTER_RIGHT);

        dlg.body.getChildren().addAll(input, err, btns);
        dlg.show(input::requestFocus);
    }

    private void promptSaveTrackToPlaylist(Models.Track track) {
        if (track == null) return;
        if (userPlaylists.isEmpty()) { toast("Create a playlist first"); return; }
        ThemedDialog dlg = new ThemedDialog("Save to Playlist", "Add '" + track.title + "' to:", 420);
        VBox list = new VBox(8);
        for (Models.Playlist pl : userPlaylists) {
            Button b = new Button(pl.name + "  (" + pl.countLabel() + ")");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setAlignment(Pos.CENTER_LEFT);
            b.setFont(Models.Fonts.ui(13.5, true));
            b.setCursor(Cursor.HAND);
            b.getStyleClass().add("ghost-btn");
            b.setOnAction(e -> {
                pl.tracks.add(track);
                saveState();
                closeModal();
                toast("Saved to " + pl.name);
                if (activeTab.equals("Library")) switchTab("Library");
            });
            hoverAnim(b, 1.02);
            list.getChildren().add(b);
        }
        dlg.body.getChildren().add(list);
        dlg.show(null);
    }

    private List<String> getAvailableGenres() {
        LinkedHashSet<String> genres = new LinkedHashSet<>(Arrays.asList("All", "Classical", "Lo-Fi", "Jazz", "Ambiance"));
        for (int i = 0; i < catalog.size(); i++) {
            Models.Track t = catalog.get(i);
            if (t.genre != null && !t.genre.isBlank()) genres.add(t.genre.trim());
        }
        return new ArrayList<>(genres);
    }

    private void openAssignGenreDialog(Models.Track t) {
        if (t == null) return;
        ThemedDialog dlg = new ThemedDialog("Assign Genre",
            "Pick an existing genre or type a custom genre for '" + t.title + "':", 440);

        TextField genreInput = new TextField(t.genre != null ? t.genre : "");
        genreInput.setPromptText("e.g., Classical, Lo-Fi, Pop, OPM, Synthwave...");
        genreInput.setFont(Models.Fonts.ui(14, false));
        genreInput.getStyleClass().add("modal-input");

        FlowPane quickPills = new FlowPane(8, 8);
        for (String g : getAvailableGenres()) {
            if (g.equals("All")) continue;
            Button p = pillBtn(g, () -> genreInput.setText(g));
            if (g.equalsIgnoreCase(t.genre)) p.getStyleClass().add("pill-active");
            quickPills.getChildren().add(p);
        }

        Label errLbl = new Label();
        errLbl.setFont(Models.Fonts.ui(12, true));
        errLbl.getStyleClass().add("error-text");
        errLbl.setVisible(false);
        errLbl.setManaged(false);

        Runnable submit = () -> {
            String chosen = genreInput.getText().trim();
            if (chosen.isEmpty()) {
                errLbl.setText("Please enter or select a genre.");
                errLbl.setVisible(true);
                errLbl.setManaged(true);
                return;
            }
            closeModal();
            assignTrackGenre(t, chosen);
        };
        genreInput.setOnAction(e -> submit.run());

        HBox actions = new HBox(10, ghostBtn("Cancel", this::closeModal), accentBtn("Save Genre", submit));
        actions.setAlignment(Pos.CENTER_RIGHT);

        dlg.body.getChildren().addAll(quickPills, genreInput, errLbl, actions);
        dlg.show(() -> { genreInput.requestFocus(); genreInput.selectAll(); });
    }

    private void assignTrackGenre(Models.Track t, String newGenre) {
        if (t == null || newGenre == null || newGenre.isBlank()) return;
        searchTrie.delete(t);
        t.genre = newGenre.trim();
        searchTrie.insert(t);
        saveState();
        if (floatingSearchOverlay != null && floatingSearchOverlay.isVisible() && modalSearchField != null) {
            populateModalSearch(modalSearchField.getText().trim());
        }
        toast("Assigned '" + t.title + "' to " + t.genre);
        refreshCurrentView();
    }

    private class ThemedDialog {
        final VBox card = new VBox(14);
        final VBox body = new VBox(12);

        ThemedDialog(String title, String subtitle, double maxWidth) {
            card.setMaxWidth(maxWidth);
            card.setMaxHeight(Region.USE_PREF_SIZE);
            card.setPadding(new Insets(22, 24, 20, 24));
            card.getStyleClass().add("floating-modal");

            HBox hdr = new HBox(10);
            hdr.setAlignment(Pos.CENTER_LEFT);
            Label tLbl = new Label(title);
            tLbl.setFont(Models.Fonts.display(18));
            tLbl.getStyleClass().add("text-primary");
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            Button bX = createIconBtn(I_CLOSE, 14, "Close");
            bX.setOnAction(e -> closeModal());
            hdr.getChildren().addAll(tLbl, sp, bX);

            card.getChildren().add(hdr);
            if (subtitle != null && !subtitle.isEmpty()) {
                Label sLbl = new Label(subtitle);
                sLbl.setFont(Models.Fonts.ui(13, false));
                sLbl.getStyleClass().add("text-muted");
                sLbl.setWrapText(true);
                card.getChildren().add(sLbl);
            }
            card.getChildren().add(body);
        }

        void show(Runnable onShown) {
            presentModal(card, onShown);
        }
    }

    private void presentModal(VBox card, Runnable onShown) {
        if (floatingSearchOverlay != null && floatingSearchOverlay.isVisible()) {
            closeFloatingSearch();
        }
        modalOverlay.getChildren().setAll(card);
        modalOverlay.setVisible(true);
        card.setScaleX(0.94); card.setScaleY(0.94);
        scaleNode(card, 1.0, 320);
        fadeNode(modalOverlay, 1, 300, onShown);
    }

    private void closeModal() {
        fadeNode(modalOverlay, 0, 260, () -> {
            modalOverlay.setVisible(false);
            modalOverlay.getChildren().clear();
        });
    }

    // ==================== FLOATING SEARCH ====================

    private StackPane buildFloatingSearchOverlay() {
        StackPane bg = new StackPane();
        bg.setStyle("-fx-background-color: rgba(0, 0, 0, 0.62);");
        bg.setVisible(false); bg.setOpacity(0);

        VBox card = new VBox(12);
        card.setMaxWidth(540); card.setMaxHeight(460);
        card.setPadding(new Insets(18));
        card.getStyleClass().add("floating-modal");

        HBox top = new HBox(10, svg(I_SEARCH, 17), modalSearchField = new TextField());
        top.setAlignment(Pos.CENTER_LEFT);
        modalSearchField.setPromptText("Search tracks, artists, genres, or 'uploaded'...");
        modalSearchField.setFont(Models.Fonts.ui(15, false));
        modalSearchField.getStyleClass().add("search-input-clean");
        HBox.setHgrow(modalSearchField, Priority.ALWAYS);
        Button close = createIconBtn(I_CLOSE, 15, "Close");
        close.setOnAction(e -> closeFloatingSearch());
        top.getChildren().add(close);

        modalResultsBox = new VBox(6);
        ScrollPane sc = new ScrollPane(modalResultsBox);
        sc.setFitToWidth(true);
        sc.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(sc, Priority.ALWAYS);

        modalSearchField.textProperty().addListener((o, ov, nv) -> populateModalSearch(nv.trim()));
        card.getChildren().addAll(top, new Separator(), sc);
        bg.getChildren().add(card);
        bg.setOnMouseClicked(e -> { if (e.getTarget() == bg) closeFloatingSearch(); });
        return bg;
    }

    private void openFloatingSearch() {
        modalSearchField.clear();
        populateModalSearch("");
        floatingSearchOverlay.setVisible(true);
        fadeNode(floatingSearchOverlay, 1, 320, () -> modalSearchField.requestFocus());
    }

    private void closeFloatingSearch() {
        fadeNode(floatingSearchOverlay, 0, 300, () -> floatingSearchOverlay.setVisible(false));
    }

    private void populateModalSearch(String q) {
        modalResultsBox.getChildren().clear();
        DS.DynamicTrackArray res = searchTrie.autocomplete(q);
        for (int i = 0; i < res.size(); i++)
            modalResultsBox.getChildren().add(trackRow(i + 1, res.get(i), true, null));
        if (res.size() == 0) {
            modalResultsBox.getChildren().add(mutedLbl("No matching tracks."));
        }
    }

    // ==================== TRACK ROW, 3-CIRCLE MENU & QUEUE DRAWER ====================

    private HBox trackRow(int idx, Models.Track t, boolean closeSearch, Runnable customPlay) {
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(9, 12, 9, 12));
        row.setCursor(Cursor.HAND);
        boolean active = audio.current != null && audio.current == t;
        row.getStyleClass().add(active ? "track-row-active" : "track-row");

        Label num = new Label(active && isPlaying ? "▶" : String.format("%02d", idx));
        num.setPrefWidth(24);
        num.setFont(Models.Fonts.mono(11.5));
        num.getStyleClass().add(active ? "accent-text" : "text-muted");

        VBox info = new VBox(1);
        Label ti = new Label(t.title);
        ti.setFont(Models.Fonts.ui(13.5, true));
        ti.getStyleClass().add(active ? "accent-text" : "text-primary");
        Label ar = new Label(t.artist);
        ar.setFont(Models.Fonts.ui(11.5, false));
        ar.getStyleClass().add("text-muted");
        info.getChildren().addAll(ti, ar);
        HBox.setHgrow(info, Priority.ALWAYS);

        Label gen = new Label(t.isCustom ? "Uploaded • " + t.genre : t.genre);
        gen.setFont(Models.Fonts.mono(10));
        gen.getStyleClass().add("pill-badge");

        Label dur = new Label(t.formattedDuration());
        dur.setFont(Models.Fonts.mono(11.5));
        dur.getStyleClass().add("text-muted");

        Button moreBtn = buildTrackMenuButton(t, null, -1);

        row.setOnMouseClicked(e -> {
            if (isClickInsideButton(e.getTarget())) return;
            if (customPlay != null) customPlay.run();
            else playSingleTrack(t);
            if (closeSearch) closeFloatingSearch();
        });
        hoverAnim(row, 1.01);
        row.getChildren().addAll(num, artTile(36, t.artA, t.artB, t.coverPath), info, gen, dur, moreBtn);
        return row;
    }

    private Button buildTrackMenuButton(Models.Track t, Models.Playlist ownerPlaylist, int playlistIndex) {
        Button moreBtn = createIconBtn(I_MORE, 16, "More Options");
        moreBtn.setOnMouseClicked(MouseEvent::consume);
        moreBtn.setOnAction(e -> {
            ContextMenu menu = new ContextMenu();

            MenuItem miQueue = new MenuItem("Add to Queue");
            miQueue.setOnAction(ev -> {
                if (playNextQueue.enqueue(t)) { toast("Queued " + t.title); refreshDrawer(); }
                else toast("Queue full");
            });

            MenuItem miPlaylist = new MenuItem("Add to Playlist...");
            miPlaylist.setOnAction(ev -> promptSaveTrackToPlaylist(t));

            MenuItem miGenre = new MenuItem("Assign Genre (" + t.genre + ")");
            miGenre.setOnAction(ev -> openAssignGenreDialog(t));

            menu.getItems().addAll(miQueue, miPlaylist, miGenre);

            if (ownerPlaylist != null && playlistIndex >= 0) {
                MenuItem miRemovePl = new MenuItem("Remove from " + ownerPlaylist.name);
                miRemovePl.getStyleClass().add("danger-menu-item");
                miRemovePl.setOnAction(ev -> {
                    Models.Track rem = ownerPlaylist.tracks.deleteAt(playlistIndex);
                    if (rem != null) {
                        saveState();
                        toast("Removed '" + rem.title + "' from " + ownerPlaylist.name);
                        switchTab("Library");
                    }
                });
                menu.getItems().addAll(new SeparatorMenuItem(), miRemovePl);
            }

            if (t.isCustom) {
                if (ownerPlaylist == null) menu.getItems().add(new SeparatorMenuItem());
                MenuItem miDelete = new MenuItem("Delete Uploaded Song");
                miDelete.getStyleClass().add("danger-menu-item");
                miDelete.setOnAction(ev -> deleteUploadedTrack(t));
                menu.getItems().add(miDelete);
            }

            menu.show(moreBtn, Side.BOTTOM, -110, 4);
        });
        return moreBtn;
    }

    private boolean isClickInsideButton(Object target) {
        if (!(target instanceof Node n)) return false;
        while (n != null) {
            if (n instanceof Button) return true;
            n = n.getParent();
        }
        return false;
    }

    private void refreshDrawer() {
        if (drawerContent == null) return;
        lblDrawerTitle.setText(rightDrawerMode);
        drawerContent.getChildren().clear();

        if (rightDrawerMode.equals("Queue")) {
            drawerContent.getChildren().add(sectionLbl("Now Playing"));
            if (audio.current == null) {
                drawerContent.getChildren().add(mutedLbl("Nothing playing"));
            } else {
                drawerContent.getChildren().add(drawerItem(audio.current, true, null));
            }

            HBox qHdr = new HBox(8, sectionLbl("Next in Queue"));
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            if (!playNextQueue.isEmpty()) qHdr.getChildren().addAll(sp, pillBtn("Clear", () -> { playNextQueue.clear(); refreshDrawer(); }));
            drawerContent.getChildren().add(qHdr);

            Models.Track[] q = playNextQueue.toArray();
            if (q.length == 0) {
                drawerContent.getChildren().add(mutedLbl("Add tracks to queue them next."));
            } else {
                drawerContent.getChildren().add(buildReorderableQueueList(
                    q,
                    pos -> {
                        Models.Track chosen = null;
                        for (int k = 0; k <= pos; k++) chosen = playNextQueue.dequeue();
                        if (chosen != null) startTrack(chosen, false);
                    },
                    pos -> {
                        Models.Track rem = playNextQueue.removeAt(pos);
                        if (rem != null) toast("Removed '" + rem.title + "' from queue");
                        refreshDrawer();
                    },
                    (from, to) -> playNextQueue.move(from, to)
                ));
            }

            if (audio.current != null) {
                drawerContent.getChildren().add(sectionLbl("Next Up"));
                Models.Track[] up = mainPlaylist.upcomingFromCurrent();
                if (up.length == 0) {
                    drawerContent.getChildren().add(mutedLbl("End of current list."));
                } else {
                    drawerContent.getChildren().add(buildReorderableQueueList(
                        up,
                        pos -> startTrack(up[pos], false),
                        pos -> {
                            Models.Track rem = mainPlaylist.removeUpcomingAt(pos);
                            if (rem != null) toast("Removed '" + rem.title + "' from Next Up");
                            refreshDrawer();
                        },
                        (from, to) -> mainPlaylist.moveUpcoming(from, to)
                    ));
                }
            }
        } else {
            Models.Track[] h = historyStack.toArrayTopFirst();
            if (h.length == 0) drawerContent.getChildren().add(mutedLbl("Played tracks appear here."));
            else for (Models.Track t : h) drawerContent.getChildren().add(drawerItem(t, false, () -> playSingleTrack(t)));
        }
    }

    private VBox buildReorderableQueueList(
            Models.Track[] items,
            java.util.function.IntConsumer onPlay,
            java.util.function.IntConsumer onRemove,
            java.util.function.BiConsumer<Integer, Integer> onMove) {

        VBox listBox = new VBox(6);
        List<HBox> rows = new ArrayList<>();
        Map<HBox, TranslateTransition> activeShifts = new HashMap<>();
        boolean[] anyDragging = { false };

        for (int i = 0; i < items.length; i++) {
            final int startIdx = i;
            Models.Track t = items[i];

            HBox row = new HBox(8);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(7, 8, 7, 6));
            row.getStyleClass().add("track-row");
            row.setCursor(Cursor.OPEN_HAND);

            SVGPath grip = svg(I_DRAG, 14);
            grip.getStyleClass().add("drag-grip");
            StackPane gripWrap = new StackPane(grip);
            gripWrap.setMinWidth(16);
            gripWrap.setPrefWidth(16);
            gripWrap.setAlignment(Pos.CENTER);

            StackPane art = artTile(32, t.artA, t.artB, t.coverPath);

            VBox tx = new VBox(1);
            tx.setMinWidth(0);
            HBox.setHgrow(tx, Priority.ALWAYS);
            Label ti = new Label(t.title);
            ti.setFont(Models.Fonts.ui(12.5, true));
            ti.getStyleClass().add("text-primary");
            ti.setMaxWidth(Double.MAX_VALUE);
            Label ar = new Label(t.artist);
            ar.setFont(Models.Fonts.ui(11, false));
            ar.getStyleClass().add("text-muted");
            ar.setMaxWidth(Double.MAX_VALUE);
            tx.getChildren().addAll(ti, ar);

            Button btnRemove = createMiniIconBtn(I_CLOSE, 11, "Remove from Queue", () -> {});
            btnRemove.getStyleClass().add("queue-remove-btn");
            btnRemove.setOnAction(e -> {
                e.consume();
                if (anyDragging[0]) return;
                btnRemove.setDisable(true);
                animateQueueRowRemoval(row, () -> onRemove.accept(startIdx));
            });

            row.getChildren().addAll(gripWrap, art, tx, btnRemove);
            rows.add(row);
            listBox.getChildren().add(row);

            final double[] pressSceneY = { 0 };
            final double[] slotHeight = { 52.0 };
            final boolean[] dragging = { false };
            final int[] currentTarget = { startIdx };

            row.setOnMouseEntered(e -> {
                if (!anyDragging[0]) {
                    ScaleTransition st = new ScaleTransition(Duration.millis(180), row);
                    st.setToX(1.02);
                    st.setToY(1.02);
                    st.play();
                }
            });
            row.setOnMouseExited(e -> {
                if (!anyDragging[0]) {
                    ScaleTransition st = new ScaleTransition(Duration.millis(200), row);
                    st.setToX(1.0);
                    st.setToY(1.0);
                    st.play();
                }
            });

            row.setOnMousePressed(e -> {
                if (e.getButton() != MouseButton.PRIMARY || isRowButtonTarget(e.getTarget(), row)) return;
                pressSceneY[0] = e.getSceneY();
                double h = row.getBoundsInParent().getHeight();
                slotHeight[0] = (h > 10 ? h : 46.0) + listBox.getSpacing();
                dragging[0] = false;
                currentTarget[0] = startIdx;
                e.consume();
            });

            row.setOnMouseDragged(e -> {
                if (e.getButton() != MouseButton.PRIMARY || isRowButtonTarget(e.getTarget(), row)) return;
                double deltaY = e.getSceneY() - pressSceneY[0];

                if (!dragging[0] && Math.abs(deltaY) > 5.0) {
                    dragging[0] = true;
                    anyDragging[0] = true;
                    row.setViewOrder(-1.0);
                    row.setCursor(Cursor.CLOSED_HAND);
                    row.getStyleClass().add("queue-row-dragging");
                    ScaleTransition lift = new ScaleTransition(Duration.millis(140), row);
                    lift.setToX(1.03);
                    lift.setToY(1.03);
                    lift.play();
                }

                if (!dragging[0]) return;

                double minDelta = -startIdx * slotHeight[0];
                double maxDelta = (rows.size() - 1 - startIdx) * slotHeight[0];
                double clampedDelta = Math.max(minDelta, Math.min(maxDelta, deltaY));
                row.setTranslateY(clampedDelta);

                int newTarget = startIdx + (int) Math.round(clampedDelta / slotHeight[0]);
                newTarget = Math.max(0, Math.min(rows.size() - 1, newTarget));

                if (newTarget != currentTarget[0]) {
                    currentTarget[0] = newTarget;
                    for (int j = 0; j < rows.size(); j++) {
                        if (j == startIdx) continue;
                        HBox sibling = rows.get(j);
                        double targetShift = 0.0;
                        if (newTarget > startIdx && j > startIdx && j <= newTarget) {
                            targetShift = -slotHeight[0];
                        } else if (newTarget < startIdx && j >= newTarget && j < startIdx) {
                            targetShift = slotHeight[0];
                        }
                        animateSiblingShift(sibling, targetShift, activeShifts);
                    }
                }
                e.consume();
            });

            row.setOnMouseReleased(e -> {
                if (e.getButton() != MouseButton.PRIMARY || isRowButtonTarget(e.getTarget(), row)) return;
                if (!dragging[0]) {
                    if (onPlay != null) {
                        onPlay.accept(startIdx);
                        refreshDrawer();
                    }
                    return;
                }

                dragging[0] = false;
                row.setCursor(Cursor.OPEN_HAND);
                int finalIdx = currentTarget[0];
                double snapY = (finalIdx - startIdx) * slotHeight[0];

                TranslateTransition snap = new TranslateTransition(Duration.millis(170), row);
                snap.setToY(snapY);
                snap.setInterpolator(Interpolator.EASE_BOTH);

                ScaleTransition unscale = new ScaleTransition(Duration.millis(170), row);
                unscale.setToX(1.0);
                unscale.setToY(1.0);
                unscale.setInterpolator(Interpolator.EASE_BOTH);

                ParallelTransition finishAnim = new ParallelTransition(snap, unscale);
                finishAnim.setOnFinished(ev -> {
                    anyDragging[0] = false;
                    row.setViewOrder(0.0);
                    row.getStyleClass().remove("queue-row-dragging");
                    if (finalIdx != startIdx) {
                        onMove.accept(startIdx, finalIdx);
                        refreshDrawer();
                    } else {
                        row.setTranslateY(0);
                    }
                });
                finishAnim.play();
                e.consume();
            });
        }
        return listBox;
    }

    private boolean isRowButtonTarget(javafx.event.EventTarget target, javafx.scene.Node stopAt) {
        if (!(target instanceof javafx.scene.Node n)) return false;
        for (javafx.scene.Node cur = n; cur != null && cur != stopAt; cur = cur.getParent()) {
            if (cur instanceof javafx.scene.control.ButtonBase) return true;
        }
        return false;
    }

    private void animateSiblingShift(HBox sibling, double targetY, Map<HBox, TranslateTransition> activeShifts) {
        TranslateTransition prev = activeShifts.get(sibling);
        if (prev != null) prev.stop();
        if (Math.abs(sibling.getTranslateY() - targetY) < 0.5) {
            sibling.setTranslateY(targetY);
            return;
        }
        TranslateTransition tt = new TranslateTransition(Duration.millis(160), sibling);
        tt.setToY(targetY);
        tt.setInterpolator(Interpolator.EASE_BOTH);
        activeShifts.put(sibling, tt);
        tt.play();
    }

    private void animateQueueRowRemoval(HBox row, Runnable onComplete) {
        double startH = row.getBoundsInParent().getHeight();
        if (startH <= 0) startH = 46;
        row.setMinHeight(0);
        row.setPrefHeight(startH);
        row.setMaxHeight(startH);
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(row.widthProperty());
        clip.heightProperty().bind(row.heightProperty());
        row.setClip(clip);

        FadeTransition fade = new FadeTransition(Duration.millis(150), row);
        fade.setToValue(0);
        fade.setInterpolator(Interpolator.EASE_BOTH);

        TranslateTransition slideOut = new TranslateTransition(Duration.millis(150), row);
        slideOut.setToX(34);
        slideOut.setInterpolator(Interpolator.EASE_BOTH);

        ParallelTransition exit = new ParallelTransition(fade, slideOut);
        exit.setOnFinished(e -> {
            row.setPadding(Insets.EMPTY);
            Timeline collapse = new Timeline(new KeyFrame(Duration.millis(120),
                new KeyValue(row.prefHeightProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(row.maxHeightProperty(), 0, Interpolator.EASE_BOTH)
            ));
            collapse.setOnFinished(ev -> onComplete.run());
            collapse.play();
        });
        exit.play();
    }


    private HBox drawerItem(Models.Track t, boolean highlight, Runnable onClick) {
        HBox r = new HBox(10, artTile(32, t.artA, t.artB, t.coverPath));
        r.setAlignment(Pos.CENTER_LEFT);
        r.setPadding(new Insets(7, 9, 7, 9));
        r.getStyleClass().add(highlight ? "track-row-active" : "track-row");
        r.setCursor(Cursor.HAND);
        VBox tx = new VBox(1);
        Label ti = new Label(t.title);
        ti.setFont(Models.Fonts.ui(12.5, true));
        ti.getStyleClass().add(highlight ? "accent-text" : "text-primary");
        Label ar = new Label(t.artist);
        ar.setFont(Models.Fonts.ui(11, false));
        ar.getStyleClass().add("text-muted");
        tx.getChildren().addAll(ti, ar);
        r.getChildren().add(tx);
        if (onClick != null) r.setOnMouseClicked(e -> { onClick.run(); refreshCurrentView(); });
        hoverAnim(r, 1.02);
        return r;
    }

    // ==================== PLAYBACK & SEEDS LOGIC ====================

    private void loadAndPlayAlbum(Models.Album a, int startIdx) {
        Models.Track chosen = a.tracks[Math.max(0, Math.min(startIdx, a.tracks.length - 1))];
        boolean isReplaySame = audio.current == chosen;
        mainPlaylist.clear();
        for (Models.Track t : a.tracks) mainPlaylist.insertAtTail(t);
        startTrack(chosen, isReplaySame);
        refreshCurrentView();
    }

    private void loadAndPlayPlaylist(Models.Playlist pl, int startIdx) {
        if (pl.tracks.size() == 0) { toast("Playlist is empty"); return; }
        Models.Track chosen = pl.tracks.get(Math.max(0, Math.min(startIdx, pl.tracks.size() - 1)));
        boolean isReplaySame = audio.current == chosen;
        mainPlaylist.clear();
        for (int i = 0; i < pl.tracks.size(); i++) mainPlaylist.insertAtTail(pl.tracks.get(i));
        startTrack(chosen, isReplaySame);
        refreshCurrentView();
    }

    private void playSingleTrack(Models.Track t) {
        boolean isReplaySame = audio.current == t;
        if (mainPlaylist.search(t.title) == null) mainPlaylist.insertAtTail(t);
        startTrack(t, isReplaySame);
        refreshCurrentView();
    }

    private void startTrack(Models.Track t, boolean replayedFromStart) {
        cancelFade();
        audio.setFadeMultiplier(1.0);
        audio.stop();
        DS.DoublyLinkedList.Node n = mainPlaylist.search(t.title);
        if (n != null) mainPlaylist.current = n;

        activePlaySessionId = ++playSessionCounter;
        sessionCompleted = false;
        sessionSeedEligible = !replayedFromStart;

        elapsedSec = 0;
        isPlaying = true;
        audio.setVolume(volume, muted);
        audio.play(t, 0);
        refreshDock();
        refreshDrawer();
    }

    private void togglePlay() {
        if (audio.current == null) return;
        cancelFade();
        audio.setFadeMultiplier(1.0);
        isPlaying = !isPlaying;
        if (isPlaying) {
            audio.setVolume(volume, muted);
            audio.play(audio.current, elapsedSec);
        } else {
            sessionSeedEligible = false;
            audio.pause();
        }
        refreshDock();
        refreshCurrentView();
    }

    private void seekCurrentTrack(int targetSec) {
        if (audio.current == null) return;
        sessionSeedEligible = false;
        elapsedSec = Math.max(0, Math.min(audio.current.durationSec, targetSec));
        audio.seek(elapsedSec);
        refreshDock();
    }

    private void playNext() {
        if (audio.current == null) return;
        sessionSeedEligible = false;
        audio.stop();
        historyStack.push(audio.current);
        Models.Track nxt = !playNextQueue.isEmpty() ? playNextQueue.dequeue() : mainPlaylist.moveNext();
        if (nxt != null) startTrack(nxt, nxt == audio.current);
        refreshCurrentView();
    }

    private void playPrev() {
        if (audio.current == null) return;
        sessionSeedEligible = false;
        audio.stop();
        Models.Track p = mainPlaylist.movePrev();
        if (p != null) startTrack(p, p == audio.current);
        refreshCurrentView();
    }

    private void handleNaturalTrackEnd() {
        if (audio.current == null) return;
        final long sessionAtEnd = activePlaySessionId;
        Models.Track finished = audio.current;

        if (sessionAtEnd == activePlaySessionId && !sessionCompleted) {
            sessionCompleted = true;
            if (sessionSeedEligible) {
                seedTokens++;
                lblSeedDock.setText(String.valueOf(seedTokens));
                saveState();
                toast("Song finished • +1 Seed (" + seedTokens + ")");
            }
        }
        historyStack.push(finished);

        if (sleepWaitingForSongEnd) {
            sleepWaitingForSongEnd = false;
            sleepActive = false;
            isPlaying = false;
            elapsedSec = finished.durationSec;
            audio.pause();
            toast("Sleep timer paused after song finished");
            refreshDock();
            refreshCurrentView();
            return;
        }

        Models.Track nxt = !playNextQueue.isEmpty() ? playNextQueue.dequeue() : mainPlaylist.moveNext();
        if (nxt != null) {
            startTrack(nxt, false);
        } else {
            isPlaying = false;
        }
        refreshCurrentView();
    }

    // ==================== STUDY MODE ENGINE ====================

    private void startStudySession(int minutes, int breakMinutes) {
        studyPlannedMinutes = minutes;
        studyBreakMinutes = breakMinutes;
        studyInBreak = false;
        studyPaused = false;
        studyActive = true;
        studyEndEpochMs = System.currentTimeMillis() + minutes * 60_000L;
        toast("Study Mode started (" + minutes + "m)");
        refreshDock();
    }

    private void startStudyBreak(int breakMinutes) {
        studyInBreak = true;
        studyPaused = false;
        studyActive = true;
        studyEndEpochMs = System.currentTimeMillis() + breakMinutes * 60_000L;
        toast("Break started (" + breakMinutes + "m)");
        refreshDock();
    }

    private void toggleStudyPause() {
        if (!studyActive) return;
        if (studyPaused) {
            studyPaused = false;
            studyEndEpochMs = System.currentTimeMillis() + studyPausedRemainingMs;
        } else {
            studyPaused = true;
            studyPausedRemainingMs = Math.max(0, studyEndEpochMs - System.currentTimeMillis());
        }
        refreshDock();
    }

    private void cancelStudyMode() {
        if (!studyActive) return;
        studyActive = false;
        studyPaused = false;
        studyInBreak = false;
        toast("Study Mode cancelled");
        refreshDock();
        if (activeTab.equals("Settings")) switchTab("Settings");
    }

    private long getStudyRemainingSec() {
        if (!studyActive) return 0;
        long ms = studyPaused ? studyPausedRemainingMs : Math.max(0, studyEndEpochMs - System.currentTimeMillis());
        return (ms + 999) / 1000;
    }

    private void completeStudyTimer() {
        boolean wasBreak = studyInBreak;
        studyActive = false;
        studyPaused = false;
        studyInBreak = false;
        audio.playChime();

        if (wasBreak) {
            refreshDock();
            ThemedDialog dlg = new ThemedDialog("Break complete", "Ready for your next focus session?", 380);
            HBox actions = new HBox(10,
                ghostBtn("Close", this::closeModal),
                accentBtn("New Session", () -> { closeModal(); openStudyModeDialog(); })
            );
            actions.setAlignment(Pos.CENTER_RIGHT);
            dlg.body.getChildren().add(actions);
            dlg.show(null);
            return;
        }

        int bonus = Math.max(1, studyPlannedMinutes / 5);
        seedTokens += bonus;
        lblSeedDock.setText(String.valueOf(seedTokens));
        saveState();

        fadeOutAndPause(2500, () -> showStudyCompleteDialog(studyPlannedMinutes, bonus, studyBreakMinutes));
        refreshDock();
    }

    // ==================== SLEEP TIMER ENGINE ====================

    private void startSleepTimer(long totalSeconds) {
        cancelFade();
        audio.setFadeMultiplier(1.0);
        sleepWaitingForSongEnd = false;
        sleepActive = true;
        sleepEndEpochMs = System.currentTimeMillis() + totalSeconds * 1000L;
        toast("Sleep timer set: " + formatHMS(totalSeconds));
        refreshDock();
    }

    private void cancelSleepTimer(boolean showToast) {
        cancelFade();
        audio.setFadeMultiplier(1.0);
        sleepActive = false;
        sleepWaitingForSongEnd = false;
        if (showToast) toast("Sleep timer cancelled");
        refreshDock();
    }

    private long getSleepRemainingSec() {
        if (!sleepActive) return 0;
        long ms = Math.max(0, sleepEndEpochMs - System.currentTimeMillis());
        return (ms + 999) / 1000;
    }

    private void triggerSleepTimerEnd() {
        sleepActive = false;
        if (sleepFinishCurrentSong && isPlaying && audio.current != null) {
            sleepWaitingForSongEnd = true;
            toast("Sleep timer: finishing current song...");
            refreshDock();
            if (activeTab.equals("Settings")) updateSleepSettingsLabels();
            return;
        }
        fadeOutAndPause(5000, () -> {
            toast("Sleep timer complete • playback paused");
            if (activeTab.equals("Settings")) switchTab("Settings");
        });
        refreshDock();
    }

    private void fadeOutAndPause(double durationMs, Runnable afterPause) {
        cancelFade();
        if (!isPlaying || audio.current == null) {
            if (afterPause != null) afterPause.run();
            return;
        }
        sessionSeedEligible = false;
        final int steps = 40;
        final double stepMs = durationMs / steps;
        Timeline fade = new Timeline();
        for (int i = 0; i <= steps; i++) {
            final double mult = 1.0 - (i / (double) steps);
            fade.getKeyFrames().add(new KeyFrame(Duration.millis(i * stepMs), e -> audio.setFadeMultiplier(mult)));
        }
        fade.setOnFinished(e -> {
            activeFadeTimeline = null;
            isPlaying = false;
            audio.pause();
            audio.setFadeMultiplier(1.0);
            audio.setVolume(volume, muted);
            refreshDock();
            refreshCurrentView();
            if (afterPause != null) afterPause.run();
        });
        activeFadeTimeline = fade;
        fade.play();
    }

    private void cancelFade() {
        if (activeFadeTimeline != null) {
            activeFadeTimeline.stop();
            activeFadeTimeline = null;
        }
    }

    // ==================== SYSTEM-CLOCK MASTER TICKER ====================

    private void startClock() {
        Timeline tl = new Timeline(new KeyFrame(Duration.millis(250), e -> {
            if (isPlaying && audio.current != null) {
                elapsedSec = Math.min(audio.current.durationSec, audio.getElapsedSec());
            }
            if (studyActive && !studyPaused && System.currentTimeMillis() >= studyEndEpochMs) {
                completeStudyTimer();
            }
            if (sleepActive && System.currentTimeMillis() >= sleepEndEpochMs) {
                triggerSleepTimerEnd();
            }
            refreshDock();
            updateSleepSettingsLabels();
        }));
        tl.setCycleCount(Animation.INDEFINITE);
        tl.play();
    }

    private void updateSleepSettingsLabels() {
        if (lblSleepSettingsCountdown != null) {
            if (sleepWaitingForSongEnd) {
                lblSleepSettingsCountdown.setText("00:00:00");
                if (lblSleepSettingsStatus != null) lblSleepSettingsStatus.setText("Waiting for current song to finish...");
            } else if (sleepActive) {
                lblSleepSettingsCountdown.setText(formatHMS(getSleepRemainingSec()));
                if (lblSleepSettingsStatus != null) lblSleepSettingsStatus.setText("Timer running — fades out over 5s at 00:00:00");
            } else {
                lblSleepSettingsCountdown.setText("00:00:00");
            }
        }
    }

    private void startVisualizer() {
        Random rnd = new Random();
        new AnimationTimer() {
            double ph;
            @Override
            public void handle(long now) {
                if (visualizerCanvas == null) return;
                GraphicsContext gc = visualizerCanvas.getGraphicsContext2D();
                double w = visualizerCanvas.getWidth(), h = visualizerCanvas.getHeight();
                gc.clearRect(0, 0, w, h);
                ph += isPlaying ? 0.085 : 0.02;
                double gap = w / spectrumBars.length;
                Color c1 = Color.web(theme.accent), c2 = Color.web(theme.text);
                for (int i = 0; i < spectrumBars.length; i++) {
                    double tgt = isPlaying ? (0.25 + 0.6 * Math.abs(Math.sin(ph + i * 0.3)) + rnd.nextDouble() * 0.14)
                                           : (0.08 + 0.04 * Math.sin(ph + i * 0.25));
                    spectrumBars[i] += (tgt - spectrumBars[i]) * 0.16;
                    double bh = Math.max(4, spectrumBars[i] * (h - 6));
                    gc.setFill((i % 4 == 0 ? c2 : c1).deriveColor(0, 1, 1, 0.82));
                    gc.fillRoundRect(i * gap + 2, (h - bh) / 2, Math.max(4, gap - 5), bh, 6, 6);
                }
            }
        }.start();
    }

    private void refreshDock() {
        lblSeedDock.setText(String.valueOf(seedTokens));

        studyDockBox.setVisible(studyActive);
        studyDockBox.setManaged(studyActive);
        if (studyActive) {
            long rem = getStudyRemainingSec();
            String prefix = studyInBreak ? "BRK " : "";
            lblStudyDock.setText(prefix + formatStudyTime(rem));
            studyPauseGlyph.setContent(studyPaused ? I_PLAY : I_PAUSE);
        }

        boolean showSleep = sleepActive || sleepWaitingForSongEnd;
        lblSleepDock.setVisible(showSleep);
        lblSleepDock.setManaged(showSleep);
        if (sleepWaitingForSongEnd) {
            lblSleepDock.setText("SLEEP • SONG END");
        } else if (sleepActive) {
            lblSleepDock.setText("SLEEP " + formatHMS(getSleepRemainingSec()));
        }

        Models.Track cur = audio.current;
        boolean hasTrack = cur != null;
        btnPlayPause.setDisable(!hasTrack);
        btnPrev.setDisable(!hasTrack);
        btnNext.setDisable(!hasTrack);
        btnShuffle.setDisable(!hasTrack);
        scrubSlider.setDisable(!hasTrack);
        btnAddQDock.setVisible(hasTrack);
        btnAddQDock.setManaged(hasTrack);
        playGlyph.setContent(isPlaying ? I_PAUSE : I_PLAY);

        if (!hasTrack) {
            lblDockTitle.setText("Nothing playing");
            lblDockTitle.getStyleClass().setAll("text-muted");
            lblDockArtist.setText("Select a track to play");
            paintArt(dockArt, theme.surface, theme.elevated, null);
            lblTimeNow.setText("0:00");
            lblTimeTotal.setText("0:00");
            if (!scrubSlider.isValueChanging()) scrubSlider.setValue(0);
        } else {
            lblDockTitle.setText(cur.title);
            lblDockTitle.getStyleClass().setAll("text-primary");
            lblDockArtist.setText(cur.artist);
            paintArt(dockArt, cur.artA, cur.artB, cur.coverPath);
            if (!scrubSlider.isValueChanging()) {
                lblTimeNow.setText(fmt(elapsedSec));
                scrubSlider.setValue((elapsedSec * 100.0) / Math.max(1, cur.durationSec));
            }
            lblTimeTotal.setText(cur.formattedDuration());
        }
    }

    private void refreshCurrentView() {
        if (activeTab.equals("Home") && openedAlbum == null) populateHomeContent();
        else switchTab(activeTab);
        refreshDock();
        refreshDrawer();
    }

    private void updateDockToggleStyles() {
        btnQueueToggle.getStyleClass().remove("icon-btn-active");
        btnHistoryToggle.getStyleClass().remove("icon-btn-active");
        if (rightDrawerOpen) (rightDrawerMode.equals("Queue") ? btnQueueToggle : btnHistoryToggle).getStyleClass().add("icon-btn-active");
    }

    private void importAudioFile() {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(
            "Audio Files (*.mp3, *.m4a, *.aac, *.wav, *.mid, *.midi)",
            "*.mp3", "*.m4a", "*.aac", "*.wav", "*.mid", "*.midi"));
        File f = fc.showOpenDialog(stage);
        if (f == null) return;

        String defaultTitle = f.getName().replaceAll("(?i)\\.(mp3|m4a|aac|wav|midi?)$", "");
        ThemedDialog dlg = new ThemedDialog("Import Uploaded Song",
            "Confirm song details and designate a genre:", 450);

        TextField tfTitle = new TextField(defaultTitle);
        tfTitle.setPromptText("Song title");
        tfTitle.setFont(Models.Fonts.ui(13.5, false));
        tfTitle.getStyleClass().add("modal-input");

        TextField tfArtist = new TextField("Local Audio");
        tfArtist.setPromptText("Artist name");
        tfArtist.setFont(Models.Fonts.ui(13.5, false));
        tfArtist.getStyleClass().add("modal-input");

        TextField tfGenre = new TextField("Classical");
        tfGenre.setPromptText("Pick or type any genre...");
        tfGenre.setFont(Models.Fonts.ui(13.5, false));
        tfGenre.getStyleClass().add("modal-input");

        FlowPane genrePills = new FlowPane(8, 8);
        for (String g : getAvailableGenres()) {
            if (g.equals("All")) continue;
            genrePills.getChildren().add(pillBtn(g, () -> tfGenre.setText(g)));
        }

        Runnable doImport = () -> {
            String title = tfTitle.getText().trim().isEmpty() ? defaultTitle : tfTitle.getText().trim();
            String artist = tfArtist.getText().trim().isEmpty() ? "Local Audio" : tfArtist.getText().trim();
            String genre = tfGenre.getText().trim().isEmpty() ? "Custom" : tfGenre.getText().trim();
            closeModal();

            int dur = AudioEngine.probeDurationSec(f, 240);
            Models.Track t = new Models.Track("W" + System.currentTimeMillis(), title, artist, genre, dur,
                "#5BC0BE", "#D2C1B6", 80, 0, "", "", null);
            t.audioFile = f;
            t.isCustom = true;
            catalog.add(t);
            searchTrie.insert(t);
            mainPlaylist.insertAtHead(t);
            saveState();
            startTrack(t, false);
            toast("Imported '" + t.title + "' (" + t.genre + ")");
            refreshCurrentView();
        };
        tfGenre.setOnAction(e -> doImport.run());

        HBox btns = new HBox(10, ghostBtn("Cancel", this::closeModal), accentBtn("Import & Play", doImport));
        btns.setAlignment(Pos.CENTER_RIGHT);

        dlg.body.getChildren().addAll(
            labeledField("Title", tfTitle),
            labeledField("Artist", tfArtist),
            labeledField("Genre", tfGenre),
            genrePills,
            btns
        );
        dlg.show(tfGenre::requestFocus);
    }

    private void deleteUploadedTrack(Models.Track t) {
        if (t == null || !t.isCustom) return;

        if (audio.current != null && (audio.current == t || (t.id != null && t.id.equals(audio.current.id)))) {
            cancelFade();
            audio.stop();
            audio.current = null;
            isPlaying = false;
            elapsedSec = 0;
            sessionSeedEligible = false;
        }

        catalog.removeTrack(t);
        searchTrie.delete(t);
        mainPlaylist.removeTrack(t);
        playNextQueue.removeTrack(t);
        historyStack.removeTrack(t);
        for (Models.Playlist pl : userPlaylists) {
            pl.tracks.removeTrack(t);
        }

        saveState();
        if (floatingSearchOverlay != null && floatingSearchOverlay.isVisible() && modalSearchField != null) {
            populateModalSearch(modalSearchField.getText().trim());
        }
        toast("Removed '" + t.title + "' from library");
        refreshCurrentView();
    }

    private void setupKeys(Scene sc) {
        sc.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                if (modalOverlay.isVisible()) { closeModal(); e.consume(); }
                else if (floatingSearchOverlay.isVisible()) { closeFloatingSearch(); e.consume(); }
            } else if (e.isControlDown() && e.getCode() == KeyCode.K) { openFloatingSearch(); e.consume(); }
            else if (e.isControlDown() && e.getCode() == KeyCode.RIGHT && audio.current != null) { playNext(); e.consume(); }
            else if (e.isControlDown() && e.getCode() == KeyCode.LEFT && audio.current != null) { playPrev(); e.consume(); }
            else if (e.getCode() == KeyCode.SPACE && audio.current != null && !(sc.getFocusOwner() instanceof TextInputControl)) { togglePlay(); e.consume(); }
        });
    }

    // ==================== SPLASH, TOASTS & STYLING ====================

    private StackPane buildSplash() {
        StackPane sp = new StackPane();
        sp.setStyle("-fx-background-color: #0B0B0D;");
        Circle r1 = new Circle(48, Color.TRANSPARENT);
        r1.setStroke(Color.web("#FF8000", 0.45)); r1.setStrokeWidth(2);
        ScaleTransition st = new ScaleTransition(Duration.millis(650), r1);
        st.setFromX(0.88); st.setFromY(0.88); st.setToX(1.3); st.setToY(1.3);
        st.setAutoReverse(true); st.setCycleCount(Animation.INDEFINITE);
        st.play();
        Node mark = buildAppLogo(32, theme.accent);
        Label lb = new Label("FLITT.SS"); lb.setFont(Models.Fonts.display(32)); lb.setStyle("-fx-text-fill: #D2C1B6;");
        VBox bx = new VBox(12, new StackPane(r1, mark), lb); bx.setAlignment(Pos.CENTER);
        sp.getChildren().add(bx);
        return sp;
    }

    private void dismissSplash(StackPane sp) {
        PauseTransition w = new PauseTransition(Duration.millis(750));
        w.setOnFinished(e -> fadeNode(sp, 0, 420, () -> clippedFrame.getChildren().remove(sp)));
        w.play();
    }

    private void toast(String msg) {
        Label t = new Label(msg);
        t.setFont(Models.Fonts.ui(13, true));
        t.setPadding(new Insets(9, 18, 9, 18));
        t.setStyle("-fx-background-color:" + theme.accent + ";-fx-text-fill:" + theme.btnText + ";-fx-background-radius:20;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.45),14,0,0,4);");
        t.setOpacity(0); t.setTranslateY(14);
        toastLayer.getChildren().add(t);
        FadeTransition in = new FadeTransition(Duration.millis(320), t); in.setToValue(1); in.setInterpolator(Interpolator.EASE_BOTH);
        TranslateTransition sl = new TranslateTransition(Duration.millis(320), t); sl.setToY(0); sl.setInterpolator(Interpolator.EASE_BOTH);
        FadeTransition out = new FadeTransition(Duration.millis(340), t); out.setToValue(0); out.setInterpolator(Interpolator.EASE_BOTH);
        SequentialTransition seq = new SequentialTransition(new ParallelTransition(in, sl), new PauseTransition(Duration.seconds(2.1)), out);
        seq.setOnFinished(e -> toastLayer.getChildren().remove(t));
        seq.play();
    }

    private void applyTheme() {
        applyShadowShellStyle(stage != null && stage.isMaximized());
        if (stage != null) applyWindowIcon(stage, theme.accent);
        shell.setStyle("-fx-background-color:" + theme.canvas + ";");
        titleBar.setStyle("-fx-background-color:" + theme.deep + ";-fx-border-color:" + theme.elevated + ";-fx-border-width:0 0 1 0;");
        sidebar.setStyle("-fx-background-color:" + theme.deep + ";-fx-border-color:" + theme.elevated + ";-fx-border-width:0 1 0 0;");
        rightDrawer.setStyle("-fx-background-color:" + theme.deep + ";-fx-border-color:" + theme.elevated + ";-fx-border-width:0 0 0 1;");
        transportDock.setStyle("-fx-background-color:" + theme.deep + ";-fx-border-color:" + theme.elevated + ";-fx-border-width:1 0 0 0;");
        topHandlePill.setFill(Color.web(theme.accent));
        navIndicator.setFill(Color.web(theme.accent));
        navIndicator.setEffect(new DropShadow(8, Color.web(theme.accent, 0.7)));

        String css =
            ".text-primary{-fx-text-fill:" + theme.text + ";}" +
            ".text-muted{-fx-text-fill:" + theme.muted + ";}" +
            ".accent-text{-fx-text-fill:" + theme.accent + ";}" +
            ".accent-svg{-fx-fill:" + theme.accent + ";}" +
            ".error-text{-fx-text-fill:#FF6B6B;}" +
            ".surface-card,.album-card{-fx-background-color:" + theme.surface + ";-fx-background-radius:16;-fx-border-color:" + theme.elevated + ";-fx-border-radius:16;}" +
            ".playlist-card-selected{-fx-background-color:" + theme.elevated + ";-fx-background-radius:16;-fx-border-color:" + theme.accent + ";-fx-border-width:1.5;-fx-border-radius:16;}" +
            ".album-card:hover{-fx-background-color:" + theme.elevated + ";}" +
            ".hero-card{-fx-background-color:linear-gradient(to bottom right," + theme.elevated + "," + theme.surface + "," + theme.canvas + ");-fx-background-radius:20;-fx-border-color:" + theme.elevated + ";-fx-border-radius:20;}" +
            ".floating-modal{-fx-background-color:" + theme.canvas + ";-fx-background-radius:20;-fx-border-color:" + theme.accent + ";-fx-border-radius:20;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.65),28,0,0,10);}" +
            ".modal-input{-fx-background-color:" + theme.surface + ";-fx-text-fill:" + theme.text + ";-fx-prompt-text-fill:" + theme.muted + ";-fx-background-radius:12;-fx-border-color:" + theme.elevated + ";-fx-border-radius:12;-fx-padding:9 12 9 12;}" +
            ".modal-input:focused{-fx-border-color:" + theme.accent + ";}" +
            ".themed-checkbox{-fx-text-fill:" + theme.text + ";}" +
            ".themed-checkbox .box{-fx-background-color:" + theme.canvas + ";-fx-border-color:" + theme.elevated + ";-fx-border-radius:5;-fx-background-radius:5;}" +
            ".themed-checkbox:selected .box{-fx-background-color:" + theme.accent + ";-fx-border-color:" + theme.accent + ";}" +
            ".themed-checkbox:selected .mark{-fx-background-color:" + theme.btnText + ";}" +
            ".search-bar-box{-fx-background-color:" + theme.surface + ";-fx-background-radius:22;-fx-border-color:" + theme.elevated + ";-fx-border-radius:22;}" +
            ".search-bar-box .svg-icon{-fx-fill:" + theme.accent + ";}" +
            ".search-input-clean{-fx-background-color:transparent;-fx-text-fill:" + theme.text + ";-fx-prompt-text-fill:" + theme.muted + ";-fx-padding:8 4 8 4;}" +
            ".float-search-btn{-fx-background-color:" + theme.accent + ";-fx-background-radius:50;-fx-min-width:44px;-fx-min-height:44px;-fx-max-width:44px;-fx-max-height:44px;-fx-border-color:" + theme.canvas + ";-fx-border-width:2px;-fx-border-radius:50;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.5),14,0.15,0,4);}" +
            ".float-search-btn:hover{-fx-background-color:" + theme.text + ";}" +
            ".float-search-btn .svg-icon{-fx-fill:" + theme.btnText + ";}" +
            ".float-search-btn:hover .svg-icon{-fx-fill:" + theme.canvas + ";}" +
            ".nav-btn{-fx-background-color:transparent;-fx-text-fill:" + theme.muted + ";-fx-background-radius:12;}" +
            ".nav-btn .svg-icon{-fx-fill:" + theme.muted + ";}" +
            ".nav-btn:hover{-fx-background-color:" + theme.surface + ";-fx-text-fill:" + theme.text + ";}" +
            ".nav-btn:hover .svg-icon{-fx-fill:" + theme.text + ";}" +
            ".nav-btn-active{-fx-background-color:" + theme.surface + ";-fx-text-fill:" + theme.accent + ";}" +
            ".nav-btn-active .svg-icon{-fx-fill:" + theme.accent + ";}" +
            ".track-row{-fx-background-color:transparent;-fx-background-radius:12;}" +
            ".track-row:hover{-fx-background-color:" + theme.surface + ";}" +
            ".track-row-active{-fx-background-color:" + theme.elevated + ";-fx-background-radius:12;}" +
            ".drag-grip{-fx-fill:" + theme.muted + ";-fx-opacity:0.55;}" +
            ".track-row:hover .drag-grip,.queue-row-dragging .drag-grip{-fx-fill:" + theme.accent + ";-fx-opacity:1.0;}" +
            ".queue-row-dragging{-fx-background-color:" + theme.elevated + ";-fx-background-radius:12;-fx-border-color:" + theme.accent + ";-fx-border-width:1.2;-fx-border-radius:12;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.48),16,0.12,0,6);}" +
            ".queue-remove-btn{-fx-opacity:0.45;}" +
            ".track-row:hover .queue-remove-btn,.queue-remove-btn:hover{-fx-opacity:1.0;}" +
            ".queue-remove-btn:hover .svg-icon{-fx-fill:#FF6B6B;}" +
            ".play-fab{-fx-background-color:" + theme.accent + ";-fx-background-radius:50;-fx-effect:dropshadow(gaussian," + theme.accent + ",14,0.12,0,2);}" +
            ".play-fab .svg-icon{-fx-fill:" + theme.btnText + ";}" +
            ".play-fab:disabled{-fx-opacity:0.42;}" +
            ".icon-btn{-fx-background-color:transparent;-fx-background-radius:18;}" +
            ".icon-btn:hover{-fx-background-color:" + theme.surface + ";}" +
            ".icon-btn .svg-icon{-fx-fill:" + theme.text + ";}" +
            ".icon-btn:disabled{-fx-opacity:0.35;}" +
            ".icon-btn-active{-fx-background-color:" + theme.surface + ";}" +
            ".icon-btn-active .svg-icon{-fx-fill:" + theme.accent + ";}" +
            ".mini-icon-btn{-fx-background-color:transparent;-fx-padding:2 4 2 4;-fx-background-radius:10;}" +
            ".mini-icon-btn:hover{-fx-background-color:" + theme.elevated + ";}" +
            ".mini-icon-btn .svg-icon{-fx-fill:" + theme.text + ";}" +
            ".seed-pill,.timer-pill{-fx-background-color:" + theme.surface + ";-fx-background-radius:16;-fx-padding:4 10 4 10;-fx-border-color:" + theme.elevated + ";-fx-border-radius:16;}" +
            ".accent-btn{-fx-background-color:" + theme.accent + ";-fx-text-fill:" + theme.btnText + ";-fx-background-radius:20;-fx-padding:8 18 8 18;}" +
            ".ghost-btn{-fx-background-color:" + theme.surface + ";-fx-text-fill:" + theme.text + ";-fx-background-radius:20;-fx-border-color:" + theme.elevated + ";-fx-border-radius:20;-fx-padding:8 15 8 15;}" +
            ".ghost-btn:hover{-fx-background-color:" + theme.elevated + ";}" +
            ".ghost-btn .svg-icon{-fx-fill:" + theme.text + ";}" +
            ".mini-pill{-fx-background-color:" + theme.surface + ";-fx-text-fill:" + theme.text + ";-fx-background-radius:14;-fx-padding:5 11 5 11;}" +
            ".mini-pill:hover,.pill-active{-fx-background-color:" + theme.accent + ";-fx-text-fill:" + theme.btnText + ";}" +
            ".pill-badge{-fx-background-color:" + theme.canvas + ";-fx-text-fill:" + theme.accent + ";-fx-background-radius:10;-fx-padding:3 8 3 8;}" +
            ".slider .track{-fx-background-color:" + theme.elevated + ";-fx-pref-height:4px;-fx-background-radius:4;}" +
            ".slider .thumb{-fx-background-color:" + theme.accent + ";-fx-pref-width:12px;-fx-pref-height:12px;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.45),6,0,0,1);}" +
            ".scroll-bar:vertical{-fx-background-color:transparent;-fx-pref-width:6px;}" +
            ".scroll-bar:vertical .thumb{-fx-background-color:" + theme.elevated + ";-fx-background-radius:6;}" +
            ".scroll-bar .increment-button,.scroll-bar .decrement-button{-fx-padding:0;-fx-opacity:0;}" +
            ".context-menu{-fx-background-color:" + theme.canvas + ";-fx-background-radius:14;-fx-border-color:" + theme.elevated + ";-fx-border-radius:14;-fx-padding:6;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.55),18,0,0,6);}" +
            ".menu-item{-fx-background-color:transparent;-fx-background-radius:9;-fx-padding:7 14 7 14;}" +
            ".menu-item .label{-fx-text-fill:" + theme.text + ";-fx-font-size:12.5px;}" +
            ".menu-item:focused,.menu-item:hover{-fx-background-color:" + theme.elevated + ";}" +
            ".menu-item:focused .label,.menu-item:hover .label{-fx-text-fill:" + theme.accent + ";}" +
            ".danger-menu-item .label{-fx-text-fill:#FF6B6B;}" +
            ".danger-menu-item:focused .label,.danger-menu-item:hover .label{-fx-text-fill:#FF8787;}" +
            ".context-menu .separator:horizontal .line{-fx-border-color:" + theme.elevated + ";-fx-border-width:1 0 0 0;}";

        scene.getStylesheets().setAll("data:text/css;charset=utf-8," + URLEncoder.encode(css, StandardCharsets.UTF_8).replace("+", "%20"));
        updateDockToggleStyles();
        Platform.runLater(() -> {
            updateSliderFill(scrubSlider);
            updateSliderFill(volumeSlider);
        });
    }

    // ==================== SMALL UI & FORMAT HELPERS ====================

    private StackPane artTile(double sz, String a, String b) {
        return artTile(sz, a, b, null);
    }

    private StackPane artTile(double sz, String a, String b, String coverPath) {
        StackPane p = new StackPane();
        p.setPrefSize(sz, sz); p.setMinSize(sz, sz); p.setMaxSize(sz, sz);
        paintArt(p, a, b, coverPath);
        return p;
    }

    private void paintArt(StackPane p, String a, String b, String coverPath) {
        double sz = p.getPrefWidth();
        double radius = sz > 90 ? 16 : 10;
        if (coverPath != null && !coverPath.isBlank()) {
            File f = new File(coverPath);
            if (f.exists()) {
                p.setStyle("-fx-background-color: transparent;");
                p.getChildren().setAll(buildCoverView(coverPath, sz, radius));
                return;
            }
        }
        p.setStyle("-fx-background-color:linear-gradient(to bottom right," + a + "," + b + ");-fx-background-radius:" + (int) radius + ";");
        p.getChildren().setAll(new Circle(sz * 0.16, Color.web("#FFFFFF", 0.2)));
    }

    private String chooseAndSaveAlbumCover(Window ownerWindow, String albumName) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select Album Cover");
        chooser.getExtensionFilters().add(
            new FileChooser.ExtensionFilter("Image Files", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp")
        );
        File selected = chooser.showOpenDialog(ownerWindow);
        if (selected == null) return null;
        try {
            java.nio.file.Path coversDir = java.nio.file.Paths.get("covers");
            Files.createDirectories(coversDir);
            String name = selected.getName();
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".png";
            String safeKey = albumName.replaceAll("[^a-zA-Z0-9_-]", "_");
            java.nio.file.Path target = coversDir.resolve(safeKey + "_" + System.currentTimeMillis() + ext);
            Files.copy(selected.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
            return target.toAbsolutePath().toString();
        } catch (IOException ex) {
            toast("Failed to save cover image");
            return null;
        }
    }

    private ImageView buildCoverView(String coverPath, double size, double radius) {
        ImageView iv = new ImageView();
        iv.setFitWidth(size);
        iv.setFitHeight(size);
        iv.setPreserveRatio(false);
        iv.setSmooth(true);
        File f = new File(coverPath);
        if (f.exists()) {
            Image img = new Image(f.toURI().toString(), size * 2, size * 2, true, true);
            iv.setImage(img);
            double w = img.getWidth(), h = img.getHeight();
            if (w > 0 && h > 0) {
                double side = Math.min(w, h);
                iv.setViewport(new Rectangle2D((w - side) / 2, (h - side) / 2, side, side));
            }
        }
        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(radius * 2);
        clip.setArcHeight(radius * 2);
        iv.setClip(clip);
        return iv;
    }

    private SVGPath svg(String path, double sz) {
        SVGPath s = new SVGPath();
        s.setContent(path);
        s.getStyleClass().add("svg-icon");
        double sc = sz / 24.0;
        s.setScaleX(sc); s.setScaleY(sc);
        return s;
    }

    private Button createIconBtn(String path, double sz, String tip) {
        Button b = new Button("", svg(path, sz));
        b.setTooltip(new Tooltip(tip));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("icon-btn");
        hoverAnim(b, 1.12);
        return b;
    }

    private Button createMiniIconBtn(String path, double sz, String tip, Runnable r) {
        Button b = new Button("", svg(path, sz));
        b.setTooltip(new Tooltip(tip));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("mini-icon-btn");
        b.setOnAction(e -> r.run());
        return b;
    }

    private Button accentBtn(String tx, Runnable r) {
        Button b = new Button(tx);
        b.setFont(Models.Fonts.ui(13, true));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("accent-btn");
        b.setOnAction(e -> r.run());
        hoverAnim(b, 1.04);
        return b;
    }

    private Button ghostBtn(String tx, Runnable r) {
        Button b = new Button(tx);
        b.setFont(Models.Fonts.ui(12.5, true));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("ghost-btn");
        b.setOnAction(e -> r.run());
        hoverAnim(b, 1.03);
        return b;
    }

    private Button pillBtn(String tx, Runnable r) {
        Button b = new Button(tx);
        b.setFont(Models.Fonts.ui(11.5, true));
        b.setCursor(Cursor.HAND);
        b.getStyleClass().add("mini-pill");
        b.setOnAction(e -> r.run());
        hoverAnim(b, 1.05);
        return b;
    }

    private Label sectionLbl(String tx) {
        Label l = new Label(tx);
        l.setFont(Models.Fonts.display(12.5));
        l.getStyleClass().add("accent-text");
        return l;
    }

    private Label mutedLbl(String tx) {
        Label l = new Label(tx);
        l.setFont(Models.Fonts.ui(12, false));
        l.setWrapText(true);
        l.getStyleClass().add("text-muted");
        return l;
    }

    private void hoverAnim(Node n, double scale) {
        n.setOnMouseEntered(e -> scaleNode(n, scale, 360));
        n.setOnMouseExited(e -> scaleNode(n, 1.0, 380));
    }

    private void scaleNode(Node n, double to, double ms) {
        ScaleTransition st = new ScaleTransition(Duration.millis(ms), n);
        st.setToX(to); st.setToY(to); st.setInterpolator(Interpolator.EASE_BOTH);
        st.play();
    }

    private void fadeNode(Node n, double to, double ms, Runnable done) {
        FadeTransition ft = new FadeTransition(Duration.millis(ms), n);
        ft.setToValue(to); ft.setInterpolator(Interpolator.EASE_BOTH);
        if (done != null) ft.setOnFinished(e -> done.run());
        ft.play();
    }

    private String fmt(int s) {
        return String.format("%d:%02d", Math.max(0, s) / 60, Math.max(0, s) % 60);
    }

    private String formatStudyTime(long totalSec) {
        long s = Math.max(0, totalSec);
        long hrs = s / 3600;
        long mins = (s % 3600) / 60;
        long secs = s % 60;
        return hrs > 0 ? String.format("%d:%02d:%02d", hrs, mins, secs) : String.format("%02d:%02d", mins, secs);
    }

    private String formatHMS(long totalSec) {
        long s = Math.max(0, totalSec);
        return String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60);
    }

    private int parseStrictInt(String raw, int fallback) {
        if (raw == null) return fallback;
        String s = raw.trim();
        if (s.isEmpty() || !s.matches("\\d+")) return fallback;
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }

    private int parseIntSafe(String raw, int fallback) {
        try { return Integer.parseInt(raw.trim()); } catch (Exception e) { return fallback; }
    }

    private Node buildAppLogo(double targetSize, String colorHex) {
        Image img = loadLogoImage(targetSize * 2);
        if (img != null && !img.isError()) {
            ImageView iv = new ImageView(img);
            iv.setFitWidth(targetSize);
            iv.setFitHeight(targetSize);
            iv.setPreserveRatio(true);
            iv.setSmooth(true);
            return iv;
        }
        SVGPath fallback = svg(I_LOGO, targetSize);
        if (colorHex != null) fallback.setFill(Color.web(colorHex));
        return fallback;
    }

    private void applyWindowIcon(Stage s, String accentHex) {
        Image img = loadLogoImage(64);
        if (img != null && !img.isError()) {
            s.getIcons().setAll(img);
            return;
        }
        Node iconNode = buildAppLogo(64, accentHex);
        SnapshotParameters sp = new SnapshotParameters();
        sp.setFill(Color.TRANSPARENT);
        s.getIcons().setAll(iconNode.snapshot(sp, null));
    }

    private Image loadLogoImage(double size) {
    try {
        File appDir = new File(
            App.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()
        ).getParentFile().getParentFile();

        File localPng = new File(appDir, "FLITT.ss.png");

        if (localPng.exists()) {
            return new Image(localPng.toURI().toString(), size, size, true, true);
        }

        java.nio.file.Path svgPath = new File(appDir, "FLITT.ss.svg").toPath();

        if (Files.exists(svgPath)) {
            String xml = Files.readString(svgPath);
            int idx = xml.indexOf("data:image/");
            if (idx != -1) {
                int comma = xml.indexOf(",", idx);
                int endQuote = xml.indexOf("\"", comma);
                if (endQuote == -1) endQuote = xml.indexOf("'", comma);
                if (comma != -1 && endQuote != -1) {
                    String b64 = xml.substring(comma + 1, endQuote)
                        .replaceAll("\\s+", "");
                    byte[] bytes = Base64.getDecoder().decode(b64);
                    return new Image(new ByteArrayInputStream(bytes),
                        size, size, true, true);
                }
            }
        }
    } catch (Exception ignored) { }

    return null;
}

    public static void main(String[] args) { launch(args); }
}