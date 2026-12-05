# Recipe Tree — Forge 1.20.1

共享源码位于 `../common/src/main/java`（通过 `sourceSets.main.java.srcDir` 挂入）。

```bash
./gradlew build      # build/libs/recipetree-0.1.0.jar
./gradlew runClient  # 需要 JEI 15.x（已作为 implementation 依赖）
```

- ForgeGradle 6.0.54 / Gradle 8.8 / Java 17
- 元数据：`src/main/resources/META-INF/mods.toml`
