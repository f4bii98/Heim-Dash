# HeimDash

## Bauen und aufs Tablet bringen

Oft arbeiten mehrere Claude-Sessions gleichzeitig in diesem Checkout. Sie teilen sich `android/app/build/`, und der Mac hat nur 16 GB RAM.

- Zum Prüfen des eigenen Codes reichen `./gradlew :app:compileDebugKotlin` und die passenden Unit-Tests (`./gradlew :app:testDebugUnitTest --tests '…'`).
- Aufs Tablet nur mit `scripts/install-release.sh --fast`. Das ist die Release-Signatur ohne R8 und deutlich schneller. Die volle Variante ohne `--fast` ist nur für einen echten Release-Test nötig.
- Vor einem Build prüfen, ob schon einer läuft: `pgrep -f 'gradlew.*assemble'`. Läuft einer, warten, nicht parallel starten.
- Kein `--no-configuration-cache`, außer ein Fehler verlangt es.
- Nie deinstallieren: Auf dem Tablet liegen App-Daten (z. B. `files/ambient/`).
- Lokal braucht Gradle `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
