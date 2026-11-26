# wattarbeiter

**Starte Leistungsintervalle spontan auf deinem Hammerhead Karoo.** Wenn die Strecke passt, wählst du direkt auf der Datenseite eine Vorlage. Während der Belastung siehst du Restzeit, aktuelle 3-Sekunden-Leistung und deinen Zielbereich auf einen Blick. Zur nächsten Belastung kommst du mit einem Fingertipp.

[APK herunterladen](https://github.com/jlojkasek/wattarbeiter/releases/latest/download/wattarbeiter.apk) · [Releases und Änderungen](https://github.com/jlojkasek/wattarbeiter/releases)

<p>
  <img src="docs/screenshots/intervall.png" alt="Laufendes Intervall mit Restzeit, Leistungsziel, Herzfrequenz und Kadenz" width="230">
  <img src="docs/screenshots/erholung.png" alt="Erholung nach Ablauf der Sollzeit, mit Schaltflächen zum Wiederholen und Auswählen" width="230">
  <img src="docs/screenshots/einstellungen.png" alt="wattarbeiter-Einstellungen für Karoo-Runden, Smarttrainer-Beta und Intervallvorlagen" width="230">
</p>

## Installieren und losfahren

1. Öffne auf deinem Smartphone die Seite mit dem [aktuellen Release](https://github.com/jlojkasek/wattarbeiter/releases/latest). Halte den Link zu `wattarbeiter.apk` gedrückt und teile ihn mit der Hammerhead Companion App. Bestätige die Installation am Karoo. Dieser Installationsweg ist für den Karoo der neuesten Generation dokumentiert. [Hammerhead-Anleitung](https://support.hammerhead.io/hc/en-us/articles/31576497036827-Companion-App-Sideloading)
2. Füge in deinem Fahrprofil eine Datenseite hinzu und platziere **wattarbeiter** als einziges Datenfeld darauf.
3. Starte die Fahrtaufzeichnung und tippe auf eine Vorlage. Ein Signalton meldet den Wechsel zwischen Belastung und Erholung. Eine Fahrtpause hält den Timer an.
4. Nach der Sollzeit läuft die Erholung mit einem Plus weiter. Tippe auf **Start**, um die letzte Vorlage zu wiederholen, auf **Auswahl**, um eine andere Vorlage zu wählen, oder auf **Erholung beenden**, um frei weiterzufahren.

Bei einem neuen Release bietet der Karoo das Update in den Details der installierten Erweiterung an. Bestätige es dort am Gerät. [Hammerhead-Anleitung zu Updates](https://support.hammerhead.io/hc/en-us/articles/31576497036827-Companion-App-Sideloading)

Wenn du noch **v0.1.0** verwendest, installiere die aktuelle APK einmal neu. Seit **v0.1.1** heißt das Android-Paket `io.github.jlojkasek.wattarbeiter`. Übertrage eigene Vorlageneinstellungen bei Bedarf von Hand, entferne die alte Installation und füge das Datenfeld bei Bedarf erneut zum Fahrprofil hinzu.

## Vorlagen und Einstellungen

| Vorlage | Belastung | Erholung |
| --- | --- | --- |
| VO₂max | 4 min | 2 min |
| Aerobe Leistung | 8 min | 2 min |
| Schwelle | 16 min | 3 min |
| 30/15 | 13 × 30 s, dazwischen 15 s locker | 3 min nach der Serie |
| Sprint | 30 s maximal | 4 min |
| Tempo | 20 min | 3 min |
| Sweetspot | 10 min | 5 min |

In den Einstellungen kannst du Belastungsdauer, Wattziel und Erholung pro Vorlage anpassen. Auf der Datenseite zeigt der Marker deine Position zum Zielkorridor. Außerhalb des Korridors steht daneben, wie viele Watt bis zur nächsten Zielgrenze fehlen oder darüber liegen. Wenn Sensorwerte vorliegen, siehst du auch Herzfrequenz und Kadenz.

Die Vorlagen zählen gestartete Intervalle pro Fahrt. Bei **30/15** wechseln kurze Belastung und Erholung automatisch, und die Anzeige zählt Serien und Wiederholungen. Wenn du Karoo-Runden aktivierst, markieren sie die längeren Phasen. Eine 30/15-Serie bleibt als Einheit zusammen.

Die 4-, 8- und 16-Minuten-Formate orientieren sich an [Seiler et al.](https://pubmed.ncbi.nlm.nih.gov/21812820/), 30/15 an [Rønnestad et al.](https://pubmed.ncbi.nlm.nih.gov/31977120/) und die Sprintdauer am [untersuchten 30-s-Sprintformat](https://pubmed.ncbi.nlm.nih.gov/31250088/). Wattziele, Erholungswerte und die Vorlagen für Tempo und Sweetspot sind anpassbare App-Vorgaben.

### Smarttrainer-Beta

Aktiviere **Smarttrainer (Beta)**, erlaube Bluetooth und wähle einen FTMS-Trainer aus. Starte die Aufzeichnung in einem Indoor-Profil und tippe auf **ERG verbinden**. Wenn Zwift oder eine andere App den Trainer bereits steuert, gib ihn dort zuerst frei.

Die Beta ist standardmäßig aus. Sie regelt bei längeren Intervallen und in der Erholung die Leistung per FTMS. Sprint und 30/15 fährst du in der Beta frei nach Anzeige. Nach Fahrtpause, Fahrtende oder Verbindungsverlust gibst du die Steuerung erneut frei. Für die Leistungsaufzeichnung benötigt Karoo OS eine eigene Leistungsquelle, etwa denselben Trainer als ANT+-Leistungssensor.

## Für Entwickler:innen

Lokaler Build mit JDK 17 oder neuer und Android SDK 35.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Neue Releases werden aus Tags im Format `vMAJOR.MINOR.PATCH` gebaut. Aktualisiere zuerst `versionName` und den aufsteigenden `versionCode` in [app/build.gradle.kts](app/build.gradle.kts). Verwende beim Taggen einen annotierten Tag mit den Release-Hinweisen. Der [Release-Workflow](.github/workflows/release.yml) testet und signiert die APK und veröffentlicht das dazugehörige Karoo-Manifest. Für Updates müssen Release-Paket-ID und Signaturschlüssel gleich bleiben.

wattarbeiter steht unter [Apache 2.0](LICENSE). Das mitgelieferte [Karoo-SDK](vendor/karoo-ext/UPSTREAM.md) behält seine ursprünglichen Lizenz- und Copyright-Hinweise.
