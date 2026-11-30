package com.metamong.memorytrace.judge;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** judge는 게임과 검증기가 함께 쓰는 순수 로직이다. 스프링·JPA·다른 패키지에 의존하지 않는다. */
class JudgeDependencyTest {

    private static final Path SOURCES = Path.of("src/main/java/com/metamong/memorytrace/judge");
    private static final Pattern OUTSIDE = Pattern.compile(
            "org\\.springframework|jakarta\\.|org\\.hibernate|lombok|com\\.metamong\\.memorytrace\\.(?!judge\\b)\\w+");

    @Test
    @DisplayName("judge 소스는 JDK(java.*)만 import하고 바깥 패키지를 참조하지 않는다")
    void dependsOnlyOnTheJdk() throws IOException {
        List<Path> files;
        try (Stream<Path> found = Files.walk(SOURCES)) {
            files = found.filter(path -> path.toString().endsWith(".java")).toList();
        }
        assertThat(files).isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path file : files) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                boolean foreignImport = line.startsWith("import ")
                        && !line.matches("import (static )?java\\..*");
                if (foreignImport || OUTSIDE.matcher(line).find()) {
                    violations.add(file.getFileName() + ": " + line.strip());
                }
            }
        }
        assertThat(violations).isEmpty();
    }
}
