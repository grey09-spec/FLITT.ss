<p align="center">
  <img src="FLITT.ss.png" alt="FLITT.ss logo" width="160">
</p>

<h1 align="center">FLITT.ss</h1>

<p align="center">
  A music player for studying and unwinding, built in Java with hand-written data structures.
</p>

<p align="center">
  <a href="https://github.com/grey09-spec/FLITT.ss/releases/latest"><b>⬇ Download the latest release</b></a>
</p>

---

## About

**FLITT.ss** is a desktop music player made for students. It's designed to help you focus, relax, and get through study sessions, with a dark black-and-orange interface and a hummingbird-on-a-treble-clef logo.

It started as a Data Structures and Algorithms group project. Every core feature is powered by a data structure we wrote ourselves, **without using `java.util` collections**.

## Features

- **Playlist navigation:** move through songs with Next / Previous
- **Play Next queue:** line up songs to play right after the current one
- **Play history:** see what you've listened to and go back to it
- **Search bar with autocomplete:** find songs quickly as you type
- **Hummingbird Mode:** a one-click mode that plays mostly lo-fi tracks for studying
- **Seeds:** earn 1 seed for every song you play, then spend seeds on color themes
- **Saved progress:** your data is kept between sessions in `flitt_save.properties`

## Download and run (Windows)

No Java installation needed.

1. Go to the [**Releases**](https://github.com/grey09-spec/FLITT.ss/releases) page.
2. Download `FLITT-v1.0.0-windows.zip`.
3. **Extract** the zip to a normal folder such as Desktop or Documents. Don't run it from inside the zip.
4. Open the extracted `Flitt` folder and double-click **`Flitt.exe`**.

> **Windows warning?** If you see "Windows protected your PC", click **More info → Run anyway**. The app isn't code-signed, so Windows shows this for new apps.

> **Tip:** Don't extract into `Program Files`. FLITT.ss saves its data next to the app, so it needs a folder you can write to.

## Data structures used

All structures are implemented from scratch.

| Feature | Data structure |
|---|---|
| Main song list (Next / Previous) | Doubly linked list |
| "Play Next" queue | Linked-list queue |
| Play history | Stack |
| Song names / search list | Dynamic array |
| Search autocomplete | Trie (tree) |

## Build from source

**Requirements:** JDK 17 or newer and [Maven](https://maven.apache.org/).

```bash
git clone https://github.com/grey09-spec/FLITT.ss.git
cd FLITT.ss
mvn clean package
java -jar target/<your-jar-name>.jar
```

To create the standalone Windows app (bundles its own Java runtime):

```bash
jpackage --type app-image --name Flitt --input <folder-with-jar> --main-jar <your-jar-name>.jar --icon FLITT.ss.ico --app-version 1.0.0 --dest dist
```

## Project structure

```
FLITT.ss/
├── src/            Java source code
├── pom.xml         Maven build file
├── FLITT.ss.ico    App icon
├── FLITT.ss.png    Logo
└── README.md
```

## Team

Made by the FLITT.ss group for our Data Structures course.

<!-- Add member names, e.g. - Name (GitHub: @username) -->

## Notes

- Add your own music files to use the player. Please only use songs you have the right to use.
- FLITT.ss is a school project and isn't affiliated with any music service.
