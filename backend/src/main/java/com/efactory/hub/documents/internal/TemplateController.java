package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.internal.TemplateService.TemplateDetail;
import com.efactory.hub.documents.internal.TemplateService.TemplateSummary;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Document templates in Settings (ST-03.4). */
@Tag(name = "Templates")
@RestController
class TemplateController {

    private static final String BASE = ApiPaths.V1 + "/settings/templates";

    private final TemplateService templates;

    TemplateController(TemplateService templates) {
        this.templates = templates;
    }

    @Operation(operationId = "listTemplates", summary = "Document templates")
    @GetMapping(BASE)
    List<TemplateSummary> list() {
        return templates.list();
    }

    @Operation(operationId = "getTemplate", summary = "A template's text (current or an older version) and history")
    @GetMapping(BASE + "/{code}")
    TemplateDetail get(@PathVariable String code, @RequestParam(required = false) Integer version) {
        return templates.detail(code, version);
    }

    @Operation(operationId = "saveTemplate", summary = "Save the text as a new version")
    @PutMapping(BASE + "/{code}")
    TemplateDetail save(@PathVariable String code, @Valid @RequestBody TemplateInput input) {
        return templates.save(code, input.body(), input.changeNote());
    }

    @Operation(operationId = "previewTemplate",
            summary = "Render the given text, or the current version, with sample data; download it by file ID")
    @PostMapping(BASE + "/{code}/preview")
    FileInfo preview(@PathVariable String code, @Valid @RequestBody PreviewInput input) {
        return templates.preview(code, input.body());
    }

    record TemplateInput(@NotBlank @Size(max = 50_000) String body, @Size(max = 300) String changeNote) {
    }

    record PreviewInput(@Size(max = 50_000) String body) {
    }
}
