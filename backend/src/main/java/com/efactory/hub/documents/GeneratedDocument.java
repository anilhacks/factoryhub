package com.efactory.hub.documents;

/** A document made from a template: the stored PDF and the template version it was made from. */
public record GeneratedDocument(FileInfo file, String templateCode, int templateVersion) {
}
