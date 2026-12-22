package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.fieldaudit.internal.FieldAuditViews.MyVisitView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.MyVisitsView;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.UUID;

/** A vendor's own booked visits and open CAPA (ST-10.1, ST-11.4); nothing about the auditor or scoring. */
@Service
class VendorVisitsService {

    private final AuditRepository audits;
    private final CapaRepository capas;

    VendorVisitsService(AuditRepository audits, CapaRepository capas) {
        this.audits = audits;
        this.capas = capas;
    }

    @Transactional(readOnly = true)
    public MyVisitsView mine() {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        return new MyVisitsView(audits.findByVendorIdOrderByScheduledForDesc(vendorId).stream()
                .filter(audit -> audit.getStatus() == Audit.Status.SCHEDULED)
                .sorted(Comparator.comparing(Audit::getScheduledFor))
                .map(audit -> new MyVisitView(audit.getId(), audit.getKind().name(), audit.getScheduledFor(),
                        audit.getAgenda()))
                .toList(),
                capas.findByVendorIdAndStatus(vendorId, Capa.Status.OPEN).stream().findFirst()
                        .map(FieldAuditPresenter::capa).orElse(null));
    }
}
