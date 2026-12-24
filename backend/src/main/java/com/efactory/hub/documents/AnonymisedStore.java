package com.efactory.hub.documents;

/**
 * The only way into the anonymised bucket (architecture: drawing release; FR-CF-01). Only the anonymisation
 * module may depend on this interface; an architecture test checks it. Files stored here have the purpose
 * {@link FilePurpose#ANONYMISED_DRAWING}, belong to no company, and the caller is recorded as their creator.
 */
public interface AnonymisedStore {

    FileInfo store(String fileName, String contentType, byte[] bytes);
}
