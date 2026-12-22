package com.efactory.hub.vendor.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A core skill a vendor can be tagged with at desk screening (FR-VO-03). */
@Entity
@Table(name = "skill_tag", schema = "vendor")
public class SkillTag extends MasterEntry {

    protected SkillTag() {
    }

    public SkillTag(String code, String name, int sortOrder) {
        super(code, name, sortOrder);
    }
}
