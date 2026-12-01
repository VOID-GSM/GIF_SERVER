package com.example.gifserverv2.domain.form.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FormFieldExtensionTest {

    private FormField fileField(String allowedExtensions) {
        return FormField.builder()
                .type(FormField.FieldType.FILE)
                .allowedExtensions(allowedExtensions)
                .build();
    }

    @Test
    void 링크만_허용한_항목은_모든_확장자를_허용한다() {
        FormField field = fileField("url");

        assertThat(field.isExtensionAllowed("pdf")).isTrue();
        assertThat(field.isExtensionAllowed("png")).isTrue();
    }

    @Test
    void 링크와_확장자를_함께_지정하면_지정한_확장자만_허용한다() {
        FormField field = fileField("pdf,url");

        assertThat(field.isExtensionAllowed("pdf")).isTrue();
        assertThat(field.isExtensionAllowed("png")).isFalse();
        assertThat(field.isExtensionAllowed("url")).isFalse();
    }

    @Test
    void 허용_확장자가_비어있으면_모든_확장자를_허용한다() {
        assertThat(fileField(null).isExtensionAllowed("pdf")).isTrue();
    }
}
