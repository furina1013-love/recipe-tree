# Recipe Tree — NeoForge 1.21.1

共享源码位于 `../common/src/main/java`（通过 `sourceSets.main.java.srcDir` 挂入）。

```bash
./gradlew build      # build/libs/recipetree-0.1.0.jar
./gradlew runClient  # 需要 JEI 19.x（compileOnly + runtimeOnly）
```

- ModDevGradle 2.0.144 / Gradle 9.2.1 / Java 21，NeoForge 21.1.248
- 元数据：`src/main/resources/META-INF/neoforge.mods.toml`（保留 1.21.1 必需的 modLoader/loaderVersion）
