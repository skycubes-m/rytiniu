# Project instructions

- This is a Java 25 Paper plugin. Keep plugin code under `src/main/java/ru/rytiniu` and resources under `src/main/resources`.
- Build and validate changes with `./gradlew build`.
- Paper API is a `compileOnly` dependency; do not package server API classes in the plugin JAR.
- Follow the existing Bukkit event, plugin lifecycle, and namespaced `PersistentDataContainer` patterns.
- Keep expensive world scans bounded. Avoid unbounded work, repeated block/entity scans, and particle bursts on the server tick thread.
- Do not advertise Folia support unless world and entity access is scheduled safely for every owning region; a region scheduler task must not access locations or entities owned by other regions.
- Preserve Russian player-facing text and existing item cooldown/config behavior unless the task specifically changes them.
- There are no automated test sources currently; run the Gradle build after Java changes.
