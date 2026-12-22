package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ChecklistItemInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.ChecklistItemView;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** The infrastructure and QMS checklists admins maintain (D-35). Items are retired, never deleted. */
@Service
class ChecklistService {

    private final ChecklistItemRepository items;
    private final AuditTrail audit;

    ChecklistService(ChecklistItemRepository items, AuditTrail audit) {
        this.items = items;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ChecklistItemView> list(String kind) {
        Caller.requireAnyPermission(Permissions.MASTERS_MANAGE, Permissions.VENDOR_AUDIT);
        return items.findByKindOrderBySortOrderAscNameAsc(kind(kind)).stream().map(ChecklistService::view).toList();
    }

    @Transactional
    public ChecklistItemView create(String kind, ChecklistItemInput input) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        ChecklistItem.Kind checklist = kind(kind);
        String code = code(input.name());
        if (items.existsByCode(code)) {
            throw new BusinessException("DUPLICATE_CODE", HttpStatus.CONFLICT, "An item with this name already exists");
        }
        ChecklistItem item = items.save(new ChecklistItem(checklist, code, input.name().trim(),
                FieldAuditService.clean(input.description()), input.sortOrder()));
        if (Boolean.FALSE.equals(input.active())) {
            item.update(item.getName(), item.getDescription(), false, item.getSortOrder());
        }
        audit.record("AUDIT_CHECKLIST_ITEM_CREATED", "checklist_item", item.getId(), null, null, item.auditView());
        return view(item);
    }

    @Transactional
    public ChecklistItemView update(String kind, UUID id, ChecklistItemInput input) {
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        ChecklistItem item = items.findById(id).filter(found -> found.getKind() == kind(kind))
                .orElseThrow(() -> new BusinessException("CHECKLIST_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Checklist item not found"));
        Map<String, Object> before = item.auditView();
        item.update(input.name().trim(), FieldAuditService.clean(input.description()),
                input.active() == null || input.active(), input.sortOrder());
        audit.record("AUDIT_CHECKLIST_ITEM_CHANGED", "checklist_item", item.getId(), null, before, item.auditView());
        return view(item);
    }

    private static ChecklistItem.Kind kind(String kind) {
        try {
            return ChecklistItem.Kind.valueOf(kind.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("CHECKLIST_NOT_FOUND", HttpStatus.NOT_FOUND,
                    "Checklist is INFRASTRUCTURE or QMS");
        }
    }

    private static String code(String name) {
        String code = name == null ? "" : name.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_|_$", "");
        if (code.isEmpty()) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Name is required");
        }
        return code;
    }

    private static ChecklistItemView view(ChecklistItem item) {
        return new ChecklistItemView(item.getId(), item.getKind().name(), item.getCode(), item.getName(),
                item.getDescription(), item.isActive(), item.getSortOrder());
    }
}
