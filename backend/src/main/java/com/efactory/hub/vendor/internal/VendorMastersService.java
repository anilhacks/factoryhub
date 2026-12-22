package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Lists back office admins maintain for vendor onboarding (D-26): required documents, core skill tags and
 * machining tiers (tiers start empty until O-09). Entries are retired, never deleted, so history stays.
 */
@Service
class VendorMastersService {

    private final DocumentRequirementRepository requirements;
    private final SkillTagRepository skills;
    private final TierRepository tiers;
    private final AuditTrail audit;

    VendorMastersService(DocumentRequirementRepository requirements, SkillTagRepository skills, TierRepository tiers,
            AuditTrail audit) {
        this.requirements = requirements;
        this.skills = skills;
        this.tiers = tiers;
        this.audit = audit;
    }

    // ---- Required documents ----------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<DocumentRequirementView> documentRequirements() {
        requireStaff();
        return requirements.findAllByOrderBySortOrderAscNameAsc().stream().map(VendorMastersService::view).toList();
    }

    @Transactional
    public DocumentRequirementView createDocumentRequirement(String name, String description, boolean mandatory,
            int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        String code = code(name);
        if (requirements.findByCode(code).isPresent()) {
            throw exists();
        }
        DocumentRequirement requirement = requirements.save(new DocumentRequirement(code, name.trim(),
                VendorApplicationService.clean(description), mandatory, sortOrder));
        audit.record("VENDOR_DOCUMENT_ITEM_CREATED", "vendor_document_requirement", requirement.getId(), null, null,
                view(requirement));
        return view(requirement);
    }

    @Transactional
    public DocumentRequirementView updateDocumentRequirement(UUID id, String name, String description,
            boolean mandatory, boolean active, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        DocumentRequirement requirement = requirements.findById(id).orElseThrow(VendorMastersService::notFound);
        DocumentRequirementView before = view(requirement);
        requirement.update(name.trim(), VendorApplicationService.clean(description), mandatory, active, sortOrder);
        audit.record("VENDOR_DOCUMENT_ITEM_CHANGED", "vendor_document_requirement", requirement.getId(), null, before,
                view(requirement));
        return view(requirement);
    }

    // ---- Skill tags ------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MasterView> skillTags() {
        requireStaff();
        return skills.findAllByOrderBySortOrderAscNameAsc().stream().map(skill -> view(skill, null)).toList();
    }

    @Transactional
    public MasterView createSkillTag(String name, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        String code = code(name);
        if (skills.findByCode(code).isPresent()) {
            throw exists();
        }
        SkillTag skill = skills.save(new SkillTag(code, name.trim(), sortOrder));
        audit.record("SKILL_TAG_CREATED", "skill_tag", skill.getId(), null, null, auditView(skill));
        return view(skill, null);
    }

    @Transactional
    public MasterView updateSkillTag(UUID id, String name, boolean active, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        SkillTag skill = skills.findById(id).orElseThrow(VendorMastersService::notFound);
        Map<String, Object> before = auditView(skill);
        skill.update(name.trim(), active, sortOrder);
        audit.record("SKILL_TAG_CHANGED", "skill_tag", skill.getId(), null, before, auditView(skill));
        return view(skill, null);
    }

    // ---- Tiers -----------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MasterView> tiers() {
        requireStaff();
        return tiers.findAllByOrderBySortOrderAscNameAsc().stream().map(tier -> view(tier, tier.getDescription()))
                .toList();
    }

    @Transactional
    public MasterView createTier(String name, String description, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        String code = code(name);
        if (tiers.findByCode(code).isPresent()) {
            throw exists();
        }
        Tier tier = tiers.save(new Tier(code, name.trim(), VendorApplicationService.clean(description), sortOrder));
        audit.record("TIER_CREATED", "tier", tier.getId(), null, null, auditView(tier));
        return view(tier, tier.getDescription());
    }

    @Transactional
    public MasterView updateTier(UUID id, String name, String description, boolean active, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        Tier tier = tiers.findById(id).orElseThrow(VendorMastersService::notFound);
        Map<String, Object> before = auditView(tier);
        tier.update(name.trim(), active, sortOrder);
        tier.describe(VendorApplicationService.clean(description));
        audit.record("TIER_CHANGED", "tier", tier.getId(), null, before, auditView(tier));
        return view(tier, tier.getDescription());
    }

    // ---- Helpers -------------------------------------------------------------------------------------

    private static String code(String name) {
        String code = name == null ? "" : name.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_|_$", "");
        if (code.isEmpty()) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Name is required");
        }
        return code;
    }

    private static Map<String, Object> auditView(MasterEntry entry) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", entry.getCode());
        view.put("name", entry.getName());
        view.put("active", entry.isActive());
        view.put("sortOrder", entry.getSortOrder());
        if (entry instanceof Tier tier) {
            view.put("description", tier.getDescription());
        }
        return view;
    }

    private static void requireStaff() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
    }

    private static BusinessException exists() {
        return new BusinessException("MASTER_EXISTS", HttpStatus.CONFLICT, "An entry with this name exists");
    }

    private static BusinessException notFound() {
        return new BusinessException("MASTER_NOT_FOUND", HttpStatus.NOT_FOUND, "Entry not found");
    }

    private static DocumentRequirementView view(DocumentRequirement requirement) {
        return new DocumentRequirementView(requirement.getId(), requirement.getCode(), requirement.getName(),
                requirement.getDescription(), requirement.isMandatory(), requirement.isActive(),
                requirement.getSortOrder());
    }

    private static MasterView view(MasterEntry entry, String description) {
        return new MasterView(entry.getId(), entry.getCode(), entry.getName(), description, entry.isActive(),
                entry.getSortOrder());
    }

    @Schema(requiredProperties = {"id", "code", "name", "mandatory", "active", "sortOrder"})
    record DocumentRequirementView(UUID id, String code, String name, String description, boolean mandatory,
            boolean active, int sortOrder) {
    }

    @Schema(requiredProperties = {"id", "code", "name", "active", "sortOrder"})
    record MasterView(UUID id, String code, String name, String description, boolean active, int sortOrder) {
    }
}
