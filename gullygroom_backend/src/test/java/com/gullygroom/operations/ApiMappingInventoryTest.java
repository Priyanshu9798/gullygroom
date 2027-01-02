package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.rate-limit.enabled=false")
class ApiMappingInventoryTest extends BrowserFixture {
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    void exportsCurrentApiMappings() throws Exception {
        var rows = new ArrayList<String>();
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            List<RequestMethod> methods = mapping.getMethodsCondition().getMethods().stream().sorted().toList();
            for (String route : mapping.getPatternValues()) {
                if (!route.startsWith("/api/v1/")) continue;
                for (RequestMethod method : methods) {
                    rows.add(method + "," + route + "," + handler.getBeanType().getSimpleName()
                        + "," + handler.getMethod().getName());
                }
            }
        });
        rows.sort(String::compareTo);
        assertThat(rows).hasSizeGreaterThan(200);
        assertThat(new HashSet<>(rows)).hasSize(rows.size());
        var documented = Files.readAllLines(Path.of("..", "docs", "backend-completion-api-inventory.csv"))
            .stream().skip(1).filter(line -> !line.isBlank()).map(line -> {
                var fields = line.split(",", 3);
                return fields[0].replace("\"", "") + "," + fields[1].replace("\"", "");
            }).toList();
        var current = rows.stream().map(line -> {
            var fields = line.split(",", 3);
            return fields[0] + "," + fields[1];
        }).toList();
        Path output = Path.of("target", "be8-current-api-mappings.csv");
        Files.writeString(output, "http_method,route,controller,java_method\n" + String.join("\n", rows) + "\n");
        assertThat(current).containsExactlyInAnyOrderElementsOf(documented);
        System.out.println("BE8_CURRENT_API_MAPPING_COUNT=" + rows.size());
    }

    @Test
    void probesActualHttpAnonymousAndWrongRoleAccess() throws Exception {
        exportsCurrentApiMappings();
        String password = "Aa1!" + UUID.randomUUID();
        var seed = new BookingDemo(db, encoder);
        seed.password = password;
        seed.seed();
        assertThat(db.update("insert into admin_allowlist(email) values('gg05-admin1@example.invalid') on conflict do nothing")).isOne();
        var runner = new ProcessBuilder("node", "src/test/browser/api-matrix.cjs")
            .redirectErrorStream(true);
        runner.environment().put("TEST_PORT", Integer.toString(port));
        runner.environment().put("TEST_LOGIN", password);
        var process = runner.start();
        try {
            process.getOutputStream().close();
            assertThat(process.waitFor(180, TimeUnit.SECONDS)).isTrue();
            var output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            System.out.println(output);
            assertThat(process.exitValue()).as(output).isZero();
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
