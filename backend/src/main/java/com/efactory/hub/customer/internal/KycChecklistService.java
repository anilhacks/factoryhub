package com.efactory.hub.customer.internal;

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

/** The KYC checklist back office admins maintain (D-24). Items are retired, never deleted. */
@Service
class KycChecklistService {

    private final KycRequirementRepository requirements;
    private final AuditTrail audit;

    KycChecklistService(KycRequirementRepository requirements, AuditTrail audit) {
        this.requirements = requirements;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<RequirementView> list() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return requirements.findAllByOrderBySortOrderAscNameAsc().stream().map(KycChecklistService::view).toList();
    }

    @Transactional
    public RequirementView create(String name, String description, boolean mandatory, int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        String code = name.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (code.isEmpty() || requirements.findByCode(code).isPresent()) {
            throw new BusinessException("KYC_ITEM_EXISTS", HttpStatus.CONFLICT, "A checklist item with this name exists");
        }
        KycRequirement requirement = requirements.save(new KycRequirement(code, name.trim(),
                KycService.clean(description), mandatory, sortOrder));
        audit.record("KYC_ITEM_CREATED", "kyc_requirement", requirement.getId(), null, null, auditView(requirement));
        return view(requirement);
    }

    @Transactional
    public RequirementView update(UUID id, String name, String description, boolean mandatory, boolean active,
            int sortOrder) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        KycRequirement requirement = requirements.findById(id).orElseThrow(() -> new BusinessException(
                "KYC_ITEM_UNKNOWN", HttpStatus.NOT_FOUND, "No such checklist item"));
        Map<String, Object> before = auditView(requirement);
        requirement.update(name.trim(), KycService.clean(description), mandatory, active, sortOrder);
        audit.record("KYC_ITEM_CHANGED", "kyc_requirement", requirement.getId(), null, before, auditView(requirement));
        return view(requirement);
    }

    private static Map<String, Object> auditView(KycRequirement requirement) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", requirement.getCode());
        view.put("name", requirement.getName());
        view.put("description", requirement.getDescription());
        view.put("mandatory", requirement.isMandatory());
        view.put("active", requirement.isActive());
        view.put("sortOrder", requirement.getSortOrder());
        return view;
    }

    private static RequirementView view(KycRequirement requirement) {
        return new RequirementView(requirement.getId(), requirement.getCode(), requirement.getName(),
                requirement.getDescription(), requirement.isMandatory(), requirement.isActive(),
                requirement.getSortOrder());
    }

    @Schema(requiredProperties = {"id", "code", "name", "mandatory", "active", "sortOrder"})
    record RequirementView(UUID id, String code, String name, String description, boolean mandatory, boolean active,
            int sortOrder) {
    }
}
