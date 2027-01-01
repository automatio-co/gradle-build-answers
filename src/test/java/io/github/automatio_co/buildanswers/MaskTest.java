// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MaskTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "export NPM_TOKEN=abc123 && npm publish | export NPM_TOKEN=… && npm publish",
        "password: hunter2 | password: …",
        "\"apiKey\": \"abc\" | \"apiKey\": \"…\"",
        "login --password hunter2 --user x | login --password … --user x",
        "AWS_SECRET_ACCESS_KEY=wJalr/K7 | AWS_SECRET_ACCESS_KEY=…",
        "Authorization: Bearer abcdefghijkl | Authorization: …",
        "curl -H 'X: Bearer abcdefghijkl' | curl -H 'X: Bearer …'",
        "https://jane:pw@git.acme.example/x.git | https://host.example/x.git",
        "GET https://repo.acme.example/maven?sig=abc | GET https://host.example/maven?sig=…",
        "from https://repo.maven.apache.org/maven2/ | from https://repo.maven.apache.org/maven2/",
        "connect to 10.1.2.3:8080 failed | connect to IP:8080 failed",
        "connect to 52.1.2.3:443 failed | connect to IP:443 failed",
        "GET http://52.1.2.3/x | GET http://IP/x",
        "no route to host 192.168.1.20 | no route to host IP",
        "connect to 127.0.0.1:8080 failed | connect to 127.0.0.1:8080 failed",
        "mail jane.doe@acme.example | mail …",
        "at /home/jane/app/x.js:3 | at /home/USER/app/x.js:3",
        "at C:\\Users\\Jane\\app | at C:\\Users\\USER\\app",
        "sha256:0123456789abcdef0123456789abcdef01234567 | sha256:…",
    })
    void hidesWhatCanBeRecognised(String text, String expected) {
        assertEquals(expected, Mask.hide(text, Map.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "error:0308010C:digital envelope routines::unsupported",
        "java.lang.NoSuchMethodError: 'void org.slf4j.Logger.atInfo()'",
        "Could not find org.springframework:spring-core:6.2.14.",
        "Node.js v20.19.0, webpack 4.46.0",
        "> Task :app:compileDebugKotlin FAILED",
        "TS2322: Type 'string' is not assignable to type 'number'.",
        "webshop@4.2.0 needs react@18.2.0 and @babel/core@7.24.0",
        "ChromeDriver 120.0.6099.109, Linux 6.18.58.1-generic, Windows 10.0.19045.3693",
        "org.example:lib:3.1.0.1 and libfoo.so.1.2.3.4",
        "##[error]Process completed with exit code 137.",
        "src/home/page.ts(3,1): error TS1005",
    })
    void leavesWhatNamesTheCause(String text) {
        assertEquals(text, Mask.hide(text, Map.of()));
    }

    @Test
    void replacesTheNamesOfTheServer() {
        Map<String, String> names = Map.of("builder-acme", "AGENT", "builder-acme-07", "AGENT", "/opt/$work/x", "CHECKOUT_DIR");
        assertEquals("on AGENT in CHECKOUT_DIR/src", Mask.hide("on Builder-Acme-07 in /opt/$work/x/src", names));
    }

    @Test
    void hidesAKeyBlock() {
        String text = "a\n-----BEGIN RSA KEY-----\nMIIE\nabc\n-----END RSA KEY-----\nb";
        assertEquals("a\n…\nb", Mask.hide(text, Map.of()));
        assertFalse(Mask.hide("-----BEGIN RSA KEY-----\nMIIE\nabc", Map.of()).contains("MIIE"));
    }
}
