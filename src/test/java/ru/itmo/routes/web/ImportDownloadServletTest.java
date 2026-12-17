package ru.itmo.routes.web;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ImportDownloadServletTest {
    @Test
    void submittedNameKeepsOnlyTheFileNameWithoutControlCharacters() {
        assertThat(ImportBean.fileName("C:\\fakepath\\Мои маршруты.json")).isEqualTo("Мои маршруты.json");
        assertThat(ImportBean.fileName("../dir/x\r\n.json")).isEqualTo("x.json");
        assertThat(ImportBean.fileName("../")).isEqualTo("routes.json");
    }

    @Test
    void nameFitsTheDatabaseColumnWithoutSplittingUnicodeCharacters() {
        String name = "я".repeat(254) + "🚆";
        assertThat(ImportBean.fileName(name + ".json")).isEqualTo(name);
    }

    @Test
    void dispositionUsesUtf8PercentEncodingAndAnAsciiFallback() {
        assertThat(ImportDownloadServlet.disposition("Я +*'%\".json"))
                .isEqualTo("attachment; filename=\"routes.json\"; filename*=UTF-8''%D0%AF%20%2B%2A%27%25%22.json");
    }
}
