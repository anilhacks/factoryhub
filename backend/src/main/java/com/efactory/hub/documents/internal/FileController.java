package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.internal.FileService.DownloadLink;
import com.efactory.hub.documents.internal.FileService.PartUpload;
import com.efactory.hub.documents.internal.FileService.UploadSession;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Resumable uploads straight to storage (ST-03.1) and time-limited download links (ST-03.2). */
@Tag(name = "Files")
@RestController
@RequestMapping(ApiPaths.V1 + "/files")
class FileController {

    private final FileService files;

    FileController(FileService files) {
        this.files = files;
    }

    @Operation(operationId = "startUpload", summary = "Start an upload; returns the file ID and part size")
    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    UploadSession start(@Valid @RequestBody StartUploadRequest request) {
        return files.start(request.purpose(), request.fileName(), request.contentType(), request.sizeBytes());
    }

    @Operation(operationId = "getUpload", summary = "Which parts have arrived, to resume an upload")
    @GetMapping("/uploads/{id}")
    UploadSession status(@PathVariable UUID id) {
        return files.status(id);
    }

    @Operation(operationId = "presignUploadPart",
            summary = "A short-lived URL to PUT one part to, with the headers to send")
    @PostMapping("/uploads/{id}/parts")
    PartUpload part(@PathVariable UUID id, @Valid @RequestBody PartRequest request) {
        return files.presignPart(id, request.partNumber(), request.sha256());
    }

    @Operation(operationId = "completeUpload", summary = "Finish an upload once every part has arrived")
    @PostMapping("/uploads/{id}/complete")
    FileInfo complete(@PathVariable UUID id) {
        return files.complete(id);
    }

    @Operation(operationId = "abortUpload", summary = "Cancel an unfinished upload")
    @DeleteMapping("/uploads/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void abort(@PathVariable UUID id) {
        files.abort(id);
    }

    @Operation(operationId = "getDownloadUrl", summary = "A download link valid for a few minutes; logged. "
            + "inline=true opens PDFs and images in the browser for preview")
    @PostMapping("/{id}/download-url")
    DownloadLink downloadUrl(@PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean inline) {
        return files.downloadLink(id, inline);
    }

    record StartUploadRequest(@NotNull FilePurpose purpose, @NotBlank @Size(max = 255) String fileName,
            @NotBlank @Size(max = 100) String contentType, @Positive long sizeBytes) {
    }

    record PartRequest(@Min(1) @Max(10_000) int partNumber, @NotBlank @Size(max = 64) String sha256) {
    }
}
